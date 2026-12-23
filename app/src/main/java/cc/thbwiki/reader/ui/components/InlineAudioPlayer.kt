package cc.thbwiki.reader.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.audio.ThbAudioPlaybackService
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class AudioPlaybackMode(val label: String) {
    PLAYLIST_ORDER("顺序连播"),
    PLAYLIST_LOOP("列表循环"),
    REPEAT_ONE("单曲循环"),
    SINGLE_STOP("播完即停");

    fun next(): AudioPlaybackMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

data class AudioTrackMeta(
    val url: String,
    val title: String = "",
    val artist: String = "",
    val album: String = ""
)

data class AudioPlaybackState(
    val activeUrl: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val playbackMode: AudioPlaybackMode = AudioPlaybackMode.PLAYLIST_ORDER,
    val isLooping: Boolean = false,
    val isMidi: Boolean = false,
    val error: String? = null
)

fun isMidiUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val clean = url.substringBefore('?').substringBefore('#').lowercase()
    return clean.endsWith(".mid") || clean.endsWith(".midi")
}

/**
 * Single-instance native MediaPlayer controller with:
 * - Pop-free smooth audio transitions (fade-out on pause, gentle fade-in on resume,
 *   crisp ramp-down + release + fade-in on track switch to eliminate PCM shockwaves)
 * - 4-mode playlist auto-advance strategy (顺序连播 / 列表循环 / 单曲循环 / 播完即停)
 * - Native MIDI (.mid/.midi) playback via AOSP Sonivox EAS GM synthesizer over cached local files
 * - AudioFocus, ACTION_AUDIO_BECOMING_NOISY, MediaSession, and Foreground MediaPlaybackService
 */
