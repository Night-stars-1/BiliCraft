package io.github.bilimisc.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bilimisc.config.MiscConfigState
import io.github.bilimisc.config.MiscPrefs
import kotlinx.coroutines.launch
import io.github.bilimisc.ui.adaptive.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val BiliPink = Color(0xFFFB7299)
private val BiliSky = Color(0xFF23ADE5)
private val BiliAmber = Color(0xFFD97706)
private val BiliRose = Color(0xFFE11D48)

private fun Modifier.dashedBorder(color: Color, radiusDp: Float = 9f): Modifier = drawBehind {
    val stroke = Stroke(
        width = 1.15.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f),
    )
    drawRoundRect(
        color = color,
        cornerRadius = CornerRadius(radiusDp.dp.toPx(), radiusDp.dp.toPx()),
        style = stroke,
    )
}

/* ---------- Lightweight Crisp Vector Glyph Helpers ---------- */

private enum class MiniGlyph {
    THUMB_UP,
    THUMB_DOWN,
    COIN,
    STAR,
    SHARE,
    PLAY,
    DOWNLOAD,
    HISTORY,
    WATCH_LATER,
    SHIRT,
    WALLET,
    LIVE_TV,
    BULB,
    HEADSET,
    AUDIO,
    GEAR,
    HOME,
    DYNAMIC,
    MALL,
    MINE_TV,
    SCAN,
    MOON,
    PIN_ON,
    PIN_OFF,
}

