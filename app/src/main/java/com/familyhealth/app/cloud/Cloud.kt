package com.familyhealth.app.cloud

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit

/** The family server. The anon key is public by design; row rules on the server keep data private. */
object CloudConfig {
    const val URL = "https://zgvpqujsglyutwolygtu.supabase.co"
    const val ANON_KEY =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InpndnBxdWpzZ2x5dXR3b2x5Z3R1Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTYwMzc4MjMsImV4cCI6MjExMTYxMzgyM30.o9_14pyUzk8TPG2QoZuc_VjMYUsh4AsJnpckF9ITRPg"
}

data class Session(val userId: String, val access: String, val refresh: String, val expiresAt: Long, val phone: String)

data class Member(val userId: String, val name: String, val role: String, val color: String, val avatar: String = "")

data class Family(
    val id: String,
    val name: String,
    val inviteCode: String,
    val members: List<Member>,
    /** 豚豚 posts 每日小结 into the chat at 21:00. */
    val dailySummary: Boolean = true,
) {
    fun member(id: String): Member? = members.firstOrNull { it.userId == id }
}

sealed interface FamilyState {
    data object Unknown : FamilyState
    data object None : FamilyState
    data class In(val family: Family) : FamilyState
}

data class Message(
    val id: Long,
    val userId: String,
    val kind: String,
    val body: String,
    val imagePath: String?,
    val meta: JSONObject,
    val createdAt: Instant,
    /** The message this one answers, shown as a quote above it. */
    val replyTo: Long? = null,
    /** Set when the sender took it back; the row stays so replies keep their place. */
    val recalledAt: Instant? = null,
) {
    val recalled get() = recalledAt != null

    /** One line for quotes, search results and notifications. */
    fun preview(): String = when {
        recalled -> "（已撤回）"
        kind == IMAGE -> "[图片]"
        kind == STICKER -> "[表情]"
        kind == VOICE -> "[语音] ${meta.optInt("sec", 1)}\""
        kind == FILE -> "[文件] ${meta.optString("name")}"
        kind == CHECKIN -> "[打卡] ${meta.optString("name", body)}"
        else -> body
    }.replace('\n', ' ')

    companion object {
        const val TEXT = "text"
        const val IMAGE = "image"
        const val CHECKIN = "checkin"
        const val STICKER = "sticker"
        const val VOICE = "voice"
        const val FILE = "file"
        /** 豚豚's answer in the family chat, posted by the server for the member who asked ([userId]). */
        const val AI = "ai"
    }
}

/** A sticker image in storage: the person's own ([bucket] "stickers") or from an official pack. */
data class Sticker(val id: String, val bucket: String, val path: String) {
    fun meta(): JSONObject = JSONObject().put("src", "img").put("bucket", bucket).put("path", path)
}

data class StickerPack(
    val id: String,
    val name: String,
    val description: String,
    val cover: String?,
    val installed: Boolean,
    val stickers: List<Sticker>,
)

/** One person's progress on one item for one day, as shared with the family. */
data class SharedCheck(
    val userId: String,
    val day: LocalDate,
    val habitId: String,
    val name: String,
    val icon: String,
    val color: String,
    val count: Int,
    val target: Int,
    val note: String,
    val detail: String,
    /** Extra reading, such as the mood percent. */
    val value: Int? = null,
) {
    val done: Boolean get() = count >= target

    fun json(familyId: String): JSONObject = JSONObject()
        .put("user_id", userId).put("family_id", familyId).put("day", day.toString())
        .put("habit_id", habitId).put("name", name).put("icon", icon).put("color", color)
        .put("count", count).put("target", target).put("note", note).put("detail", detail)
        .put("value", value ?: JSONObject.NULL)
        .put("updated_at", Instant.now().toString())
}

/** A to-do someone chose to show the family. */
data class SharedTodo(
    val userId: String,
    val localId: Long,
    val title: String,
    val note: String,
    val day: LocalDate?,
    val minute: Int?,
    val important: Boolean,
    val done: Boolean,
) {
    fun json(familyId: String): JSONObject = JSONObject()
        .put("user_id", userId).put("local_id", localId).put("family_id", familyId)
        .put("title", title).put("note", note).put("day", day?.toString() ?: JSONObject.NULL)
        .put("minute", minute ?: JSONObject.NULL).put("important", important).put("done", done)
        .put("updated_at", Instant.now().toString())
}

class CloudException(message: String, val code: Int = 0) : Exception(message)

/**
 * Talks to the family server over plain HTTPS: sign-in, the family group, chat, photos and
 * the shared daily check-ins. Everything else in the app stays on the phone.
 */
