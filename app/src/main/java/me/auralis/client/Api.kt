package me.auralis.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

private val TYPE_WORDS = setOf("Song", "Video", "Album", "Single", "EP", "Playlist", "Artist")

data class Item(
    val type: String,
    val id: String,
    val title: String,
    val subtitle: String = "",
    val thumb: String? = null,
    val duration: Int = 0, // seconds, 0 = unknown
    val seedVideoId: String? = null
) {
    val thumbUrl: String? get() = thumb ?: if (type == "song") "https://i.ytimg.com/vi/$id/hqdefault.jpg" else null
    /** Subtitles look like "Song • Artist • Album"; pick the artist-ish part. */
    val artist: String
        get() = subtitle.split("•").map { it.trim() }.firstOrNull { it.isNotEmpty() && it !in TYPE_WORDS } ?: ""
}

data class Section(val title: String, val items: List<Item>)
data class QueuePage(val sections: List<Section>, val continuation: String? = null) {
    val songs: List<Item> get() = sections.flatMap { it.items }.filter { it.type == "song" }
}
data class PlaylistInfo(val id: Long, val name: String, val trackCount: Int)

data class PairInfo(val code: String, val secret: String, val url: String)

data class UserProfile(
    val username: String,
    val displayName: String = "",
    val email: String = "",
    val avatarUrl: String? = null
)

class ApiException(val code: Int, message: String) : IOException(message)

private fun JSONObject.toItem() = Item(
    optString("type"), optString("id"), optString("title"), optString("subtitle"),
    optString("thumbnail").ifEmpty { null }, optInt("duration"),
    optString("seedVideoId").ifEmpty { null }
)

private fun parseSections(text: String): List<Section> {
    val arr = JSONObject(text).optJSONArray("sections") ?: return emptyList()
    return (0 until arr.length()).map { i ->
        val s = arr.getJSONObject(i)
        val items = s.optJSONArray("items") ?: JSONArray()
        Section(s.optString("title"), (0 until items.length()).map { j -> items.getJSONObject(j).toItem() })
    }
}