@Composable
private fun BiliVectorIcon(
    glyph: MiniGlyph,
    tint: Color,
    size: Dp = 16.dp,
    filled: Boolean = false,
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = (w * 0.105f).coerceAtLeast(1.2.dp.toPx())
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (glyph) {
            MiniGlyph.PLAY -> {
                val p = Path().apply {
                    moveTo(w * 0.28f, h * 0.20f)
                    lineTo(w * 0.80f, h * 0.50f)
                    lineTo(w * 0.28f, h * 0.80f)
                    close()
                }
                drawPath(p, color = tint)
            }
            MiniGlyph.THUMB_UP -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.44f),
                    size = Size(w * 0.18f, h * 0.42f),
                    cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                )
                val p = Path().apply {
                    moveTo(w * 0.37f, h * 0.46f)
                    lineTo(w * 0.50f, h * 0.18f)
                    quadraticTo(w * 0.62f, h * 0.16f, w * 0.60f, h * 0.34f)
                    lineTo(w * 0.58f, h * 0.42f)
                    lineTo(w * 0.80f, h * 0.42f)
                    quadraticTo(w * 0.88f, h * 0.42f, w * 0.86f, h * 0.52f)
                    lineTo(w * 0.80f, h * 0.80f)
                    quadraticTo(w * 0.78f, h * 0.86f, w * 0.70f, h * 0.86f)
                    lineTo(w * 0.37f, h * 0.86f)
                    close()
                }
                drawPath(p, color = tint)
            }
            MiniGlyph.THUMB_DOWN -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.68f, h * 0.14f),
                    size = Size(w * 0.18f, h * 0.42f),
                    cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                )
                val p = Path().apply {
                    moveTo(w * 0.63f, h * 0.54f)
                    lineTo(w * 0.50f, h * 0.82f)
                    quadraticTo(w * 0.38f, h * 0.84f, w * 0.40f, h * 0.66f)
                    lineTo(w * 0.42f, h * 0.58f)
                    lineTo(w * 0.20f, h * 0.58f)
                    quadraticTo(w * 0.12f, h * 0.58f, w * 0.14f, h * 0.48f)
                    lineTo(w * 0.20f, h * 0.20f)
                    quadraticTo(w * 0.22f, h * 0.14f, w * 0.30f, h * 0.14f)
                    lineTo(w * 0.63f, h * 0.14f)
                    close()
                }
                drawPath(p, color = tint)
            }
            MiniGlyph.COIN -> {
                drawCircle(color = tint, radius = w * 0.40f)
                // White "币" horizontal + vertical strokes inside coin
                val inner = if (tint.luminance() > 0.5f) Color(0xFF18191C) else Color.White
                drawLine(inner, Offset(w * 0.32f, h * 0.36f), Offset(w * 0.68f, h * 0.36f), sw)
                drawLine(inner, Offset(w * 0.50f, h * 0.36f), Offset(w * 0.50f, h * 0.72f), sw)
                drawLine(inner, Offset(w * 0.36f, h * 0.50f), Offset(w * 0.36f, h * 0.66f), sw * 0.85f)
                drawLine(inner, Offset(w * 0.64f, h * 0.50f), Offset(w * 0.64f, h * 0.66f), sw * 0.85f)
            }
            MiniGlyph.STAR -> {
                val p = Path().apply {
                    moveTo(w * 0.50f, h * 0.12f)
                    lineTo(w * 0.61f, h * 0.38f)
                    lineTo(w * 0.89f, h * 0.40f)
                    lineTo(w * 0.67f, h * 0.58f)
                    lineTo(w * 0.74f, h * 0.86f)
                    lineTo(w * 0.50f, h * 0.71f)
                    lineTo(w * 0.26f, h * 0.86f)
                    lineTo(w * 0.33f, h * 0.58f)
                    lineTo(w * 0.11f, h * 0.40f)
                    lineTo(w * 0.39f, h * 0.38f)
                    close()
                }
                if (filled) drawPath(p, color = tint) else drawPath(p, color = tint, style = stroke)
            }
            MiniGlyph.SHARE -> {
                val p = Path().apply {
                    moveTo(w * 0.54f, h * 0.18f)
                    lineTo(w * 0.86f, h * 0.46f)
                    lineTo(w * 0.54f, h * 0.74f)
                    lineTo(w * 0.54f, h * 0.57f)
                    quadraticTo(w * 0.28f, h * 0.57f, w * 0.16f, h * 0.80f)
                    quadraticTo(w * 0.18f, h * 0.40f, w * 0.54f, h * 0.36f)
                    close()
                }
                drawPath(p, color = tint)
            }
            MiniGlyph.DOWNLOAD -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.22f),
                    size = Size(w * 0.72f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.50f, h * 0.36f), Offset(w * 0.50f, h * 0.64f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.54f), Offset(w * 0.50f, h * 0.66f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.54f), Offset(w * 0.50f, h * 0.66f), sw, StrokeCap.Round)
            }
            MiniGlyph.HISTORY -> {
                drawCircle(color = tint, radius = w * 0.36f, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.30f), Offset(w * 0.50f, h * 0.52f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.66f, h * 0.60f), sw, StrokeCap.Round)
            }
            MiniGlyph.WATCH_LATER -> {
                drawCircle(color = tint, radius = w * 0.36f, style = stroke)
                val p = Path().apply {
                    moveTo(w * 0.43f, h * 0.36f)
                    lineTo(w * 0.65f, h * 0.50f)
                    lineTo(w * 0.43f, h * 0.64f)
                    close()
                }
                drawPath(p, color = tint)
            }
            MiniGlyph.SHIRT -> {
                val p = Path().apply {
                    moveTo(w * 0.34f, h * 0.18f)
                    quadraticTo(w * 0.50f, h * 0.28f, w * 0.66f, h * 0.18f)
                    lineTo(w * 0.86f, h * 0.32f)
                    lineTo(w * 0.76f, h * 0.48f)
                    lineTo(w * 0.68f, h * 0.44f)
                    lineTo(w * 0.68f, h * 0.84f)
                    lineTo(w * 0.32f, h * 0.84f)
                    lineTo(w * 0.32f, h * 0.44f)
                    lineTo(w * 0.24f, h * 0.48f)
                    lineTo(w * 0.14f, h * 0.32f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
            }
            MiniGlyph.WALLET -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.24f),
                    size = Size(w * 0.72f, h * 0.54f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.58f, h * 0.43f),
                    size = Size(w * 0.28f, h * 0.18f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke,
                )
            }
            MiniGlyph.LIVE_TV, MiniGlyph.MINE_TV -> {
                drawLine(tint, Offset(w * 0.34f, h * 0.16f), Offset(w * 0.44f, h * 0.28f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.66f, h * 0.16f), Offset(w * 0.56f, h * 0.28f), sw, StrokeCap.Round)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.28f),
                    size = Size(w * 0.72f, h * 0.54f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.38f, h * 0.50f), Offset(w * 0.38f, h * 0.58f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.50f), Offset(w * 0.62f, h * 0.58f), sw, StrokeCap.Round)
            }
            MiniGlyph.BULB -> {
                drawCircle(color = tint, radius = w * 0.26f, center = Offset(w * 0.50f, h * 0.42f), style = stroke)
                drawLine(tint, Offset(w * 0.40f, h * 0.74f), Offset(w * 0.60f, h * 0.74f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.44f, h * 0.84f), Offset(w * 0.56f, h * 0.84f), sw, StrokeCap.Round)
            }
            MiniGlyph.HEADSET, MiniGlyph.AUDIO -> {
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.18f, h * 0.20f),
                    size = Size(w * 0.64f, h * 0.56f),
                    style = stroke,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.50f),
                    size = Size(w * 0.16f, h * 0.28f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.70f, h * 0.50f),
                    size = Size(w * 0.16f, h * 0.28f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke,
                )
            }
            MiniGlyph.GEAR -> {
                drawCircle(color = tint, radius = w * 0.34f, style = stroke)
                drawCircle(color = tint, radius = w * 0.12f, style = stroke)
            }
            MiniGlyph.HOME -> {
                val p = Path().apply {
                    moveTo(w * 0.16f, h * 0.46f)
                    lineTo(w * 0.50f, h * 0.18f)
                    lineTo(w * 0.84f, h * 0.46f)
                    lineTo(w * 0.84f, h * 0.82f)
                    lineTo(w * 0.16f, h * 0.82f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.42f, h * 0.62f), Offset(w * 0.58f, h * 0.62f), sw, StrokeCap.Round)
            }
            MiniGlyph.DYNAMIC -> {
                drawCircle(color = tint, radius = w * 0.14f, center = Offset(w * 0.50f, h * 0.28f), style = stroke)
                drawCircle(color = tint, radius = w * 0.14f, center = Offset(w * 0.50f, h * 0.72f), style = stroke)
                drawCircle(color = tint, radius = w * 0.14f, center = Offset(w * 0.28f, h * 0.50f), style = stroke)
                drawCircle(color = tint, radius = w * 0.14f, center = Offset(w * 0.72f, h * 0.50f), style = stroke)
            }
            MiniGlyph.MALL -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.18f, h * 0.32f),
                    size = Size(w * 0.64f, h * 0.52f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = stroke,
                )
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.34f, h * 0.16f),
                    size = Size(w * 0.32f, h * 0.30f),
                    style = stroke,
                )
            }
            MiniGlyph.SCAN -> {
                drawLine(tint, Offset(w * 0.18f, h * 0.50f), Offset(w * 0.82f, h * 0.50f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.20f, h * 0.20f), Offset(w * 0.36f, h * 0.20f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.20f, h * 0.20f), Offset(w * 0.20f, h * 0.36f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.80f, h * 0.20f), Offset(w * 0.64f, h * 0.20f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.80f, h * 0.20f), Offset(w * 0.80f, h * 0.36f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.20f, h * 0.80f), Offset(w * 0.36f, h * 0.80f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.20f, h * 0.80f), Offset(w * 0.20f, h * 0.64f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.80f, h * 0.80f), Offset(w * 0.64f, h * 0.80f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.80f, h * 0.80f), Offset(w * 0.80f, h * 0.64f), sw, StrokeCap.Round)
            }
            MiniGlyph.MOON -> {
                drawArc(
                    color = tint,
                    startAngle = 40f,
                    sweepAngle = 240f,
                    useCenter = false,
                    topLeft = Offset(w * 0.20f, h * 0.20f),
                    size = Size(w * 0.60f, h * 0.60f),
                    style = stroke,
                )
            }
            MiniGlyph.PIN_ON, MiniGlyph.PIN_OFF -> {
                // Classic diagonal pushpin (tilted 45 deg, head top-right, needle bottom-left)
                val body = Path().apply {
                    moveTo(w * 0.56f, h * 0.16f)
                    lineTo(w * 0.84f, h * 0.44f)
                    lineTo(w * 0.72f, h * 0.54f)
                    lineTo(w * 0.64f, h * 0.48f)
                    lineTo(w * 0.50f, h * 0.62f)
                    lineTo(w * 0.56f, h * 0.70f)
                    lineTo(w * 0.46f, h * 0.78f)
                    lineTo(w * 0.22f, h * 0.54f)
                    lineTo(w * 0.30f, h * 0.44f)
                    lineTo(w * 0.38f, h * 0.50f)
                    lineTo(w * 0.52f, h * 0.36f)
                    lineTo(w * 0.46f, h * 0.28f)
                    close()
                }
                if (glyph == MiniGlyph.PIN_ON) {
                    drawPath(body, color = tint)
                } else {
                    drawPath(body, color = tint, style = stroke)
                }
                // Needle pointing bottom-left
                drawLine(
                    color = tint,
                    start = Offset(w * 0.34f, h * 0.66f),
                    end = Offset(w * 0.16f, h * 0.84f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round,
                )
                if (glyph == MiniGlyph.PIN_OFF) {
                    // Clean diagonal slash to indicate unpinned / floating disabled
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.18f, h * 0.18f),
                        end = Offset(w * 0.84f, h * 0.84f),
                        strokeWidth = sw * 1.15f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawProgressBar(progress: Float) {
    val barY = size.height - 2.dp.toPx()
    drawLine(
        color = Color.White.copy(alpha = 0.22f),
        start = Offset(0f, barY),
        end = Offset(size.width, barY),
        strokeWidth = 2.dp.toPx(),
    )
    drawLine(
        color = BiliPink,
        start = Offset(0f, barY),
        end = Offset(size.width * progress, barY),
        strokeWidth = 2.dp.toPx(),
    )
}

internal object FloatingPreviewPosStore {
    private const val PREF_NAME = "bili_misc_ui_state"
    private const val KEY_SNAP_LEFT = "pip_snap_left"
    private const val KEY_OFFSET_Y_DP = "pip_offset_y_dp"
    private const val KEY_PIN_ENABLED = "pip_pin_enabled"

    @Volatile
    private var loaded = false
    @Volatile
    private var cachedSnapLeft = false
    @Volatile
    private var cachedOffsetYDp = 0f

    internal val pinEnabledState = mutableStateOf(true)

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val sp = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            cachedSnapLeft = sp.getBoolean(KEY_SNAP_LEFT, false)
            cachedOffsetYDp = sp.getFloat(KEY_OFFSET_Y_DP, 0f).coerceAtLeast(0f)
            pinEnabledState.value = sp.getBoolean(KEY_PIN_ENABLED, true)
            loaded = true
        }
    }

    fun isSnapLeft(context: Context): Boolean {
        ensureLoaded(context)
        return cachedSnapLeft
    }

    fun getOffsetYDp(context: Context): Float {
        ensureLoaded(context)
        return cachedOffsetYDp
    }

    fun isPinEnabled(context: Context): Boolean {
        ensureLoaded(context)
        return pinEnabledState.value
    }

    fun setPinEnabled(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        pinEnabledState.value = enabled
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PIN_ENABLED, enabled)
            .apply()
    }

    fun save(context: Context, snapLeft: Boolean, offsetYDp: Float) {
        val safeY = offsetYDp.coerceAtLeast(0f)
        cachedSnapLeft = snapLeft
        cachedOffsetYDp = safeY
        loaded = true
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SNAP_LEFT, snapLeft)
            .putFloat(KEY_OFFSET_Y_DP, safeY)
            .apply()
    }
}