object InlineAudioController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var appContext: Context? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var resumeOnFocusGain: Boolean = false
    private var noisyReceiverRegistered: Boolean = false
    private var mediaSession: MediaSession? = null

    private var mediaPlayer: MediaPlayer? = null
    private var tickerJob: Job? = null
    private var fadeJob: Job? = null
    private var prepareJob: Job? = null
    private var currentVolume: Float = 1.0f
    private var playbackToken: Long = 0L

    private var playlist: List<AudioTrackMeta> = emptyList()
    private var currentTrackMeta: AudioTrackMeta? = null

    private val midiHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    private val audioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                hasAudioFocus = false
                pauseInternal(abandonFocus = false, fadeDurationMs = 180L)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeOnFocusGain = _state.value.isPlaying
                pauseInternal(abandonFocus = false, fadeDurationMs = 160L)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                val mp = mediaPlayer ?: return@OnAudioFocusChangeListener
                fadeJob?.cancel()
                fadeJob = scope.launch { rampVolume(mp, currentVolume, 0.22f, 140L) }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    resumeInternal()
                } else {
                    val mp = mediaPlayer
                    if (mp != null && _state.value.isPlaying) {
                        fadeJob?.cancel()
                        fadeJob = scope.launch { rampVolume(mp, currentVolume, 1.0f, 160L) }
                    }
                }
            }
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pauseInternal(abandonFocus = true, fadeDurationMs = 120L)
            }
        }
    }

    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        audioManager = app.getSystemService(AudioManager::class.java)
    }

    fun mediaSessionToken(): MediaSession.Token? = mediaSession?.sessionToken

    fun hasMultipleTracks(): Boolean = playlist.size > 1

    fun setPlaybackMode(mode: AudioPlaybackMode) {
        val repeatOne = mode == AudioPlaybackMode.REPEAT_ONE
        runCatching { mediaPlayer?.isLooping = repeatOne }
        _state.value = _state.value.copy(
            playbackMode = mode,
            isLooping = repeatOne
        )
    }

    fun cyclePlaybackMode() {
        setPlaybackMode(_state.value.playbackMode.next())
    }

    fun toggleLoop() {
        cyclePlaybackMode()
    }

    fun togglePlay(
        url: String,
        title: String = "",
        artist: String = "",
        album: String = "",
        queue: List<AudioTrackMeta>? = null
    ) {
        val meta = AudioTrackMeta(
            url = url,
            title = title.ifBlank { extractNameFromUrl(url) },
            artist = artist.ifBlank { "ZUN" },
            album = album.ifBlank { "THBWiki 音乐室" }
        )
        if (!queue.isNullOrEmpty()) {
            playlist = queue
        } else if (playlist.none { it.url == url }) {
            playlist = listOf(meta)
        }

        val cur = _state.value
        if (cur.activeUrl == url && mediaPlayer != null && !cur.isBuffering) {
            if (cur.isPlaying) {
                pauseInternal(abandonFocus = true)
            } else {
                resumeInternal()
            }
            return
        }

        startFreshTrack(meta)
    }

    fun playAllFromStart(queue: List<AudioTrackMeta>) {
        if (queue.isEmpty()) return
        playlist = queue
        if (_state.value.playbackMode == AudioPlaybackMode.SINGLE_STOP ||
            _state.value.playbackMode == AudioPlaybackMode.REPEAT_ONE
        ) {
            setPlaybackMode(AudioPlaybackMode.PLAYLIST_ORDER)
        }
        startFreshTrack(queue.first())
    }

    fun toggleCurrentPlayPause() {
        val cur = _state.value
        if (cur.activeUrl.isNullOrBlank()) return
        if (cur.isPlaying) {
            pauseInternal(abandonFocus = true)
        } else if (mediaPlayer != null && !cur.isBuffering) {
            resumeInternal()
        } else {
            currentTrackMeta?.let { startFreshTrack(it) }
        }
    }

    fun skipToNext() {
        if (playlist.size <= 1) return
        val curUrl = _state.value.activeUrl
        val idx = playlist.indexOfFirst { it.url == curUrl }
        val next = playlist[(idx + 1).mod(playlist.size)]
        startFreshTrack(next)
    }

    fun skipToPrevious() {
        if (playlist.size <= 1) return
        val curUrl = _state.value.activeUrl
        val idx = playlist.indexOfFirst { it.url == curUrl }
        val prev = if (idx < 0) playlist.first() else playlist[(idx - 1).mod(playlist.size)]
        startFreshTrack(prev)
    }

    fun stop() {
        playbackToken++
        prepareJob?.cancel()
        prepareJob = null
        resumeOnFocusGain = false
        fadeOutAndReleaseCurrent(durationMs = 140L)
        abandonAudioFocus()
        unregisterNoisyReceiver()
        val mode = _state.value.playbackMode
        _state.value = AudioPlaybackState(
            playbackMode = mode,
            isLooping = mode == AudioPlaybackMode.REPEAT_ONE
        )
        currentTrackMeta = null
        mediaSession?.let { session ->
            runCatching {
                session.setPlaybackState(
                    PlaybackState.Builder()
                        .setState(PlaybackState.STATE_STOPPED, 0L, 0f)
                        .build()
                )
                session.isActive = false
            }
        }
        appContext?.let { ThbAudioPlaybackService.stop(it) }
    }

    fun seekTo(url: String, positionMs: Int) {
        if (_state.value.activeUrl != url) return
        seekCurrent(positionMs)
    }

    private fun seekCurrent(positionMs: Int) {
        val clamped = positionMs.coerceAtLeast(0)
        runCatching {
            mediaPlayer?.seekTo(clamped)
            _state.value = _state.value.copy(positionMs = clamped)
            syncSystemSession(syncNotification = false)
        }
    }

    private fun startFreshTrack(meta: AudioTrackMeta) {
        if (!requestAudioFocus()) {
            _state.value = _state.value.copy(error = "无法获取音频焦点")
            return
        }
        ensureMediaSession()
        registerNoisyReceiver()

        val token = ++playbackToken
        prepareJob?.cancel()
        prepareJob = null

        // Crisp pop-free ramp-down and release of any previously playing MediaPlayer
        fadeOutAndReleaseCurrent(durationMs = 60L)

        currentTrackMeta = meta
        val mode = _state.value.playbackMode
        val repeatOne = mode == AudioPlaybackMode.REPEAT_ONE
        val midi = isMidiUrl(meta.url)

        _state.value = AudioPlaybackState(
            activeUrl = meta.url,
            title = meta.title,
            artist = meta.artist,
            album = meta.album,
            isPlaying = false,
            isBuffering = true,
            playbackMode = mode,
            isLooping = repeatOne,
            isMidi = midi
        )
        syncSystemSession(syncNotification = true)

        prepareJob = scope.launch {
            val dataSource = if (midi) {
                resolveLocalMidiPath(meta.url)
            } else {
                meta.url
            }

            if (token != playbackToken) return@launch

            if (dataSource.isNullOrBlank()) {
                _state.value = _state.value.copy(
                    isPlaying = false,
                    isBuffering = false,
                    error = "MIDI 文件加载失败"
                )
                abandonAudioFocus()
                syncSystemSession(syncNotification = true)
                return@launch
            }

            val mp = MediaPlayer()
            mediaPlayer = mp
            runCatching {
                mp.setAudioAttributes(audioAttributes)
                val ctx = appContext
                if (!midi && ctx != null && (dataSource.startsWith("http://", true) || dataSource.startsWith("https://", true))) {
                    mp.setDataSource(
                        ctx,
                        Uri.parse(dataSource),
                        mapOf(
                            "User-Agent" to ThbWikiSiteConfig.USER_AGENT,
                            "Referer" to ThbWikiSiteConfig.REFERER
                        )
                    )
                } else {
                    mp.setDataSource(dataSource)
                }
                mp.isLooping = _state.value.playbackMode == AudioPlaybackMode.REPEAT_ONE
                mp.setOnPreparedListener { player ->
                    if (token != playbackToken || mediaPlayer !== player) {
                        runCatching { player.release() }
                        return@setOnPreparedListener
                    }
                    // Start at zero gain then smoothly fade in (~75ms) to avoid PCM pop
                    runCatching {
                        player.setVolume(0.0f, 0.0f)
                        currentVolume = 0.0f
                        player.start()
                    }
                    _state.value = _state.value.copy(
                        isPlaying = true,
                        isBuffering = false,
                        durationMs = player.duration.coerceAtLeast(0),
                        positionMs = 0,
                        error = null
                    )
                    fadeJob?.cancel()
                    fadeJob = scope.launch {
                        rampVolume(player, 0.0f, 1.0f, durationMs = 75L, steps = 8)
                    }
                    startTicker()
                    syncSystemSession(syncNotification = true)
                }
                mp.setOnCompletionListener { player ->
                    if (token != playbackToken || mediaPlayer !== player) return@setOnCompletionListener
                    handleTrackCompletion()
                }
                mp.setOnErrorListener { player, _, _ ->
                    if (token != playbackToken || mediaPlayer !== player) return@setOnErrorListener true
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        isBuffering = false,
                        error = if (midi) "MIDI 播放失败" else "播放失败"
                    )
                    stopTicker()
                    abandonAudioFocus()
                    syncSystemSession(syncNotification = true)
                    true
                }
                mp.prepareAsync()
            }.onFailure {
                if (token != playbackToken) return@onFailure
                _state.value = _state.value.copy(
                    isPlaying = false,
                    isBuffering = false,
                    error = if (midi) "无法加载 MIDI" else "无法加载音频"
                )
                releasePlayerImmediate(mp)
                if (mediaPlayer === mp) mediaPlayer = null
                abandonAudioFocus()
                syncSystemSession(syncNotification = true)
            }
        }
    }

    private fun handleTrackCompletion() {
        val mode = _state.value.playbackMode
        if (mode == AudioPlaybackMode.REPEAT_ONE) {
            return
        }
        val curUrl = _state.value.activeUrl
        val idx = playlist.indexOfFirst { it.url == curUrl }
        when (mode) {
            AudioPlaybackMode.PLAYLIST_ORDER -> {
                if (playlist.size > 1 && idx in 0 until playlist.lastIndex) {
                    startFreshTrack(playlist[idx + 1])
                } else {
                    finishNaturally()
                }
            }
            AudioPlaybackMode.PLAYLIST_LOOP -> {
                if (playlist.size > 1 && idx >= 0) {
                    startFreshTrack(playlist[(idx + 1) % playlist.size])
                } else {
                    currentTrackMeta?.let { startFreshTrack(it) } ?: finishNaturally()
                }
            }
            AudioPlaybackMode.SINGLE_STOP -> {
                finishNaturally()
            }
            AudioPlaybackMode.REPEAT_ONE -> Unit
        }
    }

    private fun finishNaturally() {
        _state.value = _state.value.copy(isPlaying = false, positionMs = 0)
        stopTicker()
        abandonAudioFocus()
        syncSystemSession(syncNotification = true)
    }

    /**
     * Smooth NetEase-Cloud-Music-style fade-out on pause (~260ms).
     * UI switches to paused immediately while audio volume glides cleanly to 0 before pause().
     */
    private fun pauseInternal(abandonFocus: Boolean, fadeDurationMs: Long = 260L) {
        val mp = mediaPlayer
        _state.value = _state.value.copy(isPlaying = false)
        stopTicker()
        unregisterNoisyReceiver()
        syncSystemSession(syncNotification = true)

        fadeJob?.cancel()
        if (mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
            val startVol = currentVolume.coerceIn(0f, 1f)
            fadeJob = scope.launch {
                rampVolume(mp, startVol, 0.0f, durationMs = fadeDurationMs, steps = 16)
                // Only pause if user did not resume during the fade
                if (!_state.value.isPlaying && mediaPlayer === mp) {
                    runCatching { mp.pause() }
                    if (abandonFocus) abandonAudioFocus()
                }
            }
        } else {
            runCatching { mp?.pause() }
            if (abandonFocus) abandonAudioFocus()
        }
    }

    /**
     * Smooth gentle fade-in on resume (~150ms).
     */
    private fun resumeInternal() {
        val mp = mediaPlayer ?: return
        if (!requestAudioFocus()) return
        ensureMediaSession()
        registerNoisyReceiver()

        fadeJob?.cancel()
        val wasPlaying = runCatching { mp.isPlaying }.getOrDefault(false)
        val startVol = if (wasPlaying) currentVolume.coerceIn(0f, 1f) else 0.02f
        runCatching {
            if (!wasPlaying) {
                mp.setVolume(startVol, startVol)
                currentVolume = startVol
                mp.start()
            }
        }
        _state.value = _state.value.copy(isPlaying = true, error = null)
        fadeJob = scope.launch {
            rampVolume(mp, startVol, 1.0f, durationMs = 150L, steps = 12)
        }
        startTicker()
        syncSystemSession(syncNotification = true)
    }

    /**
     * Detaches the currently active MediaPlayer immediately and fades it down cleanly
     * over ~60ms before stop()/release(), eliminating PCM clicks/pops on track switch.
     */
    private fun fadeOutAndReleaseCurrent(durationMs: Long) {
        stopTicker()
        fadeJob?.cancel()
        fadeJob = null
        val old = mediaPlayer ?: return
        mediaPlayer = null
        val startVol = currentVolume.coerceIn(0f, 1f)
        val wasPlaying = runCatching { old.isPlaying }.getOrDefault(false)
        if (!wasPlaying || startVol <= 0.01f || durationMs <= 0L) {
            releasePlayerImmediate(old)
            return
        }
        scope.launch {
            val steps = 6
            val stepDelay = (durationMs / steps).coerceAtLeast(8L)
            for (i in 1..steps) {
                val frac = 1f - (i.toFloat() / steps.toFloat())
                val v = (startVol * frac * frac).coerceIn(0f, 1f)
                runCatching { old.setVolume(v, v) }
                delay(stepDelay)
            }
            releasePlayerImmediate(old)
        }
    }

    private fun releasePlayerImmediate(mp: MediaPlayer?) {
        if (mp == null) return
        runCatching {
            mp.setVolume(0f, 0f)
            if (mp.isPlaying) mp.pause()
            mp.stop()
        }
        runCatching { mp.release() }
    }

    private suspend fun rampVolume(
        mp: MediaPlayer,
        from: Float,
        to: Float,
        durationMs: Long,
        steps: Int = 14
    ) {
        if (durationMs <= 0L || steps <= 1) {
            val clamped = to.coerceIn(0f, 1f)
            runCatching { mp.setVolume(clamped, clamped) }
            currentVolume = clamped
            return
        }
        val stepDelay = (durationMs / steps).coerceAtLeast(8L)
        for (i in 1..steps) {
            val t = i.toFloat() / steps.toFloat()
            // Smooth cubic ease-out curve for natural perceptual loudness fade
            val eased = if (to < from) {
                1f - (1f - t) * (1f - t)
            } else {
                t * t * (3f - 2f * t)
            }
            val v = (from + (to - from) * eased).coerceIn(0f, 1f)
            val ok = runCatching { mp.setVolume(v, v) }.isSuccess
            if (!ok) return
            currentVolume = v
            delay(stepDelay)
        }
    }

    private suspend fun resolveLocalMidiPath(url: String): String? = withContext(Dispatchers.IO) {
        val ctx = appContext ?: return@withContext null
        runCatching {
            val dir = File(ctx.cacheDir, "midi_cache").apply { mkdirs() }
            val hash = MessageDigest.getInstance("SHA-256")
                .digest(url.toByteArray())
                .joinToString("") { "%02x".format(it) }
                .take(24)
            val outFile = File(dir, "$hash.mid")
            if (outFile.exists() && outFile.length() > 16L) {
                return@runCatching outFile.absolutePath
            }
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
                .header("Referer", ThbWikiSiteConfig.REFERER)
                .build()
            midiHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val bytes = resp.body?.bytes() ?: return@runCatching null
                if (bytes.size < 16) return@runCatching null
                val tmp = File(dir, "$hash.tmp")
                tmp.writeBytes(bytes)
                if (outFile.exists()) outFile.delete()
                tmp.renameTo(outFile)
                outFile.absolutePath
            }
        }.getOrNull()
    }

    private fun ensureMediaSession() {
        if (mediaSession != null) return
        val ctx = appContext ?: return
        val session = MediaSession(ctx, "${BuildConfig.APPLICATION_ID}.AudioSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    resumeInternal()
                }
                override fun onPause() {
                    pauseInternal(abandonFocus = true)
                }
                override fun onStop() {
                    stop()
                }
                override fun onSeekTo(pos: Long) {
                    seekCurrent(pos.toInt())
                }
                override fun onSkipToNext() {
                    skipToNext()
                }
                override fun onSkipToPrevious() {
                    skipToPrevious()
                }
            })
            isActive = true
        }
        mediaSession = session
    }

    private fun syncSystemSession(syncNotification: Boolean) {
        val st = _state.value
        val session = mediaSession
        if (session != null && !st.activeUrl.isNullOrBlank()) {
            session.isActive = true
            val metadata = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, st.title.ifBlank { "THBWiki 音乐室" })
                .putString(MediaMetadata.METADATA_KEY_ARTIST, st.artist.ifBlank { "ZUN" })
                .putString(MediaMetadata.METADATA_KEY_ALBUM, st.album.ifBlank { "THBWiki" })
                .putLong(MediaMetadata.METADATA_KEY_DURATION, st.durationMs.toLong().coerceAtLeast(0L))
                .build()
            session.setMetadata(metadata)

            var actions = PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SEEK_TO
            if (playlist.size > 1) {
                actions = actions or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS
            }

            val pbState = when {
                st.isBuffering -> PlaybackState.STATE_BUFFERING
                st.isPlaying -> PlaybackState.STATE_PLAYING
                st.error != null -> PlaybackState.STATE_ERROR
                else -> PlaybackState.STATE_PAUSED
            }
            val speed = if (st.isPlaying) 1.0f else 0.0f
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(actions)
                    .setState(pbState, st.positionMs.toLong(), speed)
                    .build()
            )
        }

        if (syncNotification) {
            val ctx = appContext ?: return
            if (!st.activeUrl.isNullOrBlank()) {
                ThbAudioPlaybackService.sync(ctx, isPlayingOrBuffering = st.isPlaying || st.isBuffering)
            } else {
                ThbAudioPlaybackService.stop(ctx)
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        if (hasAudioFocus) return true
        val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()
            .also { audioFocusRequest = it }
        val res = am.requestAudioFocus(req)
        hasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        val req = audioFocusRequest ?: return
        runCatching { am.abandonAudioFocusRequest(req) }
        hasAudioFocus = false
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        val ctx = appContext ?: return
        runCatching {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                ctx.registerReceiver(noisyReceiver, filter)
            }
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        val ctx = appContext ?: return
        runCatching { ctx.unregisterReceiver(noisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (true) {
                val mp = mediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (playing) {
                    val pos = runCatching { mp.currentPosition }.getOrDefault(0)
                    val dur = runCatching { mp.duration }.getOrDefault(_state.value.durationMs)
                    _state.value = _state.value.copy(
                        positionMs = pos.coerceAtLeast(0),
                        durationMs = dur.coerceAtLeast(0)
                    )
                }
                delay(350)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun extractNameFromUrl(url: String): String {
        return url.substringAfterLast('/').substringBefore('?').ifBlank { "BGM" }
    }
}

internal fun playbackModeIcon(mode: AudioPlaybackMode) = when (mode) {
    AudioPlaybackMode.PLAYLIST_ORDER -> Icons.AutoMirrored.Rounded.PlaylistPlay
    AudioPlaybackMode.PLAYLIST_LOOP -> Icons.Rounded.Repeat
    AudioPlaybackMode.REPEAT_ONE -> Icons.Rounded.RepeatOne
    AudioPlaybackMode.SINGLE_STOP -> Icons.Rounded.StopCircle
}

@Composable
fun InlineAudioPlayerBar(
    track: WikiBlock.AudioTrack,
    modifier: Modifier = Modifier
) {
    val playback by InlineAudioController.state.collectAsState()
    val isActive = playback.activeUrl == track.audioUrl
    val isPlaying = isActive && playback.isPlaying
    val isBuffering = isActive && playback.isBuffering
    val positionMs = if (isActive) playback.positionMs else 0
    val durationMs = if (isActive) playback.durationMs else 0
    val errorText = if (isActive) playback.error else null
    val midi = isMidiUrl(track.audioUrl)

    val containerBg by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = tween(240),
        label = "inlineAudioBg"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = containerBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = {
                        InlineAudioController.togglePlay(
                            url = track.audioUrl,
                            title = track.title.ifBlank { track.fileName },
                            artist = track.subtitle.ifBlank { if (midi) "MIDI 合成音源" else "东方Project" }
                        )
                    },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (isPlaying) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = if (isPlaying) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    ),
                    modifier = Modifier.size(44.dp)
                ) {
                    if (isBuffering) {
                        LoadingIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "暂停" else "播放",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = track.title.ifBlank { track.fileName.ifBlank { "BGM" } },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (midi) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Piano,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = "MIDI",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }
                    val meta = buildString {
                        if (midi && track.subtitle.isBlank()) {
                            append("系统合成音源")
                        } else if (track.subtitle.isNotBlank()) {
                            append(track.subtitle)
                        }
                        if (errorText != null) {
                            if (isNotEmpty()) append(" · ")
                            append(errorText)
                        } else if (isActive && durationMs > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("${formatAudioTime(positionMs)} / ${formatAudioTime(durationMs)}")
                        } else if (track.fileName.isNotBlank() && track.title.isNotBlank() && track.fileName != track.title) {
                            if (isNotEmpty()) append(" · ")
                            append(track.fileName)
                        }
                    }
                    if (meta.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = if (isActive && durationMs > 0) FontFamily.Monospace else FontFamily.SansSerif
                            ),
                            color = if (errorText != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = { InlineAudioController.cyclePlaybackMode() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = playbackModeIcon(playback.playbackMode),
                        contentDescription = playback.playbackMode.label,
                        tint = if (playback.playbackMode == AudioPlaybackMode.SINGLE_STOP) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (isActive && durationMs > 0) {
                Slider(
                    value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                    onValueChange = { InlineAudioController.seekTo(track.audioUrl, it.toInt()) },
                    valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                )
            }
        }
    }
}

/**
 * Compact MD3E inline audio/MIDI playback strip embedded directly inside music entry
 * source-file data tables (e.g. MP3格式 / 官方MIDI rows), avoiding extra navigation steps.
 */
@Composable
fun CompactTableAudioPlayer(
    track: WikiBlock.AudioTrack,
    modifier: Modifier = Modifier
) {
    val playback by InlineAudioController.state.collectAsState()
    val isActive = playback.activeUrl == track.audioUrl
    val isPlaying = isActive && playback.isPlaying
    val isBuffering = isActive && playback.isBuffering
    val positionMs = if (isActive) playback.positionMs else 0
    val durationMs = if (isActive) playback.durationMs else 0
    val errorText = if (isActive) playback.error else null
    val midi = isMidiUrl(track.audioUrl)

    val bg by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
        },
        animationSpec = tween(220),
        label = "compactAudioBg"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalIconButton(
                    onClick = {
                        InlineAudioController.togglePlay(
                            url = track.audioUrl,
                            title = track.fileName.ifBlank { track.title.ifBlank { "BGM" } },
                            artist = if (midi) "MIDI 合成音源" else "THBWiki 原声"
                        )
                    },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (isPlaying) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = if (isPlaying) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    ),
                    modifier = Modifier.size(34.dp)
                ) {
                    if (isBuffering) {
                        LoadingIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "暂停" else "试听",
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    val label = when {
                        errorText != null -> errorText
                        isBuffering -> "加载中…"
                        isActive && durationMs > 0 -> "${formatAudioTime(positionMs)} / ${formatAudioTime(durationMs)}"
                        midi -> "试听 MIDI"
                        else -> "立即试听"
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = if (isActive && durationMs > 0) FontFamily.Monospace else FontFamily.SansSerif
                        ),
                        color = when {
                            errorText != null -> MaterialTheme.colorScheme.error
                            isActive -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (midi) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    }
                ) {
                    Text(
                        text = if (midi) "MIDI" else track.audioUrl.substringAfterLast('.').substringBefore('?').uppercase().take(4).ifBlank { "AUDIO" },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        color = if (midi) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            if (isActive && durationMs > 0) {
                Slider(
                    value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                    onValueChange = { InlineAudioController.seekTo(track.audioUrl, it.toInt()) },
                    valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                )
            }
        }
    }
}

internal fun formatAudioTime(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}
