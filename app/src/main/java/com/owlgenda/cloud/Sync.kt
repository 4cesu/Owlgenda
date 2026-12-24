package com.owlgenda.cloud

import androidx.room.withTransaction
import com.owlgenda.data.Item
import com.owlgenda.data.ItemDb
import com.owlgenda.data.KINDS
import java.io.IOException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val CHUNK = 200
private const val EARLY_MS = 60_000L

enum class SyncResult { Done, NeedsChoice, SignedOut, Offline, Failed }

/** @param choosing the work here belongs to another account, so the user has to say what happens to it. */
data class SyncStatus(val busy: Boolean = false, val problem: String? = null, val choosing: Boolean = false)

/**
 * Keeps this phone and the account the same. Everything is saved on the phone first. This fetches what is
 * new online, then sends what is new here. The newest edit wins.
 */
class Sync(
    private val db: ItemDb,
    private val store: AccountStore,
    private val api: CloudApi,
    /** Clears what the work left elsewhere on this phone: calendar events, photos and notifications. */
    private val cleanUp: suspend () -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.dao()
    private val lock = Mutex()
    private var waiting: Session? = null
    private val _status = MutableStateFlow(SyncStatus())

    val status: StateFlow<SyncStatus> = _status.asStateFlow()
    val account: StateFlow<Account?> = store.account

    /** Signs in and merges what is on this phone with the account. */
    suspend fun signIn(googleToken: String, nonce: String): SyncResult {
        val result = guarded {
            val session = api.signIn(googleToken, nonce)
            val before = store.lastUser
            if (before != null && before != session.userId && dao.all().isNotEmpty()) waiting = session else enter(session)
        }
        if (result != SyncResult.Done) return result
        if (waiting == null) return sync()
        _status.value = SyncStatus(choosing = true)
        return SyncResult.NeedsChoice
    }

    /** Finishes a sign-in on a phone with someone else's work. Null cancels it. */
    suspend fun choose(removeWork: Boolean?): SyncResult {
        val session = waiting ?: return SyncResult.SignedOut
        waiting = null
        _status.value = SyncStatus()
        if (removeWork == null) return SyncResult.SignedOut
        val result = guarded {
            if (removeWork) removeWork()
            enter(session)
        }
        return if (result == SyncResult.Done) sync() else result
    }

    private suspend fun removeWork() = withContext(NonCancellable) {
        dao.clear()
        cleanUp()
    }

    private suspend fun enter(session: Session) = withContext(NonCancellable) {
        val before = store.lastUser
        store.clear()
        dao.forgetSent()
        // Settings on a phone that is new to this account are often just the defaults.
        if (before != session.userId) dao.yieldSettings()
        // What another person deleted says nothing about this account.
        if (before != null && before != session.userId) dao.forgetDeleted()
        store.save(session)
    }

    /** Does nothing when the user has no account. */
    suspend fun sync(): SyncResult {
        if (store.account.value == null) return SyncResult.SignedOut
        return guarded {
            // The user may have signed out while this waited for its turn.
            if (store.account.value == null) return@guarded
            fetch()
            send()
        }
    }

    suspend fun unsent(): Int = dao.unsent().size

    /** @param removeWork also takes everything off this phone. */
    suspend fun signOut(removeWork: Boolean) = lock.withLock {
        try {
            withSession(api::signOut)
        } catch (_: SignedOut) {
            // It had already ended.
        } catch (_: IOException) {
            // Offline: the sign-in is still wiped from this phone below.
        } catch (_: CloudError) {
            // The sign-in is still wiped from this phone below.
        }
        leave(removeWork)
    }

    /** Deletes the account and everything online. The work on this phone stays. */
    suspend fun deleteAccount(): SyncResult = guarded {
        withSession(api::deleteAccount)
        leave(removeWork = false)
        // The account is gone, so signing in again is a fresh start and not "another person".
        store.forgetUser()
    }

    private suspend fun leave(removeWork: Boolean) = withContext(NonCancellable) {
        store.clear()
        if (removeWork) removeWork() else dao.forgetSent()
        _status.value = SyncStatus()
    }

    private suspend fun guarded(work: suspend () -> Unit): SyncResult = lock.withLock {
        _status.value = SyncStatus(busy = true)
        var problem: String? = null
        try {
            work()
            SyncResult.Done
        } catch (_: SignedOut) {
            problem = "You've been signed out. Sign in again to keep syncing. Your assignments are still on this phone."
            SyncResult.SignedOut
        } catch (_: IOException) {
            problem = "Couldn't reach your account. Changes are saved on this phone and will sync later."
            SyncResult.Offline
        } catch (_: CloudError) {
            problem = "Your account isn't answering properly. Changes are saved on this phone and will sync later."
            SyncResult.Failed
        } catch (_: LeftBehind) {
            problem = "Something on this phone couldn't be saved online. The rest is synced. A backup file will include it."
            SyncResult.Failed
        } finally {
            _status.value = SyncStatus(problem = problem)
        }
    }

    private class SignedOut : Exception()

    private class LeftBehind : Exception()

    private fun lostSession(): Nothing {
        store.clear()
        throw SignedOut()
    }

    /** Runs [call] with a sign-in that still works, renewing it when needed. */
    private suspend fun <T> withSession(call: suspend (Session) -> T): T {
        val session = store.session() ?: lostSession()
        if (session.expiresAt - EARLY_MS <= now()) return call(renew(session))
        return try {
            call(session)
        } catch (e: CloudError) {
            // 409 is what a deleted account gets while its last pass is still valid.
            if (e.code != 401 && e.code != 409) throw e
            call(renew(session))
        }
    }

    // Each renewal can be used once, so it must be saved even if the app is being closed.
    private suspend fun renew(session: Session): Session = withContext(NonCancellable) {
        try {
            api.refresh(session).also(store::save)
        } catch (e: CloudError) {
            if (e.code in listOf(400, 401, 403)) lostSession() else throw e
        }
    }

    private suspend fun fetch() {
        while (true) {
            val changes = withSession { api.changes(it, store.seq) }
            if (changes.isEmpty()) return
            apply(changes.map { it.item }.filter { it.kind in KINDS })
            store.setSeq(changes.last().seq)
        }
    }

    private suspend fun apply(items: List<Item>) = db.withTransaction {
        items.forEach { theirs ->
            val mine = dao.find(theirs.kind, theirs.id)
            // What the account has is already sent. An older one leaves the newer edit here waiting to be sent.
            if (mine == null || theirs.updatedAt >= mine.updatedAt) dao.put(listOf(theirs.copy(sentAt = theirs.updatedAt)))
        }
    }

    private suspend fun send() {
        var refused = 0
        dao.unsent().chunked(CHUNK).forEach { chunk ->
            if (trySave(chunk)) return@forEach
            // One item the database won't take must not hold back the others.
            refused += chunk.count { !trySave(listOf(it)) }
        }
        store.setSyncedAt(now())
        if (refused > 0) throw LeftBehind()
    }

    private suspend fun trySave(items: List<Item>): Boolean {
        try {
            withSession { api.save(it, items) }
        } catch (e: CloudError) {
            if (e.code == 400 || e.code == 413) return false
            throw e
        }
        db.withTransaction { items.forEach { dao.markSent(it.kind, it.id, it.updatedAt) } }
        return true
    }
}