@Composable
internal fun rememberFloatingPreviewPinned(): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        FloatingPreviewPosStore.isPinEnabled(context)
    }
    val pinned = FloatingPreviewPosStore.pinEnabledState.value
    val toggle: () -> Unit = {
        FloatingPreviewPosStore.setPinEnabled(context, !FloatingPreviewPosStore.isPinEnabled(context))
    }
    return pinned to toggle
}

@Composable
private fun PreviewCardPinButton() {
    val (pinned, togglePin) = rememberFloatingPreviewPinned()
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(
                if (pinned) {
                    BiliPink.copy(alpha = 0.14f)
                } else {
                    MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                },
            )
            .clickable { togglePin() },
        contentAlignment = Alignment.Center,
    ) {
        BiliVectorIcon(
            glyph = if (pinned) MiniGlyph.PIN_ON else MiniGlyph.PIN_OFF,
            tint = if (pinned) BiliPink else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            size = 15.dp,
        )
    }
}

/**
 * Reusable scroll-triggered floating PiP preview overlay.
 *
 * When the full-size top preview scrolls off screen (and pin mode is enabled), this smoothly
 * shrinks into a draggable picture-in-picture floating mini-window.
 * - Drag anywhere on screen; releasing automatically snaps smoothly to the nearest left/right edge
 * - Remembers docked edge, vertical position, and pin-enabled toggle across pages and restarts
 * - Tap the top-right pin icon to unpin (disables floating preview until re-enabled from top bar)
 * - Tap the preview body/title to smoothly scroll back to top
 */
@Composable
internal fun BoxScope.FloatingPreviewOverlay(
    visible: Boolean,
    topPadding: Dp,
    title: String = "实时预览",
    pipWidth: Dp = 172.dp,
    sourceWidth: Dp = 344.dp,
    onTogglePin: () -> Unit,
    onTapExpand: () -> Unit,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var snapLeft by remember { mutableStateOf(FloatingPreviewPosStore.isSnapLeft(context)) }
    val offsetXAnim = remember { Animatable(0f) }
    val offsetYAnim = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }

    var containerWidthPx by remember { mutableIntStateOf(0) }
    var containerHeightPx by remember { mutableIntStateOf(0) }
    var pipWidthPx by remember { mutableIntStateOf(0) }
    var pipHeightPx by remember { mutableIntStateOf(0) }

    val marginPx = with(density) { 12.dp.toPx() }
    val topInsetPx = with(density) { (topPadding + 8.dp).toPx() }
    val bottomMarginPx = with(density) { 36.dp.toPx() }
    val estimatedPipWidthPx = with(density) { pipWidth.roundToPx() }

    LaunchedEffect(containerWidthPx, containerHeightPx, pipWidthPx, pipHeightPx, visible) {
        if (isDragging || containerWidthPx <= 0) return@LaunchedEffect
        val effectivePipW = if (pipWidthPx > 0) pipWidthPx else estimatedPipWidthPx
        val savedSnapLeft = FloatingPreviewPosStore.isSnapLeft(context)
        snapLeft = savedSnapLeft
        val minX = -(containerWidthPx - effectivePipW - marginPx * 2f).coerceAtLeast(0f)
        val maxY = (containerHeightPx - topInsetPx - pipHeightPx - bottomMarginPx).coerceAtLeast(0f)
        val targetX = if (savedSnapLeft) minX else 0f
        val targetY = with(density) { FloatingPreviewPosStore.getOffsetYDp(context).dp.toPx() }
            .coerceIn(0f, maxY)
        offsetXAnim.snapTo(targetX)
        offsetYAnim.snapTo(targetY)
    }

    val originX = if (snapLeft) 0f else 1f

    Box(
        modifier = Modifier
            .matchParentSize()
            .onSizeChanged {
                containerWidthPx = it.width
                containerHeightPx = it.height
            },
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(200)) + scaleIn(
                animationSpec = tween(240, easing = FastOutSlowInEasing),
                initialScale = 0.80f,
                transformOrigin = TransformOrigin(originX, 0f),
            ),
            exit = fadeOut(tween(160)) + scaleOut(
                animationSpec = tween(180, easing = FastOutSlowInEasing),
                targetScale = 0.80f,
                transformOrigin = TransformOrigin(originX, 0f),
            ),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = topPadding + 8.dp, end = 12.dp)
                .offset { IntOffset(offsetXAnim.value.roundToInt(), offsetYAnim.value.roundToInt()) }
                .onSizeChanged {
                    pipWidthPx = it.width
                    pipHeightPx = it.height
                }
                .pointerInput(containerWidthPx, containerHeightPx, pipWidthPx, pipHeightPx) {
                    var dragX = 0f
                    var dragY = 0f
                    fun finishDrag() {
                        val effectivePipW = if (pipWidthPx > 0) pipWidthPx else estimatedPipWidthPx
                        val minX = -(containerWidthPx - effectivePipW - marginPx * 2f).coerceAtLeast(0f)
                        val maxY = (containerHeightPx - topInsetPx - pipHeightPx - bottomMarginPx).coerceAtLeast(0f)
                        val nearestLeft = dragX < (minX * 0.5f)
                        val targetX = if (nearestLeft) minX else 0f
                        val clampedY = dragY.coerceIn(0f, maxY)
                        snapLeft = nearestLeft
                        val savedYDp = with(density) { clampedY.toDp().value }
                        FloatingPreviewPosStore.save(context, nearestLeft, savedYDp)
                        scope.launch {
                            offsetYAnim.snapTo(clampedY)
                            offsetXAnim.animateTo(
                                targetValue = targetX,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                            )
                            isDragging = false
                        }
                    }
                    detectDragGestures(
                        onDragStart = {
                            isDragging = true
                            dragX = offsetXAnim.value
                            dragY = offsetYAnim.value
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val effectivePipW = if (pipWidthPx > 0) pipWidthPx else estimatedPipWidthPx
                            val minX = -(containerWidthPx - effectivePipW - marginPx * 2f).coerceAtLeast(0f)
                            val maxY = (containerHeightPx - topInsetPx - pipHeightPx - bottomMarginPx).coerceAtLeast(0f)
                            dragX = (dragX + dragAmount.x).coerceIn(minX, 0f)
                            dragY = (dragY + dragAmount.y).coerceIn(0f, maxY)
                            val snapX = dragX
                            val snapY = dragY
                            scope.launch {
                                offsetXAnim.snapTo(snapX)
                                offsetYAnim.snapTo(snapY)
                            }
                        },
                        onDragEnd = { finishDrag() },
                        onDragCancel = { finishDrag() },
                    )
                },
        ) {
            val pipBg = if (isDark) Color(0xF01C1D22) else Color(0xF5FFFFFF)
            val pipBorder = if (isDark) Color(0x38FFFFFF) else Color(0x20000000)
            Column(
                modifier = Modifier
                    .width(pipWidth)
                    .shadow(12.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(pipBg)
                    .border(1.dp, pipBorder, RoundedCornerShape(16.dp))
                    .padding(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.clickable { onTapExpand() },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(BiliPink),
                        )
                        Text(
                            text = title,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(BiliPink.copy(alpha = 0.14f))
                            .clickable { onTogglePin() },
                        contentAlignment = Alignment.Center,
                    ) {
                        BiliVectorIcon(
                            glyph = MiniGlyph.PIN_ON,
                            tint = BiliPink,
                            size = 12.dp,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onTapExpand() },
                ) {
                    ScaledPreviewBox(
                        targetWidth = pipWidth - 12.dp,
                        sourceWidth = sourceWidth,
                        content = content,
                    )
                }
            }
        }
    }
}

