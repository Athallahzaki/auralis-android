package me.auralis.client

import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground MediaLibraryService supporting lock-screen controls and Android Auto
 * browsing/voice search via Media3 MediaLibrarySession.
 */
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private const val ROOT_ID = "auralis_root"
        private const val NODE_HOME = "auralis_home"
        private const val NODE_PLAYLISTS = "auralis_playlists"
        private const val NODE_DOWNLOADS = "auralis_downloads"
        private const val PREFIX_PLAYLIST = "auralis_pl:"
    }

    private fun browsableItem(id: String, title: String, mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(mediaType)
                    .build()
            )
            .build()

    private fun playableItem(item: Item): MediaItem =
        MediaItem.Builder()
            .setMediaId(item.id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtist(item.artist)
                    .setArtworkUri(item.thumbUrl?.let { Uri.parse(it) })
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build()
            )
            .build()

    override fun onCreate() {
        super.onCreate()
        val app = application as App
        val dataSources = DefaultDataSource.Factory(this, OkHttpDataSource.Factory(app.api.streamClient))
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSources))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        val callback = object : MediaLibrarySession.Callback {
            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>
            ): ListenableFuture<MutableList<MediaItem>> {
                val resolved = mediaItems.map {
                    if (it.mediaId.isBlank()) it
                    else it.buildUpon().setUri(app.resolveUri(it.mediaId)).build()
                }.toMutableList()
                return Futures.immediateFuture(resolved)
            }

            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> =
                Futures.immediateFuture(LibraryResult.ofItem(browsableItem(ROOT_ID, "Auralis"), params))

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                if (parentId == ROOT_ID) {
                    val nodes = ImmutableList.of(
                        browsableItem(NODE_HOME, "Home", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                        browsableItem(NODE_PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                        browsableItem(NODE_DOWNLOADS, "Downloads", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)
                    )
                    return Futures.immediateFuture(LibraryResult.ofItemList(nodes, params))
                }
                if (parentId == NODE_DOWNLOADS) {
                    val list = app.downloads.items.value.map { playableItem(it) }
                    return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(list), params))
                }
                val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
                serviceScope.launch {
                    try {
                        val items: List<MediaItem> = when {
                            !app.prefs.loggedIn -> emptyList()
                            parentId == NODE_HOME -> app.api.home()
                                .flatMap { it.items }
                                .filter { it.type == "song" }
                                .distinctBy { it.id }
                                .take(40)
                                .map { playableItem(it) }
                            parentId == NODE_PLAYLISTS -> app.api.playlists().map { pl ->
                                browsableItem("$PREFIX_PLAYLIST${pl.id}", pl.name, MediaMetadata.MEDIA_TYPE_PLAYLIST)
                            }
                            parentId.startsWith(PREFIX_PLAYLIST) -> {
                                val pid = parentId.removePrefix(PREFIX_PLAYLIST).toLongOrNull()
                                if (pid != null) app.api.playlist(pid).second.map { playableItem(it) } else emptyList()
                            }
                            else -> emptyList()
                        }
                        future.set(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
                    } catch (_: Exception) {
                        future.set(LibraryResult.ofItemList(ImmutableList.of(), params))
                    }
                }
                return future
            }

            override fun onSearch(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<Void>> {
                serviceScope.launch {
                    val count = runCatching {
                        if (!app.prefs.loggedIn || query.isBlank()) 0
                        else app.api.search(query.trim(), true).flatMap { it.items }.count { it.type == "song" }
                    }.getOrDefault(0)
                    session.notifySearchResultChanged(browser, query, count, params)
                }
                return Futures.immediateFuture(LibraryResult.ofVoid(params))
            }

            override fun onGetSearchResult(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
                serviceScope.launch {
                    val list = runCatching {
                        if (!app.prefs.loggedIn || query.isBlank()) emptyList()
                        else app.api.search(query.trim(), true)
                            .flatMap { it.items }
                            .filter { it.type == "song" }
                            .distinctBy { it.id }
                            .take(25)
                            .map { playableItem(it) }
                    }.getOrDefault(emptyList())
                    future.set(LibraryResult.ofItemList(ImmutableList.copyOf(list), params))
                }
                return future
            }
        }

        session = MediaLibrarySession.Builder(this, player, callback).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
