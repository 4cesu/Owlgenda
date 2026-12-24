package com.owlgenda.cloud

import com.owlgenda.data.await
import com.owlgenda.data.Item
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject


/** The service answered, but not with what was asked for. */
class CloudError(val code: Int) : Exception("Cloud answered $code")

/** An item as the account has it. @param seq grows with every change in the account. */
class Change(val item: Item, val seq: Long)

/** Proof of who is signed in. [access] lasts an hour; [refresh] gets the next one. */
class Session(val access: String, val refresh: String, val expiresAt: Long, val userId: String, val email: String) {
    fun toJson(): String = JSONObject()
        .put("access", access).put("refresh", refresh).put("expiresAt", expiresAt).put("userId", userId).put("email", email).toString()

    // Never print the tokens, not even by accident in a log.
    override fun toString() = "Session"

    companion object {
        fun fromJson(text: String): Session = JSONObject(text).run {
            Session(getString("access"), getString("refresh"), getLong("expiresAt"), getString("userId"), getString("email"))
        }
    }
}

/** Talks to the Supabase project. Throws [IOException] without internet and [CloudError] when refused. */
class CloudApi(
    private val url: String = CLOUD_URL,
    private val http: OkHttpClient = defaultHttp,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun signIn(googleToken: String, nonce: String): Session =
        session("id_token", JSONObject().put("provider", "google").put("id_token", googleToken).put("nonce", nonce))

    suspend fun refresh(session: Session): Session = session("refresh_token", JSONObject().put("refresh_token", session.refresh))

    suspend fun signOut(session: Session) {
        send("/auth/v1/logout?scope=local", session.access, "{}")
    }

    suspend fun deleteAccount(session: Session) {
        send("/rest/v1/rpc/delete_account", session.access, "{}")
    }

    /** The next changes after number [seq], oldest first. Empty when there are no more. */
    suspend fun changes(session: Session, seq: Long): List<Change> {
        val text = send("/rest/v1/items?select=kind,id,data,updated_at,deleted,seq&seq=gt.$seq&order=seq&limit=$PAGE", session.access, null)
        return reading {
            val rows = JSONArray(text)
            List(rows.length()) { index ->
                rows.getJSONObject(index).run {
                    Change(Item(getString("kind"), getString("id"), getJSONObject("data").toString(), getLong("updated_at"), getBoolean("deleted")), getLong("seq"))
                }
            }
        }
    }

    /** Sends items. The service skips any it already has in a newer version. */
    suspend fun save(session: Session, items: List<Item>) {
        val rows = JSONArray()
        items.forEach {
            rows.put(JSONObject().put("kind", it.kind).put("id", it.id).put("data", JSONObject(it.data)).put("updated_at", it.updatedAt).put("deleted", it.deleted))
        }
        send("/rest/v1/items?on_conflict=user_id,kind,id", session.access, rows.toString(), "resolution=merge-duplicates,return=minimal")
    }

    private suspend fun session(grant: String, body: JSONObject): Session {
        val text = send("/auth/v1/token?grant_type=$grant", null, body.toString())
        return reading {
            JSONObject(text).run {
                val user = getJSONObject("user")
                Session(
                    getString("access_token"), getString("refresh_token"), now() + getLong("expires_in") * 1000,
                    user.getString("id"), user.optString("email"),
                )
            }
        }
    }

    private inline fun <T> reading(read: () -> T): T = try {
        read()
    } catch (e: JSONException) {
        throw IOException("Unreadable answer", e)
    }

    private suspend fun send(path: String, token: String?, body: String?, prefer: String? = null): String {
        val request = Request.Builder().url(url + path).header("apikey", PUBLIC_KEY).apply {
            if (token != null) header("Authorization", "Bearer $token")
            if (prefer != null) header("Prefer", prefer)
            if (body != null) post(body.toRequestBody(JSON))
        }.build()
        return http.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw CloudError(response.code)
            withContext(Dispatchers.IO) { response.body.string() }
        }
    }

    private companion object {
        const val PAGE = 500
        val JSON = "application/json".toMediaType()
        val defaultHttp: OkHttpClient by lazy {
            OkHttpClient.Builder().followRedirects(false).connectTimeout(15, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()
        }
    }
}