/**
 * Renders [content] at full [sourceWidth] and scales it crisply down to [targetWidth]
 * while reporting the exact scaled layout bounds (true vector Picture-in-Picture).
 */
@Composable
private fun ScaledPreviewBox(
    targetWidth: Dp,
    sourceWidth: Dp,
    content: @Composable () -> Unit,
) {
    val scale = (targetWidth / sourceWidth).coerceIn(0.25f, 1f)
    val density = LocalDensity.current
    val sourceWidthPx = with(density) { sourceWidth.roundToPx() }
    Layout(
        content = {
            Box(
                modifier = Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                },
            ) {
                content()
            }
        },
    ) { measurables, _ ->
        val childConstraints = Constraints(
            minWidth = sourceWidthPx,
            maxWidth = sourceWidthPx,
            minHeight = 0,
            maxHeight = Constraints.Infinity,
        )
        val placeable = measurables.first().measure(childConstraints)
        val scaledW = (placeable.width * scale).roundToInt().coerceAtLeast(1)
        val scaledH = (placeable.height * scale).roundToInt().coerceAtLeast(1)
        layout(scaledW, scaledH) {
            placeable.placeRelative(0, 0)
        }
    }
}

/**
 * 1:1 faithful mini-Bilibili video detail preview card inside「净化与去广告」.
 */
