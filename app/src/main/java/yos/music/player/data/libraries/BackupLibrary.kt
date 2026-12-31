package yos.music.player.data.libraries

import android.net.Uri
import androidx.annotation.Keep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import yos.music.player.AppGson
import yos.music.player.code.ListenHistoryManager
import yos.music.player.code.ListenStatsManager

// Field names are the file format: keep them stable.
@Keep
data class BackupSettings(
    val showVolumeBar: Boolean? = null,
    val theme: String? = null,
    val songSort: Int? = null,
    val descending: Boolean? = null,
    val translation: Boolean? = null,
    val refreshEveryTime: Boolean? = null,
    val animatedCovers: Boolean? = null,
    val animatedCoverBlacklist: String? = null,
    val animatedCoversUseApi: Boolean? = null,
    val animatedCoverQuality: String? = null,
    val animatedCoverCacheMb: Int? = null,
    val artistSeparators: String? = null,
    val lyricFontWeight: String? = null,
    val lyricLineBalance: Boolean? = null,
    val lyricBlur: Boolean? = null,
    val backgroundEffect: Boolean? = null,
    val barBlur: Boolean? = null,
    val notificationIcon: Boolean? = null,
    val notificationSmallerIcon: Boolean? = null,
    val fadePlay: Boolean? = null,
    val listenHistory: Boolean? = null,
    val statusBarLyric: Boolean? = null,
    val audioAttributes: Boolean? = null,
    val codec: String? = null,
    val hardwarePlaybackParams: Boolean? = null,
    val floatOutput: Boolean? = null,
    val excludeShortSongs: Boolean? = null,
    val sleepFadeMs: Long? = null,
    val crossfadeMs: Long? = null,
    val crossfadeGapless: Boolean? = null,
)

@Keep
data class BackupData(
    val format: String = "",
    val version: Int = 0,
    val playlists: List<PlayList>? = null,
    val songKeys: Map<String, String>? = null,
    val favorites: List<YosMediaItem>? = null,
    val hiddenSongs: List<YosMediaItem>? = null,
    val hiddenFolders: List<String>? = null,
    val followedArtists: List<String>? = null,
    val history: List<YosMediaItem>? = null,
    val statsJson: String? = null,
    val settings: BackupSettings? = null,
)

object BackupManager {
    private const val FORMAT = "music-backup"
    private const val VERSION = 1

    // Identifies a song when the media database gave it another URI.
    private fun keyOf(song: YosMediaItem) =
        "${song.title}|${song.artists}|${song.album}|${song.duration}"

    suspend fun export(): String {
        ListenHistoryManager.loadHistory()
        ListenStatsManager.loadEvents()
        val byUri = MusicLibrary.songs.associateBy { it.uri.toString() }
        val playlists = PlayListLibrary.playList
        val songKeys = playlists.flatMap { it.songDataList }
            .map { it.toString() }
            .distinct()
            .mapNotNull { uri -> byUri[uri]?.let { uri to keyOf(it) } }
            .toMap()
        val data = BackupData(
            format = FORMAT,
            version = VERSION,
            playlists = playlists,
            songKeys = songKeys,
            favorites = FavPlayListLibrary.favPlayList,
            hiddenSongs = MusicLibrary.hideSongs,
            hiddenFolders = MusicLibrary.hideFolders,
            followedArtists = SettingsLibrary.FollowedArtists,
            history = ListenHistoryManager.recentlyPlayedSongs.value,
            statsJson = ListenStatsManager.exportEventsAsJson(),
            settings = currentSettings(),
        )
        return AppGson.instance.toJson(data)
    }

    /** Returns false, without changing anything, when the text is not a backup. */
    @Suppress("SENSELESS_COMPARISON")
    suspend fun restore(json: String, canRead: (String) -> Boolean): Boolean {
        val data = runCatching { AppGson.instance.fromJson(json, BackupData::class.java) }
            .getOrNull() ?: return false
        if (data.format != FORMAT || data.version != VERSION) return false

        val library = MusicLibrary.songs
        val byUri = library.associateBy { it.uri.toString() }
        val byKey = library.associateBy { keyOf(it) }

        fun song(item: YosMediaItem): YosMediaItem {
            val key = keyOf(item)
            val same = byUri[item.uri.toString()]
            return if (same != null && keyOf(same) == key) same else byKey[key] ?: item
        }

        fun uri(old: Uri): Uri {
            val key = data.songKeys?.get(old.toString()) ?: return old
            val same = byUri[old.toString()]
            return if (same != null && keyOf(same) == key) old else byKey[key]?.uri ?: old
        }

        val playlists = data.playlists.orEmpty()
            .filter { it != null && it.listID != null && it.name != null && it.songDataList != null }
            .map { list ->
                list.copy(
                    songDataList = list.songDataList.map { uri(it) },
                    // A reinstall loses access to picked images; fall back to the automatic cover.
                    coverUri = list.coverUri?.takeIf(canRead),
                )
            }

        // Leaving the screen must not stop a restore halfway.
        withContext(NonCancellable) {
            withContext(Dispatchers.Main) {
                PlayListLibrary.importFromBackup(playlists)
                FavPlayListLibrary.addMusics(data.favorites.orEmpty().filterNotNull().map { song(it) })
                MusicLibrary.importHidden(
                    data.hiddenSongs.orEmpty().filterNotNull().map { song(it) },
                    data.hiddenFolders.orEmpty().filterNotNull(),
                )
                data.followedArtists.orEmpty().filterNotNull().forEach { SettingsLibrary.followArtist(it) }
                data.settings?.let { apply(it) }
            }
            ListenHistoryManager.importFromBackup(data.history.orEmpty().filterNotNull().map { song(it) })
            ListenStatsManager.loadEvents()
            data.statsJson?.let { ListenStatsManager.importEventsFromJson(it, false) }
        }
        return true
    }

