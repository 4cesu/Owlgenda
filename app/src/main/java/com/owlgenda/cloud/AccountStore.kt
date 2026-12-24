package com.owlgenda.cloud

import android.content.Context
import androidx.core.content.edit
import com.owlgenda.data.AppJson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable

/** @param syncedAt when everything was last online, or null before the first time. */
@Serializable
data class Account(val email: String, val syncedAt: Long? = null)

/** @param session locked with a key that never leaves this phone. @param seq the last change this phone has seen. @param lastUser whose work is on this phone. Stays after signing out. */
@Serializable
private data class Saved(val account: Account? = null, val session: String? = null, val seq: Long = 0, val lastUser: String? = null)

/** Remembers who is signed in. */
class AccountStore(context: Context, private val box: SecretBox, name: String = "account") {
    private val file = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private var saved = try {
        file.getString("account", null)?.let { AppJson.decodeFromString<Saved>(it) } ?: Saved()
    } catch (_: SerializationException) {
        Saved()
    }
    private val _account = MutableStateFlow(saved.account)

    /** Null when signed out. */
    val account: StateFlow<Account?> = _account.asStateFlow()
    val seq get() = saved.seq
    val lastUser get() = saved.lastUser

    fun session(): Session? = saved.session?.let(box::unlock)?.let(Session::fromJson)

    fun save(session: Session) = change { it.copy(account = Account(session.email, it.account?.syncedAt), session = box.lock(session.toJson()), lastUser = session.userId) }
    fun setSeq(seq: Long) = change { it.copy(seq = seq) }
    fun setSyncedAt(time: Long) = change { it.copy(account = it.account?.copy(syncedAt = time)) }
    fun clear() = change { Saved(lastUser = it.lastUser) }
    fun forgetUser() = change { Saved() }

    @Synchronized
    private fun change(edit: (Saved) -> Saved) {
        saved = edit(saved)
        file.edit { putString("account", AppJson.encodeToString(saved)) }
        _account.value = saved.account
    }
}