@Composable
internal fun VideoDetailPurifyPreviewCard(
    state: MiscConfigState,
    previewTab: Int = 0,
    onPreviewTabChange: ((Int) -> Unit)? = null,
    embeddedInPip: Boolean = false,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    var internalTab by rememberSaveable { mutableIntStateOf(previewTab) }
    val activeTab = if (onPreviewTabChange != null) previewTab else internalTab
    val setTab: (Int) -> Unit = { idx ->
        if (onPreviewTabChange != null) onPreviewTabChange(idx) else internalTab = idx
    }

    val mockBg = if (isDark) Color(0xFF18191C) else Color(0xFFFFFFFF)
    val mockDivider = if (isDark) Color(0xFF282A30) else Color(0xFFF1F2F3)
    val mockTitle = if (isDark) Color(0xFFF1F2F5) else Color(0xFF18191C)
    val mockSub = if (isDark) Color(0xFF9499A0) else Color(0xFF757A82)
    val mockActionTint = if (isDark) Color(0xFFAEB3BA) else Color(0xFF61666D)
    val mockChipBg = if (isDark) Color(0xFF25272E) else Color(0xFFF1F2F3)
    val adBoxBg = if (isDark) Color(0xFF331822) else Color(0xFFFFF1F4)
    val upAdBoxBg = if (isDark) Color(0xFF332614) else Color(0xFFFFFBEB)
    val adAccent = if (isDark) Color(0xFFFF85A8) else BiliRose
    val upAccent = if (isDark) Color(0xFFFBBF24) else BiliAmber

    val phoneContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(mockBg)
                .drawBehind {
                    drawRoundRect(
                        color = mockDivider,
                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                        style = Stroke(1.dp.toPx()),
                    )
                },
        ) {
            // 16:9 mini player
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(
                        Brush.linearGradient(listOf(Color(0xFF151C2C), Color(0xFF281D36))),
                    )
                    .drawBehind {
                        if (activeTab != 2 || state.blockVideoDetailAd) {
                            drawProgressBar(0.38f)
                        }
                    },
            ) {
                if (activeTab == 2) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (state.blockVideoDetailAd) 0.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1.48f)
                                .height(if (state.blockVideoDetailAd) 112.dp else 94.dp)
                                .clip(RoundedCornerShape(if (state.blockVideoDetailAd) 0.dp else 8.dp))
                                .background(Color(0xFF212B42)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BiliVectorIcon(MiniGlyph.PLAY, Color.White, size = 14.dp)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (state.blockVideoDetailAd) "暂停无广告" else "画面左缩让位",
                                    fontSize = 10.sp,
                                    color = Color.White.copy(alpha = 0.82f),
                                )
                            }
                        }
                        if (!state.blockVideoDetailAd) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(94.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFFFFF1F5))
                                    .dashedBorder(BiliPink, 8f)
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "广告 ×",
                                    fontSize = 8.5.sp,
                                    color = Color(0xFF757A82),
                                    modifier = Modifier.align(Alignment.End),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(
                                            Brush.linearGradient(listOf(BiliPink, Color(0xFFF97316))),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "暂停海报",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(BiliPink)
                                        .padding(vertical = 2.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(text = "查看详情", fontSize = 8.5.sp, color = Color.White)
                                }
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.42f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            BiliVectorIcon(MiniGlyph.PLAY, Color.White, size = 14.dp)
                        }
                        Text(
                            text = "01:42 / 06:15",
                            fontSize = 9.sp,
                            color = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 8.dp, bottom = 6.dp),
                        )
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !state.removeVideoOverlay,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 8.dp, bottom = 8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xD8FB7299))
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = "投票 / 关联浮窗",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            // PauseBar right under player
            AnimatedVisibility(
                visible = activeTab == 2 && !state.blockVideoDetailAd,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF20232C))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "广告 5s · PauseBar 倒计时横条",
                        fontSize = 9.5.sp,
                        color = Color(0xFFFF9AB8),
                    )
                    Text(
                        text = "去看看",
                        fontSize = 9.sp,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(BiliPink)
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                    )
                }
            }

            // Authentic Bilibili Tab Bar: 简介 (pink underline) | 评论 1642 | 点我发弹幕 + [弹]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "简介",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (activeTab != 1) BiliPink else mockSub,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (activeTab != 1) BiliPink else Color.Transparent),
                    )
                }
                Spacer(modifier = Modifier.width(18.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "评论",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (activeTab == 1) BiliPink else mockSub,
                        )
                        Text(
                            text = " 1642",
                            fontSize = 9.sp,
                            color = if (activeTab == 1) BiliPink else mockSub,
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (activeTab == 1) BiliPink else Color.Transparent),
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(mockChipBg)
                        .padding(start = 9.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
                ) {
                    Text(text = "点我发弹幕", fontSize = 9.5.sp, color = mockSub)
                    Spacer(modifier = Modifier.width(5.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(BiliPink.copy(alpha = 0.16f))
                            .padding(horizontal = 3.dp, vertical = 0.5.dp),
                    ) {
                        Text(text = "弹", fontSize = 8.5.sp, color = BiliPink, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(mockDivider),
            )

            if (activeTab == 1) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    AnimatedVisibility(
                        visible = !state.blockVideoDetailAd && !state.filterComment,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        PreviewAdSlotRow(
                            badge = "广告",
                            title = "评论区顶部商业横幅 / 运营卡片",
                            subtitle = "屏蔽视频详情页广告 或 过滤评论 可隐藏",
                            actionText = "详情",
                            bgColor = adBoxBg,
                            accentColor = adAccent,
                            titleColor = mockTitle,
                            subColor = mockSub,
                        )
                    }
                    AnimatedVisibility(
                        visible = !state.blockUpAd && !(state.filterComment && state.filterCommentBlockGoods),
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        PreviewAdSlotRow(
                            badge = "置顶带货",
                            title = "UP主置顶蓝链商品评论",
                            subtitle = "屏蔽 UP 主推荐广告 可隐藏",
                            actionText = "领券",
                            bgColor = upAdBoxBg,
                            accentColor = upAccent,
                            titleColor = mockTitle,
                            subColor = mockSub,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 2.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF60A5FA)),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(text = "普通观众 · LV6", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = mockSub)
                            Text(text = "正常评论内容完整保留", fontSize = 11.sp, color = mockTitle)
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(Color(0xFF93C5FD), Color(0xFFC084FC)))),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "UP主昵称", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = BiliPink)
                            Text(text = "12.3万粉丝   48视频", fontSize = 9.5.sp, color = mockSub)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(BiliPink)
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(text = "+ 关注", fontSize = 9.5.sp, color = Color.White, fontWeight = FontWeight.Medium)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "【演示】正常保留的视频标题内容",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = mockTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(text = "⌄", fontSize = 12.sp, color = mockSub)
                        }
                        Text(
                            text = "55.8万播放  ·  1471弹幕  ·  2026年12月06日  ·  79人正在看",
                            fontSize = 9.5.sp,
                            color = mockSub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                    ) {
                        listOf(
                            MiniGlyph.THUMB_UP to "4.4万",
                            MiniGlyph.THUMB_DOWN to "不喜欢",
                            MiniGlyph.COIN to "8718",
                            MiniGlyph.STAR to "8387",
                            MiniGlyph.SHARE to "7919",
                        ).forEach { (glyph, label) ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                BiliVectorIcon(
                                    glyph = glyph,
                                    tint = mockActionTint,
                                    size = 16.dp,
                                    filled = true,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(text = label, fontSize = 9.sp, color = mockSub)
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = !state.blockVideoDetailAd,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        PreviewAdSlotRow(
                            badge = "详情广告",
                            title = "播放器下方商业推广 / 广告横幅",
                            subtitle = "屏蔽视频详情页广告 可隐藏",
                            actionText = "了解",
                            bgColor = adBoxBg,
                            accentColor = adAccent,
                            titleColor = mockTitle,
                            subColor = mockSub,
                        )
                    }

                    AnimatedVisibility(
                        visible = !state.blockVideoMentions,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        PreviewAdSlotRow(
                            badge = "视频提及",
                            title = "视频中提及的游戏 / 商品推广条",
                            subtitle = "屏蔽视频中提及 可隐藏",
                            actionText = "预约",
                            bgColor = adBoxBg,
                            accentColor = adAccent,
                            titleColor = mockTitle,
                            subColor = mockSub,
                        )
                    }

                    AnimatedVisibility(
                        visible = !state.blockUpAd,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        PreviewAdSlotRow(
                            badge = "UP推荐",
                            title = "UP主商品橱窗 / 充电 / 活动预约",
                            subtitle = "屏蔽 UP 主推荐广告 可隐藏",
                            actionText = "购买",
                            bgColor = upAdBoxBg,
                            accentColor = upAccent,
                            titleColor = mockTitle,
                            subColor = mockSub,
                        )
                    }

                    AnimatedVisibility(
                        visible = !state.blockVideoRelated,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(0.8.dp)
                                    .background(mockDivider),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 74.dp, height = 46.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            Brush.linearGradient(listOf(Color(0xFF334155), Color(0xFF475569))),
                                        ),
                                ) {
                                    Text(
                                        text = "04:28",
                                        fontSize = 8.sp,
                                        color = Color.White,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(3.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Color.Black.copy(alpha = 0.55f))
                                            .padding(horizontal = 3.dp, vertical = 0.5.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = "正常下方相关推荐视频标题",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = mockTitle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(text = "UP主 · 23.4万播放 · 512弹幕", fontSize = 9.sp, color = mockSub)
                                }
                            }

                            AnimatedVisibility(
                                visible = !state.blockVideoDetailAd && !state.blockUpAd,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                PreviewAdSlotRow(
                                    badge = "推广",
                                    title = "混在推荐流里的广告 / 游戏卡片",
                                    subtitle = "保留正常推荐，仅过滤商业推广卡",
                                    actionText = "推广",
                                    bgColor = adBoxBg,
                                    accentColor = adAccent,
                                    titleColor = mockTitle,
                                    subColor = mockSub,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (embeddedInPip) {
        phoneContent()
        return
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .padding(3.dp),
                ) {
                    listOf("简介", "评论", "暂停").forEachIndexed { idx, label ->
                        val selected = activeTab == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (selected) MiuixTheme.colorScheme.surface else Color.Transparent,
                                )
                                .clickable { setTab(idx) }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                        }
                    }
                }

                PreviewCardPinButton()
            }

            Spacer(modifier = Modifier.height(10.dp))
            phoneContent()
        }
    }
}

@Composable
private fun PreviewAdSlotRow(
    badge: String,
    title: String,
    subtitle: String,
    actionText: String,
    bgColor: Color,
    accentColor: Color,
    titleColor: Color,
    subColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(bgColor)
            .dashedBorder(accentColor, 9f)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(accentColor.copy(alpha = 0.16f))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        ) {
            Text(
                text = badge,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = 9.5.sp,
                color = subColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(accentColor.copy(alpha = 0.14f))
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Text(text = actionText, fontSize = 9.sp, fontWeight = FontWeight.Medium, color = accentColor)
        }
    }
}

