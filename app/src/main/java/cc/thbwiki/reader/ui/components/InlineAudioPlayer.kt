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
import android.os.Build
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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.audio.ThbAudioPlaybackService
import cc.thbwiki.reader.data.model.WikiBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
    val isLooping: Boolean = true,
    val error: String? = null
)

/**
 * Single-instance native MediaPlayer controller with proper Android system registration:
 * - AudioFocus (AudioFocusRequest USAGE_MEDIA / CONTENT_TYPE_MUSIC)
 * - ACTION_AUDIO_BECOMING_NOISY headphone unplug auto-pause
 * - System MediaSession + MediaMetadata + PlaybackState + Callback
 * - Foreground MediaPlaybackService notification (Control Center / Lock Screen / Bluetooth)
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
    private var playlist: List<AudioTrackMeta> = emptyList()
    private var currentTrackMeta: AudioTrackMeta? = null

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
                pauseInternal(abandonFocus = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeOnFocusGain = _state.value.isPlaying
                pauseInternal(abandonFocus = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                runCatching { mediaPlayer?.setVolume(0.25f, 0.25f) }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                runCatching { mediaPlayer?.setVolume(1.0f, 1.0f) }
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    resumeInternal()
                }
            }
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pauseInternal(abandonFocus = true)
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
        resumeOnFocusGain = false
        releasePlayer()
        abandonAudioFocus()
        unregisterNoisyReceiver()
        val looping = _state.value.isLooping
        _state.value = AudioPlaybackState(isLooping = looping)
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

    fun toggleLoop() {
        val nextLoop = !_state.value.isLooping
        runCatching { mediaPlayer?.isLooping = nextLoop }
        _state.value = _state.value.copy(isLooping = nextLoop)
    }

    private fun startFreshTrack(meta: AudioTrackMeta) {
        if (!requestAudioFocus()) {
            _state.value = _state.value.copy(error = "无法获取音频焦点")
            return
        }
        ensureMediaSession()
        registerNoisyReceiver()

        releasePlayer()
        currentTrackMeta = meta
        val looping = _state.value.isLooping
        _state.value = AudioPlaybackState(
            activeUrl = meta.url,
            title = meta.title,
            artist = meta.artist,
            album = meta.album,
            isPlaying = false,
            isBuffering = true,
            isLooping = looping
        )
        syncSystemSession(syncNotification = true)

        val mp = MediaPlayer()
        mediaPlayer = mp
        runCatching {
            mp.setAudioAttributes(audioAttributes)
            mp.setDataSource(meta.url)
            mp.isLooping = looping
            mp.setOnPreparedListener { player ->
                player.start()
                _state.value = _state.value.copy(
                    isPlaying = true,
                    isBuffering = false,
                    durationMs = player.duration.coerceAtLeast(0),
                    positionMs = 0,
                    error = null
                )
                startTicker()
                syncSystemSession(syncNotification = true)
            }
            mp.setOnCompletionListener {
                if (!it.isLooping) {
                    if (playlist.size > 1) {
                        skipToNext()
                    } else {
                        _state.value = _state.value.copy(isPlaying = false, positionMs = 0)
                        stopTicker()
                        abandonAudioFocus()
                        syncSystemSession(syncNotification = true)
                    }
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                _state.value = _state.value.copy(
                    isPlaying = false,
                    isBuffering = false,
                    error = "播放失败"
                )
                stopTicker()
                abandonAudioFocus()
                syncSystemSession(syncNotification = true)
                true
            }
            mp.prepareAsync()
        }.onFailure {
            _state.value = _state.value.copy(
                isPlaying = false,
                isBuffering = false,
                error = "无法加载音频"
            )
            releasePlayer()
            abandonAudioFocus()
            syncSystemSession(syncNotification = true)
        }
    }

    private fun pauseInternal(abandonFocus: Boolean) {
        runCatching { mediaPlayer?.pause() }
        _state.value = _state.value.copy(isPlaying = false)
        stopTicker()
        unregisterNoisyReceiver()
        if (abandonFocus) {
            abandonAudioFocus()
        }
        syncSystemSession(syncNotification = true)
    }

    private fun resumeInternal() {
        if (!requestAudioFocus()) return
        ensureMediaSession()
        registerNoisyReceiver()
        runCatching {
            mediaPlayer?.setVolume(1.0f, 1.0f)
            mediaPlayer?.start()
        }
        _state.value = _state.value.copy(isPlaying = true, error = null)
        startTicker()
        syncSystemSession(syncNotification = true)
    }

    private fun ensureMediaSession() {
        if (mediaSession != null) return
        val ctx = appContext ?: return
        val session = MediaSession(ctx, "THBWikiAudioSession").apply {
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
                delay(400)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun releasePlayer() {
        stopTicker()
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    private fun extractNameFromUrl(url: String): String {
        return url.substringAfterLast('/').substringBefore('?').ifBlank { "BGM" }
    }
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

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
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
                            artist = track.subtitle.ifBlank { "东方Project" }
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
                    Text(
                        text = track.title.ifBlank { track.fileName.ifBlank { "BGM" } },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildString {
                        if (track.subtitle.isNotBlank()) append(track.subtitle)
                        if (errorText != null) {
                            if (isNotEmpty()) append(" · ")
                            append(errorText)
                        } else if (isActive && durationMs > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("${formatAudioTime(positionMs)} / ${formatAudioTime(durationMs)}")
                        } else if (track.fileName.isNotBlank() && track.title.isNotBlank()) {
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
                    onClick = { InlineAudioController.toggleLoop() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (playback.isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "循环",
                        tint = if (playback.isLooping) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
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

internal fun formatAudioTime(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}
