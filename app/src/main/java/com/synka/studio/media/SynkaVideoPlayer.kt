package com.synka.studio.media

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.synka.studio.SynkaEngine
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class VideoQueueItem(val uri: Uri, val title: String)

data class VideoSession(val queue: List<VideoQueueItem>, val index: Int) {
    val current: VideoQueueItem get() = queue[index.coerceIn(0, queue.lastIndex)]
    val hasNext: Boolean get() = index < queue.lastIndex
    val hasPrevious: Boolean get() = index > 0
}

private enum class ResizeMode(val label: String) { FIT("Fit"), STRETCH("Stretch"), CROP("Crop") }
private enum class RotationMode(val label: String) { AUTO("Auto"), LANDSCAPE("Landscape"), PORTRAIT("Portrait") }
private enum class DragMode { NONE, SEEK, BRIGHTNESS, VOLUME }
private enum class EqPanel { NONE, COLOR, SOUND }

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private val Bronze = Color(0xFFD49A45)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

/**
 * Full-screen VLC/MX-style player on SynkaEngine's ExoPlayer.
 * That player has Svara in its audio pipeline, so Sound EQ is heard live;
 * Color EQ is the Classic Arka AGSL shader on the video layer.
 */
@OptIn(UnstableApi::class)
@Composable
fun SynkaVideoPlayer(
    engine: SynkaEngine,
    session: VideoSession,
    onSessionChange: (VideoSession) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val player = engine.exoPlayer
    val isLandscapeUi = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(EqPanel.NONE) }
    var gradeOn by remember { mutableStateOf(true) }
    var resizeMode by remember { mutableStateOf(ResizeMode.FIT) }
    var rotationMode by remember { mutableStateOf(RotationMode.AUTO) }
    var speedIndex by remember { mutableIntStateOf(SPEEDS.indexOf(1f)) }
    var videoAspect by remember { mutableFloatStateOf(16f / 9f) }

    // Gesture feedback
    var dragMode by remember { mutableStateOf(DragMode.NONE) }
    var seekPreviewMs by remember { mutableLongStateOf(0L) }
    var brightness by remember { mutableFloatStateOf(-1f) }
    var volumeFraction by remember { mutableFloatStateOf(0f) }
    var doubleTapLabel by remember { mutableStateOf<String?>(null) }
    var doubleTapTick by remember { mutableIntStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }

    val currentSession by rememberUpdatedState(session)
    val latestOnSessionChange by rememberUpdatedState(onSessionChange)
    val durationMs = engine.audioDurationMs
    val positionMs = engine.audioPositionMs
    val isPlaying = engine.isAudioPlaying

    fun poke() {
        interactionTick++
    }

    fun seekBy(deltaMs: Long) {
        val target = (engine.audioPositionMs + deltaMs).coerceIn(0L, max(engine.audioDurationMs, 0L))
        engine.seekTo(target)
        poke()
    }

    fun goTo(index: Int) {
        val s = currentSession
        if (index !in s.queue.indices) return
        val next = s.copy(index = index)
        engine.setVisualMedia(next.current.uri, isVideo = true)
        latestOnSessionChange(next)
        poke()
    }

    // Take over video output; give it back + restore the window when the player closes.
    DisposableEffect(Unit) {
        engine.setExternalVideoSurfaceActive(true)
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insets = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        brightness = window?.attributes?.screenBrightness ?: -1f

        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoAspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && currentSession.hasNext) {
                    goTo(currentSession.index + 1)
                }
            }
        }
        player.addListener(listener)
        player.videoSize.let { vs ->
            if (vs.width > 0 && vs.height > 0) videoAspect = vs.width * vs.pixelWidthHeightRatio / vs.height
        }

        onDispose {
            player.removeListener(listener)
            engine.pauseAudio()
            engine.setPlaybackSpeed(1f)
            engine.setExternalVideoSurfaceActive(false)
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
            }
            insets?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Orientation follows the video (Auto) or the user's lock.
    LaunchedEffect(rotationMode, videoAspect) {
        activity?.requestedOrientation = when (rotationMode) {
            RotationMode.AUTO -> if (videoAspect >= 1f) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
            RotationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            RotationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    // Auto-hide controls while playing.
    LaunchedEffect(controlsVisible, interactionTick, isPlaying, panel, scrubbing) {
        if (controlsVisible && isPlaying && panel == EqPanel.NONE && !scrubbing) {
            delay(3500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(doubleTapTick) {
        if (doubleTapLabel != null) {
            delay(650L)
            doubleTapLabel = null
        }
    }

    BackHandler {
        when {
            panel != EqPanel.NONE -> panel = EqPanel.NONE
            locked -> { controlsVisible = true; poke() }
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // ---------- Video ----------
        BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val containerAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 1f
            val surfaceModifier = when (resizeMode) {
                ResizeMode.STRETCH -> Modifier.fillMaxSize()
                ResizeMode.FIT -> Modifier.aspectRatio(videoAspect)
                ResizeMode.CROP -> {
                    val scale = if (videoAspect > containerAspect) {
                        videoAspect / containerAspect
                    } else {
                        containerAspect / videoAspect
                    }
                    Modifier
                        .aspectRatio(videoAspect)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                }
            }
            PlayerSurface(
                player = player,
                surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                modifier = surfaceModifier.synkaArkaGrade(engine.activeArka, gradeOn && engine.isMasterEnabled)
            )
        }

        // ---------- Gestures ----------
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(locked) {
                    detectTapGestures(
                        onTap = {
                            if (panel != EqPanel.NONE) {
                                panel = EqPanel.NONE
                            } else {
                                controlsVisible = !controlsVisible
                            }
                            poke()
                        },
                        onDoubleTap = { offset ->
                            if (locked) return@detectTapGestures
                            val third = size.width / 3f
                            when {
                                offset.x < third -> {
                                    seekBy(-10_000L)
                                    doubleTapLabel = "« 10s"
                                }
                                offset.x > third * 2 -> {
                                    seekBy(10_000L)
                                    doubleTapLabel = "10s »"
                                }
                                else -> engine.togglePlayPause()
                            }
                            doubleTapTick++
                        }
                    )
                }
                .pointerInput(locked) {
                    if (locked) return@pointerInput
                    var startX = 0f
                    var accX = 0f
                    var accY = 0f
                    var startPos = 0L
                    var startVolume = 0f
                    var startBrightness = 0.5f
                    detectDragGestures(
                        onDragStart = { offset ->
                            startX = offset.x
                            accX = 0f
                            accY = 0f
                            dragMode = DragMode.NONE
                            startPos = engine.audioPositionMs
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
                            val current = activity?.window?.attributes?.screenBrightness ?: -1f
                            startBrightness = if (current in 0f..1f) {
                                current
                            } else {
                                // No override yet: start from the phone's real brightness, not 50%
                                val sys = runCatching {
                                    Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                                }.getOrDefault(128)
                                (sys / 255f).coerceIn(0.01f, 1f)
                            }
                        },
                        onDragEnd = {
                            if (dragMode == DragMode.SEEK) engine.seekTo(seekPreviewMs)
                            dragMode = DragMode.NONE
                            poke()
                        },
                        onDragCancel = { dragMode = DragMode.NONE },
                        onDrag = { change, amount ->
                            change.consume()
                            accX += amount.x
                            accY += amount.y
                            if (dragMode == DragMode.NONE) {
                                dragMode = when {
                                    abs(accX) > abs(accY) -> DragMode.SEEK
                                    startX < size.width / 2f -> DragMode.BRIGHTNESS
                                    else -> DragMode.VOLUME
                                }
                            }
                            when (dragMode) {
                                DragMode.SEEK -> {
                                    // Full screen width = 90 seconds, like MX Player
                                    val delta = (accX / size.width * 90_000f).toLong()
                                    seekPreviewMs = (startPos + delta).coerceIn(0L, max(engine.audioDurationMs, 0L))
                                }
                                DragMode.BRIGHTNESS -> {
                                    val b = (startBrightness - accY / (size.height * 0.8f)).coerceIn(0.01f, 1f)
                                    brightness = b
                                    activity?.window?.let { w ->
                                        val lp = w.attributes
                                        lp.screenBrightness = b
                                        w.attributes = lp
                                    }
                                }
                                DragMode.VOLUME -> {
                                    val v = (startVolume - accY / (size.height * 0.8f)).coerceIn(0f, 1f)
                                    volumeFraction = v
                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                    audioManager.setStreamVolume(
                                        AudioManager.STREAM_MUSIC,
                                        (v * maxVol).roundToInt(),
                                        0
                                    )
                                }
                                DragMode.NONE -> Unit
                            }
                        }
                    )
                }
        )

        // ---------- Gesture feedback ----------
        val feedback: Pair<ImageVector?, String>? = when (dragMode) {
            DragMode.SEEK -> {
                val diff = seekPreviewMs - engine.audioPositionMs
                val sign = if (diff >= 0) "+" else "-"
                null to "${formatTime(seekPreviewMs)}  ($sign${formatTime(abs(diff))})"
            }
            DragMode.BRIGHTNESS -> Icons.Default.BrightnessMedium to "${(brightness * 100).roundToInt()}%"
            DragMode.VOLUME -> Icons.AutoMirrored.Filled.VolumeUp to "${(volumeFraction * 100).roundToInt()}%"
            DragMode.NONE -> doubleTapLabel?.let { null to it }
        }
        feedback?.let { (icon, text) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // ---------- Locked state ----------
        if (locked) {
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 24.dp)
            ) {
                RoundIcon(Icons.Default.Lock, "Unlock", size = 52) {
                    locked = false
                    controlsVisible = true
                    poke()
                }
            }
        }

        // ---------- Controls ----------
        AnimatedVisibility(
            visible = controlsVisible && !locked && panel == EqPanel.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close", tint = Color.White)
                    }
                    Text(
                        text = session.current.title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    EqButton(Icons.Default.Palette, "Color EQ") { panel = EqPanel.COLOR; poke() }
                    Spacer(Modifier.width(6.dp))
                    EqButton(Icons.Default.GraphicEq, "Sound EQ") { panel = EqPanel.SOUND; poke() }
                }

                // Center transport
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    RoundIcon(Icons.Default.SkipPrevious, "Previous", enabled = session.hasPrevious) { goTo(session.index - 1) }
                    RoundIcon(Icons.Default.Replay10, "Back 10 seconds") { seekBy(-10_000L) }
                    RoundIcon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (isPlaying) "Pause" else "Play",
                        size = 64
                    ) {
                        engine.togglePlayPause()
                        poke()
                    }
                    RoundIcon(Icons.Default.Forward10, "Forward 10 seconds") { seekBy(10_000L) }
                    RoundIcon(Icons.Default.SkipNext, "Next", enabled = session.hasNext) { goTo(session.index + 1) }
                }

                // Bottom bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            formatTime(if (scrubbing) scrubMs else positionMs),
                            color = Color.White,
                            fontSize = 12.sp
                        )
                        Slider(
                            value = if (durationMs > 0) {
                                ((if (scrubbing) scrubMs else positionMs).toFloat() / durationMs).coerceIn(0f, 1f)
                            } else {
                                0f
                            },
                            onValueChange = { f ->
                                scrubbing = true
                                scrubMs = (f * durationMs).toLong()
                                poke()
                            },
                            onValueChangeFinished = {
                                engine.seekTo(scrubMs)
                                scrubbing = false
                                poke()
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = Bronze,
                                activeTrackColor = Bronze,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp)
                        )
                        Text(formatTime(durationMs), color = Color.White, fontSize = 12.sp)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(onClick = { locked = true; poke() }) {
                            Icon(Icons.Default.LockOpen, contentDescription = "Lock controls", tint = Color.White)
                        }
                        PillButton("${SPEEDS[speedIndex]}x") {
                            speedIndex = (speedIndex + 1) % SPEEDS.size
                            engine.setPlaybackSpeed(SPEEDS[speedIndex])
                            poke()
                        }
                        PillButton(resizeMode.label, Icons.Default.AspectRatio) {
                            resizeMode = ResizeMode.entries[(resizeMode.ordinal + 1) % ResizeMode.entries.size]
                            poke()
                        }
                        PillButton(rotationMode.label, Icons.Default.ScreenRotation) {
                            rotationMode = RotationMode.entries[(rotationMode.ordinal + 1) % RotationMode.entries.size]
                            poke()
                        }
                    }
                }
            }
        }

        // ---------- EQ panels: side sheet in landscape, bottom sheet in portrait ----------
        if (panel != EqPanel.NONE) {
            val panelModifier = if (isLandscapeUi) {
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .widthIn(max = 380.dp)
                    .fillMaxWidth(0.46f)
                    .padding(8.dp)
            } else {
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.58f)
                    .padding(8.dp)
            }
            when (panel) {
                EqPanel.COLOR -> VideoColorEqPanel(
                    engine = engine,
                    gradeOn = gradeOn,
                    onGradeOnChange = { gradeOn = it },
                    onClose = { panel = EqPanel.NONE },
                    modifier = panelModifier
                )
                EqPanel.SOUND -> VideoSoundEqPanel(
                    engine = engine,
                    onClose = { panel = EqPanel.NONE },
                    modifier = panelModifier
                )
                EqPanel.NONE -> Unit
            }
        }
    }
}

@Composable
private fun RoundIcon(
    icon: ImageVector,
    description: String,
    size: Int = 46,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.3f),
            modifier = Modifier.size((size * 0.55f).dp)
        )
    }
}

@Composable
private fun EqButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Bronze.copy(alpha = 0.18f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = Bronze, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = Bronze, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PillButton(label: String, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(label, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