private fun glyphForMineItem(name: String): MiniGlyph = when {
    "缓存" in name || "稿件" in name -> MiniGlyph.DOWNLOAD
    "历史" in name || "数据" in name -> MiniGlyph.HISTORY
    "收藏" in name || "活动" in name || "公益" in name || "能量" in name -> MiniGlyph.STAR
    "稍后" in name || "课程" in name || "游戏" in name -> MiniGlyph.WATCH_LATER
    "装扮" in name || "漫画" in name -> MiniGlyph.SHIRT
    "钱包" in name || "免流" in name -> MiniGlyph.WALLET
    "会员购" in name || "工房" in name || "商城" in name -> MiniGlyph.MALL
    "直播" in name || "小程序" in name -> MiniGlyph.LIVE_TV
    "客服" in name -> MiniGlyph.HEADSET
    "听视频" in name -> MiniGlyph.AUDIO
    "设置" in name || "守护" in name || "未成年" in name || "青少年" in name -> MiniGlyph.GEAR
    "推广" in name || "必火" in name || "社区" in name -> MiniGlyph.DYNAMIC
    else -> MiniGlyph.BULB
}

/**
 * 1:1 faithful mini-Bilibili Mine page preview inside「自定义我的页面」.
 */
@Composable
internal fun MinePagePreviewCard(
    state: MiscConfigState,
    quickItems: List<String> = MiscPrefs.MINE_QUICK_OPTIONS,
    creatorItems: List<String> = MiscPrefs.MINE_CREATOR_OPTIONS,
    serviceItems: List<String> = MiscPrefs.MINE_SERVICE_OPTIONS,
    moreItems: List<String> = MiscPrefs.MINE_MORE_OPTIONS,
    embeddedInPip: Boolean = false,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val mockBg = if (isDark) Color(0xFF18191C) else Color(0xFFFFFFFF)
    val mockDivider = if (isDark) Color(0xFF282A30) else Color(0xFFF1F2F3)
    val mockTitle = if (isDark) Color(0xFFF1F2F5) else Color(0xFF18191C)
    val mockSub = if (isDark) Color(0xFF9499A0) else Color(0xFF757A82)
    val vipBg = if (isDark) Color(0xFF331C26) else Color(0xFFFFF0F5)
    val activityBg = if (isDark) Color(0xFF1E2636) else Color(0xFFF0F7FF)

    val hidden = if (state.customizeMine) state.hiddenMineSectionSet else emptySet()
    val showVip = "会员横幅" !in hidden
    val showPromo = "创作发布横幅" !in hidden
    val showActivity = "活动与答题横幅" !in hidden && "活动横幅" !in hidden

    val visibleQuick = quickItems
        .filter { it !in hidden }
        .map { it to glyphForMineItem(it) }

    val hideCreator = "创作中心" in hidden
    val visibleCreator = buildList {
        if ("创作首页" !in hidden) add("创作首页" to MiniGlyph.BULB)
        creatorItems
            .filter { it != "创作中心" && it != "创作首页" && it !in hidden }
            .forEach { add(it to glyphForMineItem(it)) }
    }
    val showGameCenter = !state.purifyGameCenter && "游戏中心" !in hidden

    val hideServices = "我的服务" in hidden || "推荐服务" in hidden
    val visibleServices = serviceItems
        .filter { it !in hidden }
        .map { it to glyphForMineItem(it) }

    val visibleMore = buildList {
        moreItems
            .filter { it !in hidden }
            .forEach { add(it to glyphForMineItem(it)) }
        if ("哔哩工坊" !in hidden) add("哔哩工坊" to MiniGlyph.BULB)
        if ("设置" !in hidden) add("设置" to MiniGlyph.GEAR)
    }

    val servicesAsList = state.mineMenuStyle == 2 || state.mineMenuStyle == 4
    val moreAsGrid = state.mineMenuStyle == 1 || state.mineMenuStyle == 3

    val mockupContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(mockBg)
                .drawBehind {
                    drawRoundRect(
                        color = mockDivider,
                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                        style = Stroke(1.dp.toPx()),
                    )
                }
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
                // Top right tool icons (scan / theme / night)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BiliVectorIcon(MiniGlyph.SCAN, mockSub, size = 13.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    BiliVectorIcon(MiniGlyph.SHIRT, mockSub, size = 13.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    BiliVectorIcon(MiniGlyph.MOON, mockSub, size = 13.dp)
                }

                // Authentic User Profile Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color(0xFF2D313B) else Color(0xFF6B7280)),
                        contentAlignment = Alignment.Center,
                    ) {
                        BiliVectorIcon(MiniGlyph.MINE_TV, Color.White, size = 18.dp)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(text = "哔哩用户", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = mockTitle)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(BiliPink.copy(alpha = 0.16f))
                                    .padding(horizontal = 4.dp, vertical = 0.5.dp),
                            ) {
                                Text(text = "LV6", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = BiliPink)
                            }
                        }
                        Text(text = "B币: 0.0   硬币: 128", fontSize = 9.sp, color = mockSub)
                    }
                    Text(text = "空间 >", fontSize = 9.5.sp, color = mockSub)
                }

                // 3-column Stats Row (动态 / 关注 / 粉丝)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("12" to "动态", "56" to "关注", "328" to "粉丝").forEachIndexed { idx, (num, label) ->
                        if (idx > 0) {
                            Box(
                                modifier = Modifier
                                    .width(0.8.dp)
                                    .height(14.dp)
                                    .background(mockDivider),
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = num, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = mockTitle)
                            Text(text = label, fontSize = 9.sp, color = mockSub)
                        }
                    }
                }

                // VIP banner
                AnimatedVisibility(
                    visible = showVip,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(vipBg)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(text = "开通大会员", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = BiliPink)
                            Text(text = "了解更多权益 >", fontSize = 8.5.sp, color = mockSub)
                        }
                        Text(
                            text = "立即开通",
                            fontSize = 9.sp,
                            color = Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(BiliPink)
                                .padding(horizontal = 8.dp, vertical = 2.5.dp),
                        )
                    }
                }

                // Quick 4 icons (sky-blue outline icons like real Bilibili!)
                AnimatedVisibility(
                    visible = visibleQuick.isNotEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        visibleQuick.forEach { (label, glyph) ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f),
                            ) {
                                BiliVectorIcon(glyph = glyph, tint = BiliSky, size = 18.dp)
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(text = label, fontSize = 9.5.sp, color = mockTitle, maxLines = 1)
                            }
                        }
                    }
                }

                // Creator promo banner
                AnimatedVisibility(
                    visible = showPromo,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(vipBg.copy(alpha = 0.72f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(text = "发布你的第一个视频", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = mockTitle)
                            Text(text = "领限定头像挂件，赢活动奖金", fontSize = 8.5.sp, color = mockSub)
                        }
                        Text(
                            text = "有奖发布",
                            fontSize = 9.sp,
                            color = Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(BiliPink)
                                .padding(horizontal = 8.dp, vertical = 2.5.dp),
                        )
                    }
                }

                // 创作中心 (standalone UP section in Bilibili 9.x!)
                AnimatedVisibility(
                    visible = !hideCreator && visibleCreator.isNotEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text = "创作中心", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = mockTitle)
                            Text(
                                text = "发布",
                                fontSize = 8.5.sp,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(BiliPink)
                                    .padding(horizontal = 8.dp, vertical = 1.5.dp),
                            )
                        }
                        MinePreviewSection(
                            title = "",
                            items = visibleCreator,
                            asList = state.mineMenuStyle == 2,
                            titleColor = mockTitle,
                            subColor = mockSub,
                            dividerColor = mockDivider,
                            iconTint = Color(0xFFF59E0B),
                        )
                    }
                }

                // 游戏中心 (standalone section if enabled)
                AnimatedVisibility(
                    visible = showGameCenter,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    MinePreviewSection(
                        title = "游戏中心",
                        items = listOf(
                            "我的游戏" to MiniGlyph.PLAY,
                            "游戏礼包" to MiniGlyph.STAR,
                            "找游戏" to MiniGlyph.SCAN,
                            "小游戏" to MiniGlyph.LIVE_TV,
                        ),
                        asList = state.mineMenuStyle == 2,
                        titleColor = mockTitle,
                        subColor = mockSub,
                        dividerColor = mockDivider,
                        iconTint = BiliSky,
                    )
                }

                // Activity & Quiz banner (right above "我的服务")
                AnimatedVisibility(
                    visible = showActivity,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(activityBg)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(text = "活动与答题横幅", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = mockTitle)
                            Text(text = "完成答题转正 / 参与站内限时活动", fontSize = 8.sp, color = mockSub)
                        }
                        Text(
                            text = "去看看",
                            fontSize = 8.5.sp,
                            color = Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(BiliSky)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }

                // 我的服务
                AnimatedVisibility(
                    visible = !hideServices && visibleServices.isNotEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    MinePreviewSection(
                        title = "我的服务",
                        items = visibleServices,
                        asList = servicesAsList,
                        titleColor = mockTitle,
                        subColor = mockSub,
                        dividerColor = mockDivider,
                    )
                }

            // 更多服务
            MinePreviewSection(
                title = "更多服务",
                items = visibleMore.ifEmpty { listOf("哔哩工坊" to MiniGlyph.BULB, "设置" to MiniGlyph.GEAR) },
                asList = !moreAsGrid,
                titleColor = mockTitle,
                subColor = mockSub,
                dividerColor = mockDivider,
            )
        }
    }

    if (embeddedInPip) {
        mockupContent()
        return
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "我的页面实时预览",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                PreviewCardPinButton()
            }
            Spacer(modifier = Modifier.height(8.dp))
            mockupContent()
        }
    }
}