class Cloud(context: Context) {
    private val prefs = context.getSharedPreferences("cloud", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        // Chat's live socket: notice a dead connection (Wi-Fi to 4G, lift, tunnel) within a minute and reconnect.
        .pingInterval(30, TimeUnit.SECONDS)
        .build()
    private val refreshLock = Mutex()
    private val json = "application/json; charset=utf-8".toMediaType()

    private val _session = MutableStateFlow(loadSession())
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val _family = MutableStateFlow<FamilyState>(FamilyState.Unknown)
    val family: StateFlow<FamilyState> = _family.asStateFlow()

    val userId: String? get() = _session.value?.userId
    val familyNow: Family? get() = (_family.value as? FamilyState.In)?.family

    /** Whether finished check-ins are posted to the family chat as cards. */
    var shareCards: Boolean
        get() = prefs.getBoolean("share_cards", true)
        set(v) { prefs.edit().putBoolean("share_cards", v).apply() }

    /* ---------- account ---------- */

    suspend fun signUp(phone: String, password: String, name: String) {
        val digits = phone.filter(Char::isDigit)
        val body = JSONObject().put("phone", digits).put("password", password).put("name", name.trim())
        request("POST", "/functions/v1/signup", body.toString(), auth = false)
        signIn(digits, password)
    }

    suspend fun signIn(phone: String, password: String) {
        val digits = phone.filter(Char::isDigit)
        val body = JSONObject().put("email", emailFor(digits)).put("password", password)
        val res = JSONObject(request("POST", "/auth/v1/token?grant_type=password", body.toString(), auth = false))
        saveSession(res, digits)
        refreshFamily()
    }

    fun signOut() {
        val s = _session.value
        _session.value = null
        _family.value = FamilyState.Unknown
        prefs.edit().remove("session").apply()
        if (s != null) {
            // Best effort: tell the server too, without waiting.
            runCatching {
                http.newCall(
                    Request.Builder().url(CloudConfig.URL + "/auth/v1/logout")
                        .header("apikey", CloudConfig.ANON_KEY)
                        .header("Authorization", "Bearer ${s.access}")
                        .post("".toRequestBody(json)).build(),
                ).enqueue(object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: IOException) {}
                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) { response.close() }
                })
            }
        }
    }

    suspend fun myName(): String? {
        val uid = userId ?: return null
        val arr = JSONArray(request("GET", "/rest/v1/profiles?id=eq.$uid&select=name"))
        return arr.optJSONObject(0)?.optString("name")
    }

    suspend fun updateName(name: String) {
        val uid = userId ?: return
        request("PATCH", "/rest/v1/profiles?id=eq.$uid", JSONObject().put("name", name.trim()).toString())
        refreshFamily()
    }

    /** Saves the person's avatar ("pose:…" or "img:…") on their profile so the family sees it. */
    suspend fun updateAvatar(spec: String) {
        val uid = userId ?: return
        request("PATCH", "/rest/v1/profiles?id=eq.$uid", JSONObject().put("avatar", spec).toString())
        com.familyhealth.app.ui.components.Avatars.put(uid, spec)
    }

    /** Uploads a square avatar photo to the public avatars bucket and returns its "img:" spec. */
    suspend fun uploadAvatar(bytes: ByteArray): String {
        val uid = userId ?: throw CloudException("请先登录")
        val path = "$uid/${System.currentTimeMillis()}.jpg"
        request("POST", "/storage/v1/object/avatars/$path", body = bytes.toRequestBody("image/jpeg".toMediaType()))
        return "img:$path"
    }

    /* ---------- family ---------- */

    suspend fun refreshFamily() {
        val uid = userId ?: run { _family.value = FamilyState.Unknown; return }
        val mine = JSONArray(request("GET", "/rest/v1/family_members?user_id=eq.$uid&select=family_id"))
        val familyId = mine.optJSONObject(0)?.optString("family_id")
        if (familyId.isNullOrEmpty()) { _family.value = FamilyState.None; return }
        // Falls back to the old columns while the daily_summary column is not on the server yet.
        val f = runCatching { JSONArray(request("GET", "/rest/v1/families?id=eq.$familyId&select=id,name,invite_code,daily_summary")) }
            .getOrElse { JSONArray(request("GET", "/rest/v1/families?id=eq.$familyId&select=id,name,invite_code")) }
            .optJSONObject(0)
            ?: run { _family.value = FamilyState.None; return }
        val rows = JSONArray(request("GET", "/rest/v1/family_members?family_id=eq.$familyId&select=user_id,role,joined_at&order=joined_at"))
        val ids = (0 until rows.length()).map { rows.getJSONObject(it).getString("user_id") }
        val profiles = if (ids.isEmpty()) JSONArray() else
            // Falls back to the old columns while the avatar column is not on the server yet.
            runCatching { JSONArray(request("GET", "/rest/v1/profiles?id=in.(${ids.joinToString(",")})&select=id,name,color,avatar")) }
                .getOrElse { JSONArray(request("GET", "/rest/v1/profiles?id=in.(${ids.joinToString(",")})&select=id,name,color")) }
        val byId = (0 until profiles.length()).associate { profiles.getJSONObject(it).let { p -> p.getString("id") to p } }
        val members = (0 until rows.length()).map { i ->
            val r = rows.getJSONObject(i)
            val id = r.getString("user_id")
            val p = byId[id]
            Member(
                id, p?.optString("name").orEmpty().ifEmpty { "家人" }, r.optString("role"), p?.optString("color").orEmpty(),
                p?.optString("avatar").orEmpty().takeUnless { it == "null" }.orEmpty(),
            )
        }
        com.familyhealth.app.ui.components.Avatars.putAll(members.associate { it.userId to it.avatar })
        _family.value = FamilyState.In(
            Family(f.getString("id"), f.getString("name"), f.getString("invite_code"), members, f.optBoolean("daily_summary", true)),
        )
    }

    suspend fun createFamily(name: String) {
        request("POST", "/rest/v1/rpc/create_family", JSONObject().put("family_name", name).toString())
        refreshFamily()
    }

    suspend fun joinFamily(code: String) {
        request("POST", "/rest/v1/rpc/join_family", JSONObject().put("code", code.trim().uppercase()).toString())
        refreshFamily()
    }

    /** Turns 豚豚's 21:00 每日小结 on or off for the whole family; any member may. */
    suspend fun setDailySummary(on: Boolean) {
        val f = familyNow ?: return
        request("PATCH", "/rest/v1/families?id=eq.${f.id}", JSONObject().put("daily_summary", on).toString())
        refreshFamily()
    }

    suspend fun renameFamily(name: String) {
        val f = familyNow ?: return
        request("PATCH", "/rest/v1/families?id=eq.${f.id}", JSONObject().put("name", name.trim()).toString())
        refreshFamily()
    }

    suspend fun leaveFamily() {
        val uid = userId ?: return
        request("DELETE", "/rest/v1/family_members?user_id=eq.$uid")
        _family.value = FamilyState.None
    }

    /* ---------- chat ---------- */

    /** The newest [limit] messages, or only those after [afterId], oldest first. */
    suspend fun messages(afterId: Long? = null, beforeId: Long? = null, limit: Int = 60): List<Message> {
        val f = familyNow ?: return emptyList()
        val filter = when {
            afterId != null -> "&id=gt.$afterId"
            beforeId != null -> "&id=lt.$beforeId"
            else -> ""
        }
        val arr = JSONArray(request("GET", "/rest/v1/messages?family_id=eq.${f.id}$filter&order=id.desc&limit=$limit"))
        return (0 until arr.length()).map { parseMessage(arr.getJSONObject(it)) }.reversed()
    }

    suspend fun sendText(text: String, replyTo: Long? = null): Message = post(Message.TEXT, text.trim(), null, JSONObject(), replyTo)

    suspend fun sendImage(jpeg: ByteArray, caption: String = "", replyTo: Long? = null): Message {
        val f = familyNow ?: throw CloudException("还没加入家庭")
        val path = "${f.id}/${UUID.randomUUID()}.jpg"
        request("POST", "/storage/v1/object/photos/$path", body = jpeg.toRequestBody("image/jpeg".toMediaType()))
        return post(Message.IMAGE, caption, path, JSONObject(), replyTo)
    }

    /** Puts a voice clip or file in the family's chat-media folder: <family>/<yyyy-MM>/<uuid>.<ext>. */
    private suspend fun uploadMedia(bytes: ByteArray, ext: String, mime: String): String {
        val f = familyNow ?: throw CloudException("还没加入家庭")
        val month = java.time.YearMonth.now().toString()
        val path = "${f.id}/$month/${UUID.randomUUID()}.${ext.lowercase().filter { it.isLetterOrDigit() }.take(8).ifEmpty { "bin" }}"
        request("POST", "/storage/v1/object/chat-media/$path", body = bytes.toRequestBody(mime.toMediaType()))
        return path
    }

    suspend fun sendVoice(audio: ByteArray, seconds: Int, replyTo: Long? = null): Message {
        val path = uploadMedia(audio, "m4a", "audio/mp4")
        return post(Message.VOICE, "[语音]", null, JSONObject().put("path", path).put("sec", seconds).put("size", audio.size), replyTo)
    }

    suspend fun sendFile(bytes: ByteArray, name: String, mime: String, replyTo: Long? = null): Message {
        if (bytes.size > 20 * 1024 * 1024) throw CloudException("文件太大了，最大 20 MB")
        val path = uploadMedia(bytes, name.substringAfterLast('.', "bin"), mime.ifBlank { "application/octet-stream" })
        return post(Message.FILE, name, null, JSONObject().put("path", path).put("name", name).put("size", bytes.size).put("mime", mime), replyTo)
    }

    /** Takes back one of my messages, within 2 minutes of sending it. */
    suspend fun recall(id: Long) {
        try {
            request("POST", "/rest/v1/rpc/recall_message", JSONObject().put("mid", id).toString())
        } catch (e: CloudException) {
            throw if (e.code == 400 || e.code == 409 || e.message?.contains("too_late") == true) CloudException("发出超过 2 分钟了，不能撤回", e.code) else e
        }
    }

    /** Ids of loaded messages (id >= [fromId]) that have been recalled since, so the list can update. */
    suspend fun recalledSince(fromId: Long): Map<Long, Instant> {
        val f = familyNow ?: return emptyMap()
        val arr = JSONArray(request("GET", "/rest/v1/messages?family_id=eq.${f.id}&id=gte.$fromId&recalled_at=not.is.null&select=id,recalled_at"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }.associate {
            it.getLong("id") to (runCatching { Instant.parse(isoInstant(it.getString("recalled_at"))) }.getOrDefault(Instant.now()))
        }
    }

    /** Searches the family's chat text and file names, newest first. */
    suspend fun searchMessages(q: String, beforeId: Long? = null): List<Message> {
        val body = JSONObject().put("q", q).put("max_rows", 40)
        if (beforeId != null) body.put("before_id", beforeId)
        val arr = JSONArray(request("POST", "/rest/v1/rpc/search_messages", body.toString()))
        return (0 until arr.length()).map { parseMessage(arr.getJSONObject(it)) }
    }


    /** Remembers that I have read the chat up to [lastId]. */
    suspend fun markRead(lastId: Long) {
        val f = familyNow ?: return
        val uid = userId ?: return
        request(
            "POST", "/rest/v1/message_reads?on_conflict=family_id,user_id",
            JSONObject().put("family_id", f.id).put("user_id", uid).put("last_read_id", lastId)
                .put("updated_at", Instant.now().toString()).toString(),
            prefer = "resolution=merge-duplicates",
        )
    }

    /** Family messages I have not read yet (from others), up to 100. */
    suspend fun unreadCount(): Int {
        val f = familyNow ?: return 0
        val uid = userId ?: return 0
        val reads = JSONArray(request("GET", "/rest/v1/message_reads?family_id=eq.${f.id}&user_id=eq.$uid&select=last_read_id"))
        val last = if (reads.length() > 0) reads.getJSONObject(0).optLong("last_read_id") else 0L
        val arr = JSONArray(request("GET", "/rest/v1/messages?family_id=eq.${f.id}&id=gt.$last&or=(user_id.neq.$uid,kind.eq.ai)&recalled_at=is.null&select=id&limit=100"))
        return arr.length()
    }

    /** The newest messages from others after [afterId], for notifications. */
    suspend fun newFromOthers(afterId: Long): List<Message> {
        val f = familyNow ?: return emptyList()
        val uid = userId ?: return emptyList()
        // 豚豚's posts (the 21:00 小结 is stored under the family owner's id) count as from others.
        val arr = JSONArray(request("GET", "/rest/v1/messages?family_id=eq.${f.id}&id=gt.$afterId&or=(user_id.neq.$uid,kind.eq.ai)&recalled_at=is.null&order=id.asc&limit=20"))
        return (0 until arr.length()).map { parseMessage(arr.getJSONObject(it)) }
    }

    /* ---------- realtime ---------- */

    /**
     * Emits the table name whenever the family's chat or cheers change (new message, recall, like, cheer), using Supabase
     * Realtime over a websocket. Reconnects with backoff; callers keep a slow poll as a safety net.
     */
    fun chatChanges(familyId: String): kotlinx.coroutines.flow.Flow<String> = kotlinx.coroutines.flow.callbackFlow {
        var socket: okhttp3.WebSocket? = null
        var ref = 0
        val job = launch {
            var backoff = 2_000L
            while (true) {
                val token = runCatching { freshToken() }.getOrNull()
                if (token == null) { kotlinx.coroutines.delay(10_000); continue }
                val closed = kotlinx.coroutines.CompletableDeferred<Unit>()
                val url = CloudConfig.URL.replace("https://", "wss://") +
                    "/realtime/v1/websocket?apikey=${CloudConfig.ANON_KEY}&vsn=1.0.0"
                socket = http.newWebSocket(Request.Builder().url(url).build(), object : okhttp3.WebSocketListener() {
                    override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
                        backoff = 2_000L
                        val changes = JSONArray()
                            .put(JSONObject().put("event", "*").put("schema", "public").put("table", "messages").put("filter", "family_id=eq.$familyId"))
                            .put(JSONObject().put("event", "*").put("schema", "public").put("table", "likes"))
                            .put(JSONObject().put("event", "*").put("schema", "public").put("table", "cheers").put("filter", "family_id=eq.$familyId"))
                        val join = JSONObject()
                            .put("topic", "realtime:family-$familyId").put("event", "phx_join").put("ref", (++ref).toString())
                            .put("payload", JSONObject().put("config", JSONObject().put("postgres_changes", changes)).put("access_token", token))
                        webSocket.send(join.toString())
                    }
                    override fun onMessage(webSocket: okhttp3.WebSocket, text: String) {
                        val o = runCatching { JSONObject(text) }.getOrNull() ?: return
                        if (o.optString("event") == "postgres_changes") {
                            val table = o.optJSONObject("payload")?.optJSONObject("data")?.optString("table").orEmpty()
                            trySend(table)
                        }
                    }
                    override fun onClosed(webSocket: okhttp3.WebSocket, code: Int, reason: String) { closed.complete(Unit) }
                    override fun onFailure(webSocket: okhttp3.WebSocket, t: Throwable, response: okhttp3.Response?) { closed.complete(Unit) }
                })
                // Heartbeat until the socket drops.
                val beat = launch {
                    while (true) {
                        kotlinx.coroutines.delay(25_000)
                        socket?.send(JSONObject().put("topic", "phoenix").put("event", "heartbeat").put("payload", JSONObject()).put("ref", (++ref).toString()).toString())
                    }
                }
                closed.await()
                beat.cancel()
                kotlinx.coroutines.delay(backoff)
                backoff = (backoff * 2).coerceAtMost(60_000)
            }
        }
        awaitClose {
            job.cancel()
            socket?.close(1000, null)
        }
    }

    /* ---------- stickers ---------- */

    suspend fun sendSticker(meta: JSONObject, replyTo: Long? = null): Message = post(Message.STICKER, "[表情]", null, meta, replyTo)

    /** Signed-in URL for any private storage object; pair with [photoHeaders]. */
    fun storageUrl(bucket: String, path: String) = "${CloudConfig.URL}/storage/v1/object/authenticated/$bucket/$path"

    suspend fun myStickers(): List<Sticker> {
        val arr = JSONArray(request("GET", "/rest/v1/stickers?select=id,path&order=created_at.desc&limit=300"))
        return (0 until arr.length()).map { arr.getJSONObject(it).let { o -> Sticker(o.getString("id"), "stickers", o.getString("path")) } }
    }

    /** Uploads an image or GIF to the person's own sticker collection. */
    suspend fun addSticker(bytes: ByteArray, mime: String): Sticker {
        val uid = userId ?: throw CloudException("请先登录")
        if (bytes.size > 2 * 1024 * 1024) throw CloudException("表情太大了，请选 2MB 以内的图片")
        val ext = when (mime) { "image/gif" -> "gif"; "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
        val path = "$uid/${UUID.randomUUID()}.$ext"
        request("POST", "/storage/v1/object/stickers/$path", body = bytes.toRequestBody(mime.toMediaType()))
        val row = JSONObject().put("user_id", uid).put("path", path).put("mime", mime)
        val o = JSONArray(request("POST", "/rest/v1/stickers", row.toString(), prefer = "return=representation")).getJSONObject(0)
        return Sticker(o.getString("id"), "stickers", path)
    }

    suspend fun removeSticker(s: Sticker) {
        request("DELETE", "/rest/v1/stickers?id=eq.${s.id}")
        runCatching { request("DELETE", "/storage/v1/object/stickers/${s.path}") }
    }

    /** Downloads a stored image, for saving a chat photo or sticker into the person's own collection. */
    suspend fun download(bucket: String, path: String): Pair<ByteArray, String> = withContext(Dispatchers.IO) {
        val token = freshToken() ?: throw CloudException("请先登录")
        val req = Request.Builder().url(storageUrl(bucket, path))
            .header("apikey", CloudConfig.ANON_KEY).header("Authorization", "Bearer $token").build()
        try {
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw CloudException("图片下载失败", res.code)
                val mime = res.header("Content-Type")?.substringBefore(';') ?: "image/jpeg"
                (res.body?.bytes() ?: ByteArray(0)) to mime
            }
        } catch (e: IOException) {
            throw CloudException("网络不太好，稍后再试")
        }
    }

    /** Official packs in the store, each with its stickers and whether this person installed it. */
    suspend fun stickerPacks(): List<StickerPack> {
        val packs = JSONArray(request("GET", "/rest/v1/sticker_packs?published=is.true&order=sort,created_at"))
        if (packs.length() == 0) return emptyList()
        val mine = JSONArray(request("GET", "/rest/v1/user_packs?select=pack_id"))
        val installed = (0 until mine.length()).map { mine.getJSONObject(it).getString("pack_id") }.toSet()
        val items = JSONArray(request("GET", "/rest/v1/pack_stickers?select=id,pack_id,path&order=sort&limit=2000"))
        val byPack = (0 until items.length()).map { items.getJSONObject(it) }
            .groupBy({ it.getString("pack_id") }) { Sticker(it.getString("id"), "sticker-packs", it.getString("path")) }
        return (0 until packs.length()).map { i ->
            val o = packs.getJSONObject(i)
            val id = o.getString("id")
            StickerPack(
                id, o.optString("name"), o.optString("description"),
                if (o.isNull("cover_path")) null else o.getString("cover_path"),
                id in installed, byPack[id].orEmpty(),
            )
        }
    }

    suspend fun setPackInstalled(packId: String, on: Boolean) {
        val uid = userId ?: throw CloudException("请先登录")
        if (on) {
            request("POST", "/rest/v1/user_packs?on_conflict=user_id,pack_id", JSONObject().put("user_id", uid).put("pack_id", packId).toString(), prefer = "resolution=ignore-duplicates")
        } else {
            request("DELETE", "/rest/v1/user_packs?user_id=eq.$uid&pack_id=eq.$packId")
        }
    }

    suspend fun sendCheckin(meta: JSONObject, text: String): Message = post(Message.CHECKIN, text, null, meta)

    suspend fun deleteMessage(id: Long) { request("DELETE", "/rest/v1/messages?id=eq.$id") }

    private suspend fun post(kind: String, body: String, image: String?, meta: JSONObject, replyTo: Long? = null): Message {
        val f = familyNow ?: throw CloudException("还没加入家庭")
        val uid = userId ?: throw CloudException("请先登录")
        val row = JSONObject().put("family_id", f.id).put("user_id", uid).put("kind", kind)
            .put("body", body).put("meta", meta)
        if (image != null) row.put("image_path", image)
        if (replyTo != null) row.put("reply_to", replyTo)
        val arr = JSONArray(request("POST", "/rest/v1/messages", row.toString(), prefer = "return=representation"))
        return parseMessage(arr.getJSONObject(0))
    }

    /** Who liked each of [ids]. */
    suspend fun likes(ids: List<Long>): Map<Long, List<String>> {
        if (ids.isEmpty()) return emptyMap()
        val arr = JSONArray(request("GET", "/rest/v1/likes?message_id=in.(${ids.joinToString(",")})&select=message_id,user_id"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .groupBy({ it.getLong("message_id") }, { it.getString("user_id") })
    }

    suspend fun setLike(messageId: Long, on: Boolean) {
        val uid = userId ?: return
        if (on) {
            request(
                "POST", "/rest/v1/likes",
                JSONObject().put("message_id", messageId).put("user_id", uid).toString(),
                prefer = "resolution=ignore-duplicates",
            )
        } else {
            request("DELETE", "/rest/v1/likes?message_id=eq.$messageId&user_id=eq.$uid")
        }
    }

    fun photoUrl(path: String) = "${CloudConfig.URL}/storage/v1/object/authenticated/photos/$path"

    /** Headers an image loader needs to fetch a family photo. */
    fun photoHeaders(): Map<String, String> = mapOf(
        "apikey" to CloudConfig.ANON_KEY,
        "Authorization" to "Bearer ${_session.value?.access ?: CloudConfig.ANON_KEY}",
    )

    /* ---------- poster share links ---------- */

    /** Saves a poster's family-only link; only family members can ever read it back. */
    suspend fun createShareLink(token: String, kind: String, day: LocalDate, days: Int, habitId: String?, title: String) {
        val f = familyNow ?: throw CloudException("加入家庭后才能附上二维码")
        val body = JSONObject().put("token", token).put("family_id", f.id).put("kind", kind).put("day", day.toString())
            .put("days", days).put("habit_id", habitId ?: JSONObject.NULL).put("title", title)
        request("POST", "/rest/v1/share_links", body.toString(), prefer = "return=minimal")
    }

    /** The link when the caller may see it (someone in the same family, not withdrawn), else null. */
    suspend fun shareLink(token: String): JSONObject? =
        JSONArray(request("GET", "/rest/v1/share_links?token=eq.$token&revoked=is.false&select=*")).optJSONObject(0)

    suspend fun myShareLinks(): JSONArray {
        val uid = userId ?: return JSONArray()
        return JSONArray(request("GET", "/rest/v1/share_links?user_id=eq.$uid&revoked=is.false&order=created_at.desc&limit=50"))
    }

    suspend fun revokeShareLink(token: String) {
        request("PATCH", "/rest/v1/share_links?token=eq.$token", JSONObject().put("revoked", true).toString(), prefer = "return=minimal")
    }

    /** One family member's shared check-ins between two days (the row rules only allow family). */
    suspend fun checkinsOf(userId: String, from: LocalDate, to: LocalDate): List<SharedCheck> = sharedChecks(
        JSONArray(request("GET", "/rest/v1/shared_checkins?user_id=eq.$userId&day=gte.$from&day=lte.$to&select=user_id,day,habit_id,name,icon,color,count,target,note,detail,value")),
    )

    /* ---------- shared check-ins ---------- */

    /** Replaces this person's shared rows for [day] with [rows]. */
    suspend fun pushCheckins(day: LocalDate, rows: List<SharedCheck>) {
        val f = familyNow ?: return
        val uid = userId ?: return
        if (rows.isNotEmpty()) {
            val arr = JSONArray().apply { rows.forEach { put(it.json(f.id)) } }
            request(
                "POST", "/rest/v1/shared_checkins?on_conflict=user_id,day,habit_id", arr.toString(),
                prefer = "resolution=merge-duplicates",
            )
        }
        val keep = rows.joinToString(",") { "\"${it.habitId.replace("\"", "")}\"" }
        val notIn = if (rows.isEmpty()) "" else "&habit_id=not.in.($keep)"
        request("DELETE", "/rest/v1/shared_checkins?user_id=eq.$uid&day=eq.$day$notIn")
    }

    suspend fun checkins(day: LocalDate): List<SharedCheck> {
        val f = familyNow ?: return emptyList()
        return sharedChecks(JSONArray(request("GET", "/rest/v1/shared_checkins?family_id=eq.${f.id}&day=eq.$day&order=updated_at")))
    }

    /** Everyone's shared check-ins from [from] to today, for the week view. */
    suspend fun checkinsSince(from: LocalDate): List<SharedCheck> {
        val f = familyNow ?: return emptyList()
        return sharedChecks(JSONArray(request("GET", "/rest/v1/shared_checkins?family_id=eq.${f.id}&day=gte.$from&select=user_id,day,habit_id,name,icon,color,count,target,note,detail,value")))
    }

    private fun sharedChecks(arr: JSONArray): List<SharedCheck> {
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SharedCheck(
                o.getString("user_id"), LocalDate.parse(o.getString("day")), o.getString("habit_id"),
                o.optString("name"), o.optString("icon"), o.optString("color"),
                o.optInt("count"), o.optInt("target", 1), o.optString("note"), o.optString("detail"),
                if (o.isNull("value")) null else o.optInt("value"),
            )
        }
    }

    /* ---------- shared to-dos ---------- */

    /** Replaces this person's family-visible to-dos with [rows]. */
    suspend fun pushTodos(rows: List<SharedTodo>) {
        val f = familyNow ?: return
        val uid = userId ?: return
        if (rows.isNotEmpty()) {
            val arr = JSONArray().apply { rows.forEach { put(it.json(f.id)) } }
            request("POST", "/rest/v1/shared_todos?on_conflict=user_id,local_id", arr.toString(), prefer = "resolution=merge-duplicates")
        }
        val notIn = if (rows.isEmpty()) "" else "&local_id=not.in.(${rows.joinToString(",") { it.localId.toString() }})"
        request("DELETE", "/rest/v1/shared_todos?user_id=eq.$uid$notIn")
    }

    /** The family's visible to-dos: open ones plus those finished in the last few days. */
    suspend fun familyTodos(): List<SharedTodo> {
        val f = familyNow ?: return emptyList()
        val arr = JSONArray(request("GET", "/rest/v1/shared_todos?family_id=eq.${f.id}&order=done,day.nullslast,minute.nullslast&limit=300"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SharedTodo(
                o.getString("user_id"), o.getLong("local_id"), o.optString("title"), o.optString("note"),
                if (o.isNull("day")) null else LocalDate.parse(o.getString("day")),
                if (o.isNull("minute")) null else o.getInt("minute"),
                o.optBoolean("important"), o.optBoolean("done"),
            )
        }
    }

    /* ---------- assistant ---------- */

    /**
     * Asks the shared AI model. [history] is (role, text) with role "user" or "assistant".
     * Throws [CloudException] with code 503 when the owner has not configured a model yet.
     */
    suspend fun askAssistant(history: List<Pair<String, String>>, context: JSONObject): String {
        val arr = JSONArray()
        history.forEach { (role, content) -> arr.put(JSONObject().put("role", role).put("content", content)) }
        val body = JSONObject().put("messages", arr).put("context", context)
        val res = JSONObject(request("POST", "/functions/v1/assistant", body.toString()))
        return res.optString("reply").trim().ifEmpty { throw CloudException("豚豚没有回答，再问一次试试") }
    }

    /** Protocol version sent to the assistant function; 3 understands confirm cards and stickers. */
    private val assistantClient = 4

    /** One non-streaming call to the assistant function in any mode (memorize, morning, group …). */
    suspend fun assistant(body: JSONObject): JSONObject =
        JSONObject(request("POST", "/functions/v1/assistant", body.put("client", assistantClient).toString()))

    /**
     * Streams 豚豚's answer: [onDelta] gets each new piece of text as it arrives, on a background thread.
     * Returns the whole answer. Throws [CloudException] (503 not configured, 429 daily limit, …).
     */
    suspend fun streamAssistant(body: JSONObject, onDelta: (String) -> Unit): String {
        val payload = body.put("client", assistantClient).put("stream", true).toString()
        suspend fun open(token: String): okhttp3.Response = withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(CloudConfig.URL + "/functions/v1/assistant")
                .header("apikey", CloudConfig.ANON_KEY)
                .header("Authorization", "Bearer $token")
                .header("Accept", "text/event-stream")
                .post(payload.toRequestBody(json))
                .build()
            try { http.newCall(req).execute() } catch (e: IOException) { throw CloudException("网络不太好，稍后再试") }
        }
        var res = open(freshToken() ?: throw CloudException("请先登录"))
        if (res.code == 401) { res.close(); res = open(freshToken(force = true) ?: throw CloudException("请先登录")) }
        return withContext(Dispatchers.IO) {
            res.use { r ->
                if (!r.isSuccessful) {
                    val text = r.body?.string().orEmpty()
                    throw CloudException(friendly(r.code, text), r.code)
                }
                val out = StringBuilder()
                val source = r.body?.source() ?: throw CloudException("豚豚没有回答，再问一次试试")
                try {
                    while (true) {
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val o = runCatching { JSONObject(line.substring(5).trim()) }.getOrNull() ?: continue
                        if (o.has("d")) { val d = o.getString("d"); out.append(d); onDelta(d) }
                        if (o.has("error")) throw CloudException("豚豚说到一半断线了，再问一次试试")
                        if (o.optBoolean("done")) break
                    }
                } catch (e: IOException) {
                    if (out.isEmpty()) throw CloudException("网络不太好，稍后再试")
                }
                out.toString().trim().ifEmpty { throw CloudException("豚豚没有回答，再问一次试试") }
            }
        }
    }

    /** @豚豚 in the family chat: the server answers from the family's shared data and posts the reply. */
    suspend fun askTuntunInGroup(question: String, replyTo: Long?): Message {
        val body = JSONObject().put("mode", "group").put("question", question)
            .put("tz", java.time.ZoneId.systemDefault().id)
        if (replyTo != null) body.put("reply_to", replyTo)
        return parseMessage(assistant(body).getJSONObject("message"))
    }

    /** Raw REST call for the sync engine and other features that build their own queries. */
    suspend fun rest(method: String, path: String, body: String? = null, prefer: String? = null): String =
        request(method, path, body, prefer = prefer)

    /* ---------- plumbing ---------- */

    private fun emailFor(phone: String) = "p$phone@phone.familyhealth.app"

    private fun parseMessage(o: JSONObject) = Message(
        id = o.getLong("id"),
        userId = o.getString("user_id"),
        kind = o.optString("kind", Message.TEXT),
        body = o.optString("body"),
        imagePath = o.optString("image_path").takeIf { it.isNotEmpty() && it != "null" },
        meta = o.optJSONObject("meta") ?: JSONObject(),
        createdAt = runCatching { Instant.parse(o.getString("created_at").let(::isoInstant)) }.getOrDefault(Instant.now()),
        replyTo = if (o.isNull("reply_to")) null else o.optLong("reply_to").takeIf { it > 0 },
        recalledAt = if (o.isNull("recalled_at")) null else runCatching { Instant.parse(isoInstant(o.getString("recalled_at"))) }.getOrNull(),
    )

    /** Postgres writes "2026-11-30T14:00:00.123456+00:00"; Instant wants a Z or an offset it can read. */
    private fun isoInstant(s: String): String =
        runCatching { java.time.OffsetDateTime.parse(s).toInstant().toString() }.getOrDefault(s)

    private fun loadSession(): Session? {
        val raw = prefs.getString("session", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            Session(o.getString("uid"), o.getString("access"), o.getString("refresh"), o.getLong("exp"), o.optString("phone"))
        }.getOrNull()
    }

    private fun saveSession(res: JSONObject, phone: String) {
        val user = res.getJSONObject("user")
        val exp = res.optLong("expires_at", 0).takeIf { it > 0 }
            ?: (System.currentTimeMillis() / 1000 + res.optLong("expires_in", 3600))
        val s = Session(user.getString("id"), res.getString("access_token"), res.getString("refresh_token"), exp, phone)
        prefs.edit().putString(
            "session",
            JSONObject().put("uid", s.userId).put("access", s.access).put("refresh", s.refresh)
                .put("exp", s.expiresAt).put("phone", s.phone).toString(),
        ).apply()
        _session.value = s
    }

    private suspend fun freshToken(force: Boolean = false): String? = refreshLock.withLock {
        val s = _session.value ?: return null
        val now = System.currentTimeMillis() / 1000
        if (!force && s.expiresAt - now > 90) return s.access
        val body = JSONObject().put("refresh_token", s.refresh).toString()
        val res = try {
            JSONObject(raw("POST", "/auth/v1/token?grant_type=refresh_token", body.toRequestBody(json), null, null))
        } catch (e: CloudException) {
            // Only a refusal from the server (revoked or expired refresh token) signs out. No network,
            // a timeout or a server hiccup keeps the session, so the next try simply refreshes again.
            if (e.code in 400..499) {
                signOut()
                throw CloudException("登录已过期，请重新登录")
            }
            throw e
        }
        saveSession(res, s.phone)
        _session.value?.access
    }

    private suspend fun request(
        method: String,
        path: String,
        jsonBody: String? = null,
        auth: Boolean = true,
        prefer: String? = null,
        body: RequestBody? = null,
    ): String {
        val payload = body ?: jsonBody?.toRequestBody(json)
        val token = if (auth) freshToken() ?: throw CloudException("请先登录") else null
        return try {
            raw(method, path, payload, token, prefer)
        } catch (e: Unauthorized) {
            if (!auth) throw CloudException(e.message ?: "没有权限")
            raw(method, path, payload, freshToken(force = true), prefer)
        }
    }

    private class Unauthorized(message: String) : Exception(message)

    private suspend fun raw(method: String, path: String, body: RequestBody?, token: String?, prefer: String?): String =
        withContext(Dispatchers.IO) {
            val b = Request.Builder()
                .url(CloudConfig.URL + path)
                .header("apikey", CloudConfig.ANON_KEY)
                .header("Authorization", "Bearer ${token ?: CloudConfig.ANON_KEY}")
            if (prefer != null) b.header("Prefer", prefer)
            val needsBody = method == "POST" || method == "PATCH" || method == "PUT"
            b.method(method, body ?: if (needsBody) "".toRequestBody(json) else null)
            try {
                http.newCall(b.build()).execute().use { res ->
                    val text = res.body?.string().orEmpty()
                    if (res.isSuccessful) return@withContext text
                    if (res.code == 401 && token != null) throw Unauthorized(text)
                    throw CloudException(friendly(res.code, text), res.code)
                }
            } catch (e: IOException) {
                throw CloudException("网络不太好，稍后再试")
            }
        }

    private fun friendly(code: Int, text: String): String {
        val o = runCatching { JSONObject(text) }.getOrNull()
        val msg = o?.optString("message").orEmpty()
        val err = listOf("error_description", "msg", "error", "code").firstNotNullOfOrNull { k ->
            o?.optString(k)?.takeIf { it.isNotEmpty() }
        }.orEmpty()
        val all = "$msg $err"
        return when {
            "Invalid login credentials" in all || "invalid_credentials" in all -> "手机号或密码不对"
            "already in a family" in all -> "你已经在一个家庭里了"
            "invite code not found" in all -> "没有找到这个邀请码，核对一下再试"
            msg.isNotEmpty() && msg.any { it.code > 0x2E80 } -> msg
            code >= 500 -> "服务器开小差了，稍后再试"
            else -> "出了点问题（$code），稍后再试"
        }
    }
}