class Api(private val prefs: Prefs) {
    /** Shared with ExoPlayer so streaming requests carry the bearer token too. */
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val b = chain.request().newBuilder()
            if (chain.request().header("Authorization") == null) {
                prefs.token?.let { b.header("Authorization", "Bearer $it") }
            }
            val loc = Locale.getDefault()
            loc.language.takeIf { it.isNotBlank() }?.let { b.header("X-YT-HL", it) }
            loc.country.takeIf { it.isNotBlank() }?.let { b.header("X-YT-GL", it) }
            chain.proceed(b.build())
        }
        .build()

    /** Longer read timeout for streaming/downloading uncached tracks while the server transcodes. */
    val streamClient: OkHttpClient = client.newBuilder().readTimeout(300, TimeUnit.SECONDS).build()

    fun streamUrl(id: String) = "${prefs.serverUrl}/api/v1/stream/${enc(id)}"

    private suspend fun call(
        method: String,
        path: String,
        body: JSONObject? = null,
        headers: Map<String, String> = emptyMap(),
        baseUrl: String = prefs.serverUrl
    ): String = withContext(Dispatchers.IO) {
        val rb = Request.Builder().url(baseUrl + path)
        headers.forEach { (k, v) -> rb.header(k, v) }
        val payload = body?.toString()?.toRequestBody("application/json".toMediaType())
        rb.method(method, payload ?: if (method == "POST" || method == "PUT") "".toRequestBody() else null)
        client.newCall(rb.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching { JSONObject(text).getString("error") }.getOrDefault("HTTP ${resp.code}")
                throw ApiException(resp.code, msg)
            }
            text
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    suspend fun health(serverUrl: String = prefs.serverUrl): Boolean =
        try { call("GET", "/healthz", baseUrl = serverUrl); true } catch (e: Exception) { false }

    // ---- auth ----
    /** Signs in (or registers) via the verified Google/YouTube account behind [cookie]. */
    suspend fun login(cookie: String) {
        if (prefs.loggedIn) {
            try {
                call("PUT", "/api/v1/auth/cookie", JSONObject().put("cookie", cookie))
                return
            } catch (e: ApiException) {
                if (e.code != 401) throw e
                prefs.token = null // server doesn't know this token anymore
            }
        }
        val headers = if (prefs.regKey.isNotEmpty()) mapOf("X-Registration-Key" to prefs.regKey) else emptyMap()
        val body = JSONObject().put("cookie", cookie)
        val res = JSONObject(call("POST", "/api/v1/auth/google", body, headers))
        prefs.token = res.getString("token")
        res.optString("username").takeIf { it.isNotBlank() }?.let { prefs.username = it }
    }

    suspend fun logout(token: String) {
        call("POST", "/api/v1/auth/logout", headers = mapOf("Authorization" to "Bearer $token"))
    }

    suspend fun me(): UserProfile {
        val o = JSONObject(call("GET", "/api/v1/auth/me"))
        val p = UserProfile(
            username = o.optString("username", prefs.username),
            displayName = o.optString("displayName"),
            email = o.optString("email"),
            avatarUrl = o.optString("avatarUrl").ifEmpty { null }
        )
        if (p.username.isNotBlank()) prefs.username = p.username
        prefs.displayName = p.displayName
        prefs.email = p.email
        prefs.avatarUrl = p.avatarUrl.orEmpty()
        return p
    }

    suspend fun updateUsername(newUsername: String): String {
        val o = JSONObject(call("PUT", "/api/v1/auth/username", JSONObject().put("username", newUsername.trim())))
        val saved = o.optString("username", newUsername.trim())
        prefs.username = saved
        return saved
    }

    // ---- YouTube Music ----
    suspend fun home() = parseSections(call("GET", "/api/v1/home?mode=${prefs.mode}"))
    suspend fun search(q: String, songsOnly: Boolean): List<Section> {
        val filterParam = if (songsOnly) {
            "&filter=" + if (prefs.mode == "youtube") "videos" else "songs"
        } else ""
        return parseSections(call("GET", "/api/v1/search?mode=${prefs.mode}&q=${enc(q)}$filterParam"))
    }

    suspend fun searchSuggestions(q: String): List<String> {
        if (q.isBlank()) return emptyList()
        val arr = JSONObject(call("GET", "/api/v1/search/suggestions?mode=${prefs.mode}&q=${enc(q.trim())}"))
            .optJSONArray("suggestions") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }
    suspend fun library() = parseSections(call("GET", "/api/v1/library/playlists?mode=${prefs.mode}"))
    suspend fun ytPlaylist(id: String, seedVideoId: String? = null): QueuePage {
        val seed = seedVideoId?.takeIf { it.isNotBlank() }?.let { "&videoId=${enc(it)}" }.orEmpty()
        val text = call("GET", "/api/v1/ytplaylist/${enc(id)}?mode=${prefs.mode}$seed")
        val cont = JSONObject(text).optString("continuation").ifEmpty { null }
        return QueuePage(parseSections(text), cont)
    }

    // ---- local playlists ----
    suspend fun playlists(): List<PlaylistInfo> {
        val arr = JSONArray(call("GET", "/api/v1/playlists"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            PlaylistInfo(o.getLong("id"), o.getString("name"), o.optInt("trackCount"))
        }
    }

    suspend fun createPlaylist(name: String, tracks: List<Item> = emptyList()) {
        val arr = JSONArray()
        tracks.forEach { arr.put(JSONObject().put("videoId", it.id).put("title", it.title).put("artist", it.artist)) }
        call("POST", "/api/v1/playlists", JSONObject().put("name", name).put("tracks", arr))
    }

    suspend fun setOrder(pid: Long, videoIds: List<String>) {
        call("PUT", "/api/v1/playlists/$pid/order", JSONObject().put("videoIds", JSONArray(videoIds)))
    }

    /** Creates a real (private) playlist on the user's YouTube account. */
    suspend fun createYtPlaylist(title: String, videoIds: List<String>): String {
        val res = call("POST", "/api/v1/ytplaylists", JSONObject()
            .put("title", title).put("privacy", "PRIVATE").put("mode", prefs.mode)
            .put("videoIds", JSONArray(videoIds)))
        return JSONObject(res).getString("playlistId")
    }

    // ---- auto-mix, play tracking, prefetch ----
    suspend fun radioPage(
        videoId: String? = null,
        playlistId: String? = null,
        continuation: String? = null
    ): QueuePage {
        val params = mutableListOf("mode=${prefs.mode}")
        if (!continuation.isNullOrBlank()) {
            params += "continuation=${enc(continuation)}"
        } else {
            if (!videoId.isNullOrBlank()) params += "videoId=${enc(videoId)}"
            if (!playlistId.isNullOrBlank()) params += "playlistId=${enc(playlistId)}"
        }
        val text = call("GET", "/api/v1/queue?${params.joinToString("&")}")
        val cont = JSONObject(text).optString("continuation").ifEmpty { null }
        return QueuePage(parseSections(text), cont)
    }

    suspend fun radio(videoId: String): List<Item> = radioPage(videoId = videoId).songs

    suspend fun played(id: String) { call("POST", "/api/v1/played/${enc(id)}") }
    suspend fun prepare(id: String) { call("POST", "/api/v1/prepare/${enc(id)}") }

    // ---- pair with a computer ----
    suspend fun pairStart(): PairInfo {
        val headers = if (prefs.regKey.isNotEmpty()) mapOf("X-Registration-Key" to prefs.regKey) else emptyMap()
        val o = JSONObject(call("POST", "/api/v1/pair/start", JSONObject().put("username", prefs.username), headers))
        return PairInfo(o.getString("code"), o.getString("secret"), o.getString("url"))
    }

    /** True once the computer has submitted the cookie and the server finished linking. */
    suspend fun pairStatus(info: PairInfo): Boolean {
        val o = JSONObject(call("GET", "/api/v1/pair/status?code=${enc(info.code)}&secret=${enc(info.secret)}"))
        if (o.getString("status") != "done") return false
        o.optString("token").takeIf { it.isNotEmpty() }?.let { prefs.token = it }
        o.optString("username").takeIf { it.isNotEmpty() }?.let { prefs.username = it }
        return true
    }
    suspend fun deletePlaylist(id: Long) { call("DELETE", "/api/v1/playlists/$id") }

    suspend fun playlist(id: Long): Pair<String, List<Item>> {
        val o = JSONObject(call("GET", "/api/v1/playlists/$id"))
        val arr = o.optJSONArray("tracks") ?: JSONArray()
        val items = (0 until arr.length()).map {
            val t = arr.getJSONObject(it)
            Item("song", t.getString("videoId"), t.optString("title"), t.optString("artist"))
        }
        return o.getString("name") to items
    }

    suspend fun addTrack(pid: Long, item: Item) {
        call("POST", "/api/v1/playlists/$pid/tracks",
            JSONObject().put("videoId", item.id).put("title", item.title).put("artist", item.artist))
    }

    suspend fun removeTrack(pid: Long, videoId: String) { call("DELETE", "/api/v1/playlists/$pid/tracks/${enc(videoId)}") }

    suspend fun addHistory(item: Item) {
        call("POST", "/api/v1/history",
            JSONObject().put("videoId", item.id).put("title", item.title).put("artist", item.artist))
    }

    // ---- offline download ----
    suspend fun downloadTo(id: String, dest: File) = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${prefs.serverUrl}/api/v1/download/${enc(id)}").build()
        streamClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw ApiException(resp.code, "download failed (HTTP ${resp.code})")
            resp.body!!.byteStream().use { input -> dest.outputStream().use { input.copyTo(it) } }
        }
    }
}