@Composable
private fun MinePreviewSection(
    title: String,
    items: List<Pair<String, MiniGlyph>>,
    asList: Boolean,
    titleColor: Color,
    subColor: Color,
    dividerColor: Color,
    iconTint: Color = BiliPink,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (title.isNotEmpty()) {
            Text(text = title, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = titleColor)
        }
        if (asList) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items.forEach { (name, glyph) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BiliVectorIcon(
                            glyph = glyph,
                            tint = if (name == "哔哩工坊") Color(0xFFF59E0B) else iconTint,
                            size = 14.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = name, fontSize = 9.5.sp, color = titleColor, modifier = Modifier.weight(1f))
                        Text(text = ">", fontSize = 9.5.sp, color = subColor)
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(dividerColor))
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items.chunked(4).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        rowItems.forEach { (name, glyph) ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f),
                            ) {
                                BiliVectorIcon(
                                    glyph = glyph,
                                    tint = if (name == "哔哩工坊") Color(0xFFF59E0B) else iconTint,
                                    size = 16.dp,
                                )
                                Spacer(modifier = Modifier.height(2.5.dp))
                                Text(
                                    text = name,
                                    fontSize = 9.sp,
                                    color = titleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(4 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * 1:1 faithful mini-Bilibili Home top bar + tab strip preview inside「净化首页标签」.
 */
@Composable
internal fun HomeTabPreviewCard(
    state: MiscConfigState,
    embeddedInPip: Boolean = false,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val mockBg = if (isDark) Color(0xFF18191C) else Color(0xFFFFFFFF)
    val mockDivider = if (isDark) Color(0xFF282A30) else Color(0xFFF1F2F3)
    val mockTitle = if (isDark) Color(0xFFF1F2F5) else Color(0xFF18191C)
    val mockSub = if (isDark) Color(0xFF9499A0) else Color(0xFF757A82)
    val searchBg = if (isDark) Color(0xFF25272E) else Color(0xFFF1F2F3)
    val hidden = if (state.purifyHomeTab) state.hiddenHomeTabSet else emptySet()

    val visibleTabs = buildList {
        if ("直播" !in hidden) add("直播")
        add("推荐")
        if ("热门" !in hidden) add("热门")
        if ("追番" !in hidden && "动画" !in hidden) add("动画")
        if ("影视" !in hidden) add("影视")
        if ("新征程" !in hidden) add("新征程")
        if ("活动" !in hidden) add("活动")
    }
    val showGame = !state.purifyGameCenter && "游戏中心" !in hidden
    val showOffline = "离线缓存" !in hidden
    val showMsg = "消息" !in hidden

    val mockupContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(mockBg)
                .drawBehind {
                    drawRoundRect(
                        color = mockDivider,
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                        style = Stroke(1.dp.toPx()),
                    )
                }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
                // Top search + right icons row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color(0xFF2D313B) else Color(0xFFD1D5DB)),
                        contentAlignment = Alignment.Center,
                    ) {
                        BiliVectorIcon(MiniGlyph.MINE_TV, Color.White, size = 12.dp)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(24.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(searchBg)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = if (state.purifySearch) "搜索" else "大家都在搜...",
                            fontSize = 9.5.sp,
                            color = mockSub,
                        )
                    }
                    if (showGame) BiliVectorIcon(MiniGlyph.PLAY, mockSub, size = 14.dp)
                    if (showOffline) BiliVectorIcon(MiniGlyph.DOWNLOAD, mockSub, size = 14.dp)
                    if (showMsg) BiliVectorIcon(MiniGlyph.HEADSET, mockSub, size = 14.dp)
                }

                // Tabs strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    visibleTabs.forEach { tab ->
                        val active = tab == "推荐"
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = tab,
                                fontSize = if (active) 11.5.sp else 10.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) BiliPink else mockTitle,
                                maxLines = 1,
                                softWrap = false,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .height(2.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(if (active) BiliPink else Color.Transparent),
                            )
                        }
                    }
                }
        }
    }

    if (embeddedInPip) {
        mockupContent()
        return
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "首页顶栏实时预览",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                PreviewCardPinButton()
            }
            Spacer(modifier = Modifier.height(8.dp))
            mockupContent()
        }
    }
}

/**
 * 1:1 faithful mini-Bilibili bottom navigation bar preview inside「自定义底栏」.
 */