    private fun currentSettings() = with(SettingsLibrary) {
        BackupSettings(
            showVolumeBar = NowPlayingShowVolumeBar,
            theme = CustomTheme,
            songSort = SongSort,
            descending = EnableDescending,
            translation = NowPlayingTranslation,
            refreshEveryTime = RefreshEveryTime,
            animatedCovers = AnimatedAlbumCovers,
            animatedCoverBlacklist = AnimatedAlbumCoverBlacklist,
            animatedCoversUseApi = AnimatedAlbumCoversUseApi,
            animatedCoverQuality = AnimatedAlbumCoverQuality,
            animatedCoverCacheMb = AnimatedAlbumCoverCacheLimitMb,
            artistSeparators = ArtistSplitSeparators,
            lyricFontWeight = LyricFontWeight,
            lyricLineBalance = LyricLineBalance,
            lyricBlur = LyricBlurEffect,
            backgroundEffect = NowplayingBackgroundEffect,
            barBlur = BarBlurEffect,
            notificationIcon = NotificationEnableIcon,
            notificationSmallerIcon = NotificationSmallerIcon,
            fadePlay = FadePlay,
            listenHistory = ListenHistory,
            statusBarLyric = StatusBarLyricEnabled,
            audioAttributes = AudioAttributes,
            codec = Codec,
            hardwarePlaybackParams = HardwareAudioTrackPlayBackParams,
            floatOutput = AudioFloatOutput,
            excludeShortSongs = EnableExcludeSongsUnderOneMinute,
            sleepFadeMs = SleepTimerFadeDurationMs,
            crossfadeMs = CrossfadeDurationMs,
            crossfadeGapless = CrossfadeKeepAlbumsGapless,
        )
    }

    private fun apply(s: BackupSettings) = with(SettingsLibrary) {
        s.showVolumeBar?.let { NowPlayingShowVolumeBar = it }
        s.theme?.let { CustomTheme = it }
        s.songSort?.let { SongSort = it }
        s.descending?.let { EnableDescending = it }
        s.translation?.let { NowPlayingTranslation = it }
        s.refreshEveryTime?.let { RefreshEveryTime = it }
        s.animatedCovers?.let { AnimatedAlbumCovers = it }
        s.animatedCoverBlacklist?.let { AnimatedAlbumCoverBlacklist = it }
        s.animatedCoversUseApi?.let { AnimatedAlbumCoversUseApi = it }
        s.animatedCoverQuality?.let { AnimatedAlbumCoverQuality = it }
        s.animatedCoverCacheMb?.let { AnimatedAlbumCoverCacheLimitMb = it }
        s.artistSeparators?.let { ArtistSplitSeparators = it }
        s.lyricFontWeight?.let { LyricFontWeight = it }
        s.lyricLineBalance?.let { LyricLineBalance = it }
        s.lyricBlur?.let { LyricBlurEffect = it }
        s.backgroundEffect?.let { NowplayingBackgroundEffect = it }
        s.barBlur?.let { BarBlurEffect = it }
        s.notificationIcon?.let { NotificationEnableIcon = it }
        s.notificationSmallerIcon?.let { NotificationSmallerIcon = it }
        s.fadePlay?.let { FadePlay = it }
        s.listenHistory?.let { ListenHistory = it }
        s.statusBarLyric?.let { StatusBarLyricEnabled = it }
        s.audioAttributes?.let { AudioAttributes = it }
        s.codec?.let { Codec = it }
        s.hardwarePlaybackParams?.let { HardwareAudioTrackPlayBackParams = it }
        s.floatOutput?.let { AudioFloatOutput = it }
        s.excludeShortSongs?.let { EnableExcludeSongsUnderOneMinute = it }
        s.sleepFadeMs?.let { SleepTimerFadeDurationMs = it }
        s.crossfadeMs?.let { CrossfadeDurationMs = it }
        s.crossfadeGapless?.let { CrossfadeKeepAlbumsGapless = it }
    }
}