@Composable
internal fun BottomBarPreviewCard(
    state: MiscConfigState,
    embeddedInPip: Boolean = false,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val mockBg = if (isDark) Color(0xFF18191C) else Color(0xFFFFFFFF)
    val mockDivider = if (isDark) Color(0xFF282A30) else Color(0xFFF1F2F3)
    val mockSub = if (isDark) Color(0xFF9499A0) else Color(0xFF757A82)
    val hidden = if (state.customizeBottomBar) state.hiddenBottomTabSet else emptySet()

    val tabs = buildList {
        add("首页" to MiniGlyph.HOME)
        if ("动态" !in hidden) add("关注" to MiniGlyph.DYNAMIC)
        if ("发布" !in hidden) add("+" to MiniGlyph.PLAY)
        if ("会员购" !in hidden) add("会员购" to MiniGlyph.MALL)
        add("我的" to MiniGlyph.MINE_TV)
    }

    val mockupContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(mockBg)
                .drawBehind {
                    drawRoundRect(
                        color = mockDivider,
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                        style = Stroke(1.dp.toPx()),
                    )
                }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { idx, (tab, glyph) ->
                if (tab == "+") {
                    Box(
                        modifier = Modifier
                            .size(width = 30.dp, height = 22.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(BiliPink),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "+", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                } else {
                    val active = idx == 0
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        BiliVectorIcon(
                            glyph = glyph,
                            tint = if (active) BiliPink else mockSub,
                            size = 17.dp,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab,
                            fontSize = 9.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) BiliPink else mockSub,
                        )
                    }
                }
            }
        }
    }

    if (embeddedInPip) {
        mockupContent()
        return
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "底栏实时预览（${tabs.size} 项）",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                PreviewCardPinButton()
            }
            Spacer(modifier = Modifier.height(8.dp))
            mockupContent()
        }
    }
}

/**
 * 1:1 faithful mini-Bilibili User Space preview inside「净化用户空间」.
 */
@Composable
internal fun SpacePreviewCard(
    state: MiscConfigState,
    spaceItems: List<String> = MiscPrefs.SPACE_TAB_OPTIONS,
    embeddedInPip: Boolean = false,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val mockBg = if (isDark) Color(0xFF18191C) else Color(0xFFFFFFFF)
    val mockDivider = if (isDark) Color(0xFF282A30) else Color(0xFFF1F2F3)
    val mockTitle = if (isDark) Color(0xFFF1F2F5) else Color(0xFF18191C)
    val mockSub = if (isDark) Color(0xFF9499A0) else Color(0xFF757A82)
    val mockChipBg = if (isDark) Color(0xFF25272E) else Color(0xFFF1F2F3)
    val adBoxBg = if (isDark) Color(0xFF331822) else Color(0xFFFFF1F4)
    val adAccent = if (isDark) Color(0xFFFF85A8) else BiliRose

    val hidden = if (state.purifySpace) state.hiddenSpaceTabSet else emptySet()
    val showChargeBtn = "充电" !in hidden
    val visibleTabs = buildList {
        add("主页")
        add("动态")
        add("投稿")
        spaceItems.filter { it !in hidden }.forEach { add(it) }
    }

    val mockupContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(mockBg)
                .drawBehind {
                    drawRoundRect(
                        color = mockDivider,
                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                        style = Stroke(1.dp.toPx()),
                    )
                },
        ) {
            // Space top cover banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .background(
                        Brush.linearGradient(listOf(Color(0xFF2D3561), Color(0xFF6B3E6E), BiliPink.copy(alpha = 0.72f))),
                    ),
            )

            // Profile header row
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0xFF60A5FA), Color(0xFFC084FC)))),
                        contentAlignment = Alignment.Center,
                    ) {
                        BiliVectorIcon(MiniGlyph.MINE_TV, Color.White, size = 18.dp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(text = "UP主空间", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = mockTitle)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(BiliPink.copy(alpha = 0.16f))
                                    .padding(horizontal = 4.dp, vertical = 0.5.dp),
                            ) {
                                Text(text = "LV6", fontSize = 7.5.sp, fontWeight = FontWeight.Bold, color = BiliPink)
                            }
                        }
                        Text(text = "12.3万粉丝 · 56关注 · 98.4万获赞", fontSize = 8.5.sp, color = mockSub)
                    }
                    if (showChargeBtn) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .border(1.dp, BiliPink, RoundedCornerShape(99.dp))
                                .padding(horizontal = 7.dp, vertical = 2.5.dp),
                        ) {
                            Text(text = "充电", fontSize = 8.5.sp, fontWeight = FontWeight.Medium, color = BiliPink)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(BiliPink)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text(text = "+ 关注", fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }

                // Multi-row Space tab strip so every single toggleable tab is visible live
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    visibleTabs.chunked(6).forEachIndexed { rowIdx, rowTabs ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            rowTabs.forEachIndexed { colIdx, tab ->
                                val active = rowIdx == 0 && colIdx == 0
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = tab,
                                        fontSize = if (active) 10.5.sp else 9.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        color = if (active) BiliPink else mockTitle,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(14.dp)
                                            .height(2.dp)
                                            .clip(RoundedCornerShape(1.dp))
                                            .background(if (active) BiliPink else Color.Transparent),
                                    )
                                }
                            }
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth().height(0.8.dp).background(mockDivider))

                // Commercial promo card (removed when purifySpace is enabled)
                AnimatedVisibility(
                    visible = !state.purifySpace,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    PreviewAdSlotRow(
                        badge = "空间推广",
                        title = "UP 主空间商业广告 / 推广横幅",
                        subtitle = "开启「启用净化用户空间」后自动移除",
                        actionText = "去看看",
                        bgColor = adBoxBg,
                        accentColor = adAccent,
                        titleColor = mockTitle,
                        subColor = mockSub,
                    )
                }

                // Normal space video cards preview (16:10 Bilibili cover ratio)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        Triple("【置顶】正常保留的空间置顶投稿演示", "12.4万 · 昨天", "06:15"),
                        Triple("最近更新的普通视频稿件预览卡片", "4.8万 · 3天前", "11:28"),
                    ).forEachIndexed { idx, (title, meta, duration) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(mockChipBg),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 10f)
                                    .background(
                                        if (idx == 0) {
                                            Brush.linearGradient(listOf(Color(0xFF28344B), Color(0xFF475569)))
                                        } else {
                                            Brush.linearGradient(listOf(Color(0xFF332949), Color(0xFF56426B)))
                                        },
                                    ),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.36f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BiliVectorIcon(MiniGlyph.PLAY, Color.White, size = 10.dp)
                                }
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                                            ),
                                        )
                                        .padding(horizontal = 5.dp, vertical = 3.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (idx == 0) "▶ 12.4万" else "▶ 4.8万",
                                        fontSize = 7.5.sp,
                                        color = Color.White.copy(alpha = 0.92f),
                                    )
                                    Text(
                                        text = duration,
                                        fontSize = 7.5.sp,
                                        color = Color.White.copy(alpha = 0.92f),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = title,
                                    fontSize = 9.sp,
                                    lineHeight = 12.5.sp,
                                    color = mockTitle,
                                    minLines = 2,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = meta,
                                    fontSize = 8.sp,
                                    color = mockSub,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (embeddedInPip) {
        mockupContent()
        return
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "用户空间实时预览",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                PreviewCardPinButton()
            }
            Spacer(modifier = Modifier.height(8.dp))
            mockupContent()
        }
    }
}
