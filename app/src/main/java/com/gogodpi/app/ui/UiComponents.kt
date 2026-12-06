package com.gogodpi.app.ui

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
//  Adaptive Form-Factor Detection (Phone / Tablet / Android TV)
// ─────────────────────────────────────────────────────────────────────────────

val LocalUiForeground = compositionLocalOf { true }

/**
 * Evictable cache for the procedural Aurora background bitmaps so onTrimMemory(TRIM_MEMORY_UI_HIDDEN)
 * can drop off-screen bitmap memory when the user leaves GoGoDPI and regenerate lazily on return.
 */
object UiBitmapCache {
    @Volatile
    private var staticAurora: ImageBitmap? = null

    @Volatile
    private var heroMask: ImageBitmap? = null

    fun getStaticAurora(): ImageBitmap {
        staticAurora?.let { return it }
        return synchronized(this) {
            staticAurora ?: buildStaticAuroraBitmap().also { staticAurora = it }
        }
    }

    fun getHeroAuroraMask(): ImageBitmap {
        heroMask?.let { return it }
        return synchronized(this) {
            heroMask ?: buildHeroAuroraMaskBitmap().also { heroMask = it }
        }
    }

    fun clear() {
        synchronized(this) {
            staticAurora = null
            heroMask = null
        }
    }
}

enum class AppFormFactor {
    PHONE,
    TABLET,
    TV
}

data class AppLayoutProfile(
    val formFactor: AppFormFactor,
    val isTv: Boolean,
    val isWide: Boolean,
    val screenWidthDp: Int,
    val screenHeightDp: Int
) {
    val isExpanded: Boolean get() = isWide
    val gridColumns: Int get() = if (isWide) 2 else 1
    val modalFractionWidth: Float get() = when (formFactor) {
        AppFormFactor.PHONE -> 0.92f
        AppFormFactor.TABLET -> 0.70f
        AppFormFactor.TV -> 0.56f
    }
    val modalMaxHeightFraction: Float get() = if (screenHeightDp < 620) 0.90f else 0.84f
}

@Composable
fun rememberAppLayoutProfile(): AppLayoutProfile {
    val config = LocalConfiguration.current
    val context = LocalContext.current
    val isTv = remember(config, context) {
        val uiModeMgr = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val modeTv = uiModeMgr?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val cfgTv = (config.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
        modeTv || cfgTv
    }
    val w = config.screenWidthDp
    val h = config.screenHeightDp
    val formFactor = when {
        isTv || w >= 840 -> AppFormFactor.TV
        w >= 600 -> AppFormFactor.TABLET
        else -> AppFormFactor.PHONE
    }
    val isWide = formFactor != AppFormFactor.PHONE || w > h + 80
    return remember(formFactor, isTv, isWide, w, h) {
        AppLayoutProfile(
            formFactor = formFactor,
            isTv = isTv,
            isWide = isWide,
            screenWidthDp = w,
            screenHeightDp = h
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Deep Obsidian + Ambient Glow Design Tokens
// ─────────────────────────────────────────────────────────────────────────────

object Glass {
    val Bg = Color(0xFF070B12)
    val Surface = Color(0xFF0E1523)
    val SurfaceElevated = Color(0xFF141E30)
    val SurfaceRecessed = Color(0xFF090E17)

    val Label = Color(0xFFF8FAFC)
    val Secondary = Color(0xFF94A3B8)
    val Tertiary = Color(0xFF64748B)
    val Separator = Color(0x1AFFFFFF)

    val Green = Color(0xFF34D399)
    val Blue = Color(0xFF3B82F6)
    val Cyan = Color(0xFF38BDF8)
    val Teal = Color(0xFF2DD4BF)
    val Indigo = Color(0xFF6366F1)
    val Purple = Color(0xFFA855F7)
    val Orange = Color(0xFFFBBF24)
    val Red = Color(0xFFF43F5E)
    val Yellow = Color(0xFFFACC15)
    val Telegram = Color(0xFF2AABEE)

    val DialogFill = Color(0xF50A101C)

    val CardShape = RoundedCornerShape(24.dp)
    val RowShape = RoundedCornerShape(18.dp)
    val DialogShape = RoundedCornerShape(26.dp)

    val CompactTextStyle = TextStyle(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both
        )
    )

    fun stateColor(isRunning: Boolean, isConnecting: Boolean, isTelegramOnly: Boolean = false): Color = when {
        isConnecting -> Orange
        isRunning && isTelegramOnly -> Telegram
        isRunning -> Green
        else -> Indigo
    }
}

@Composable
fun GoGoGlassTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Glass.Green,
        onPrimary = Glass.Bg,
        secondary = Glass.Cyan,
        tertiary = Glass.Indigo,
        background = Glass.Bg,
        surface = Glass.Surface,
        surfaceVariant = Glass.SurfaceElevated,
        onBackground = Glass.Label,
        onSurface = Glass.Label,
        onSurfaceVariant = Glass.Secondary,
        outline = Glass.Separator,
        error = Glass.Red
    )
    val base = Typography()
    val typography = base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp)
    )
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}

// ─────────────────────────────────────────────────────────────────────────────
//  Deep Obsidian Surface Modifiers (High Contrast, Zero GPU Overdraw Bloat)
// ─────────────────────────────────────────────────────────────────────────────

fun Modifier.liquidGlass(
    shape: Shape,
    tint: Color = Color.Unspecified,
    intensity: Float = 1f,
    borderWidth: Dp = 1.dp
): Modifier = this
    .clip(shape)
    .drawWithCache {
        val baseSurface = Glass.Surface.copy(alpha = (0.82f * intensity).coerceIn(0.68f, 0.96f))
        val topSheen = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.055f * intensity),
            0.35f to Color.White.copy(alpha = 0.015f * intensity),
            1f to Color.Transparent
        )
        val borderBrush = Brush.linearGradient(
            0f to Color.White.copy(alpha = (0.16f * intensity).coerceAtMost(0.28f)),
            0.5f to Color.White.copy(alpha = (0.08f * intensity).coerceAtMost(0.14f)),
            1f to Color.White.copy(alpha = (0.05f * intensity).coerceAtMost(0.10f))
        )
        val outline = shape.createOutline(size, layoutDirection, this)
        val borderStroke = Stroke(width = borderWidth.toPx())
        val hasTint = tint.isSpecified && tint != Color.Transparent
        onDrawBehind {
            drawRect(baseSurface)
            drawRect(topSheen)
            if (hasTint) drawRect(tint)
            drawOutline(outline = outline, brush = borderBrush, style = borderStroke)
        }
    }

private val isEmulatorRuntime: Boolean by lazy {
    Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
        Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
        Build.FINGERPRINT.startsWith("generic") ||
        Build.MODEL.contains("Emulator", ignoreCase = true)
}

// ─────────────────────────────────────────────────────────────────────────────
//  Touch + Android TV D-Pad Interactive Primitives
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = Glass.CardShape,
    tint: Color = Color.Unspecified,
    focusColor: Color = Color.White,
    intensity: Float = 1f,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    if (onClick == null) {
        Column(
            modifier = modifier
                .liquidGlass(shape, tint = tint, intensity = intensity)
                .padding(contentPadding),
            content = content
        )
        return
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.965f
            isFocused -> 1.022f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "glassScale"
    )
    val focusAlpha by animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        animationSpec = tween(110),
        label = "glassFocus"
    )

    Column(
        modifier = modifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .liquidGlass(shape, tint = tint, intensity = intensity)
            .drawBehind {
                if (isPressed) {
                    drawRect(Color.White.copy(alpha = 0.14f))
                } else if (focusAlpha > 0.01f) {
                    drawRect(Color.White.copy(alpha = 0.075f * focusAlpha))
                    if (focusColor != Color.White) {
                        drawRect(focusColor.copy(alpha = 0.10f * focusAlpha))
                    }
                }
            }
            .border(2.4.dp, focusColor.copy(alpha = focusAlpha), shape)
            .padding(contentPadding),
        content = content
    )
}

enum class GlassButtonStyle { Prominent, Plain }

@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = Glass.Blue,
    style: GlassButtonStyle = GlassButtonStyle.Prominent,
    enabled: Boolean = true,
    height: Dp = 46.dp
) {
    val isLightProminent = style == GlassButtonStyle.Prominent &&
        (accent == Color.White || accent == Glass.Label || accent == Glass.Green || accent == Glass.Cyan || accent == Glass.Yellow)
    val contentColor = when {
        !enabled -> Glass.Tertiary
        isLightProminent -> Glass.Bg
        style == GlassButtonStyle.Prominent -> Color.White
        else -> if (accent == Glass.Secondary || accent == Glass.Tertiary) Glass.Label else accent
    }
    val fillTint = when {
        !enabled -> Color.Transparent
        style == GlassButtonStyle.Prominent -> accent.copy(alpha = 0.94f)
        else -> accent.copy(alpha = 0.14f)
    }
    GlassCard(
        modifier = modifier.heightIn(min = height),
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        tint = fillTint,
        focusColor = Color.White,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = (height - 18.dp).coerceAtLeast(20.dp)),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = Glass.CompactTextStyle
            )
        }
    }
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Glass.Label,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    content: (@Composable () -> Unit)? = null
) {
    GlassCard(
        modifier = modifier.size(size),
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        focusColor = Glass.Cyan,
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (content != null) {
                content()
            } else {
                Icon(
                    icon,
                    contentDescription = contentDescription,
                    tint = if (enabled) tint else Glass.Tertiary,
                    modifier = Modifier.size(size * 0.48f)
                )
            }
        }
    }
}

@Composable
fun GlassChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
    horizontalPadding: Dp? = null,
    fontSize: TextUnit = 13.sp
) {
    val bg by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.04f),
        animationSpec = tween(200),
        label = "chipBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) Color(0xFF0A0E17) else Glass.Label,
        animationSpec = tween(200),
        label = "chipFg"
    )
    GlassCard(
        modifier = modifier.height(36.dp),
        onClick = onClick,
        shape = CircleShape,
        tint = bg,
        focusColor = Glass.Cyan,
        contentPadding = PaddingValues(horizontal = horizontalPadding ?: if (fillWidth) 8.dp else 14.dp)
    ) {
        Box(
            modifier = if (fillWidth) Modifier.fillMaxSize() else Modifier.align(Alignment.CenterHorizontally).fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = fg,
                fontSize = fontSize,
                lineHeight = (fontSize.value + 3f).sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = Glass.CompactTextStyle
            )
        }
    }
}

@Composable
private fun LiquidLensHorizontal(
    slotCount: Int,
    selectedIndex: Int,
    slotWidth: Dp,
    modifier: Modifier = Modifier,
    slotGap: Dp = 0.dp,
    cornerRadius: Dp? = null,
    tint: Color = Color.White.copy(alpha = 0.14f),
    solidFill: Color = Color.Unspecified
) {
    var previousIndex by remember { mutableIntStateOf(selectedIndex) }
    val movingRight = remember(selectedIndex) { selectedIndex > previousIndex }
    LaunchedEffect(selectedIndex) { previousIndex = selectedIndex }

    val fast = remember { spring<Dp>(dampingRatio = 0.72f, stiffness = 920f) }
    val slow = remember { spring<Dp>(dampingRatio = 0.72f, stiffness = 270f) }
    val safeIndex = selectedIndex.coerceIn(0, (slotCount - 1).coerceAtLeast(0))
    val targetStart = (slotWidth + slotGap) * safeIndex
    val leftState = animateDpAsState(targetStart, if (movingRight) slow else fast, label = "lensLeft")
    val rightState = animateDpAsState(targetStart + slotWidth, if (movingRight) fast else slow, label = "lensRight")

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val baseSurface = Glass.Surface.copy(alpha = 0.96f)
                val topSheen = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.055f * 1.25f),
                    0.35f to Color.White.copy(alpha = 0.015f * 1.25f),
                    1f to Color.Transparent
                )
                val borderBrush = Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.20f),
                    0.5f to Color.White.copy(alpha = 0.10f),
                    1f to Color.White.copy(alpha = 0.0625f)
                )
                val borderStroke = Stroke(width = 1.dp.toPx())
                val halfStroke = borderStroke.width / 2f
                val hasTint = tint.isSpecified && tint != Color.Transparent
                val isSolid = solidFill.isSpecified

                onDrawBehind {
                    val l = leftState.value.toPx()
                    val r = rightState.value.toPx()
                    val w = (r - l).coerceAtLeast(0f)
                    val h = size.height
                    if (w <= 0.5f || h <= 0.5f) return@onDrawBehind
                    val cr = cornerRadius?.toPx() ?: (h / 2f)
                    val radius = CornerRadius(cr, cr)
                    if (isSolid) {
                        drawRoundRect(
                            color = solidFill,
                            topLeft = Offset(l, 0f),
                            size = Size(w, h),
                            cornerRadius = radius
                        )
                    } else {
                        drawRoundRect(baseSurface, Offset(l, 0f), Size(w, h), radius)
                        drawRoundRect(topSheen, Offset(l, 0f), Size(w, h), radius)
                        if (hasTint) {
                            drawRoundRect(tint, Offset(l, 0f), Size(w, h), radius)
                        }
                        if (w > borderStroke.width) {
                            drawRoundRect(
                                brush = borderBrush,
                                topLeft = Offset(l + halfStroke, halfStroke),
                                size = Size(w - borderStroke.width, (h - borderStroke.width).coerceAtLeast(0f)),
                                cornerRadius = radius,
                                style = borderStroke
                            )
                        }
                    }
                }
            }
    )
}

@Composable
private fun LiquidLensVertical(
    slotCount: Int,
    selectedIndex: Int,
    slotHeight: Dp,
    modifier: Modifier = Modifier,
    slotGap: Dp = 0.dp,
    cornerRadius: Dp = 14.dp,
    tint: Color = Color.White.copy(alpha = 0.14f),
    solidFill: Color = Color.Unspecified
) {
    var previousIndex by remember { mutableIntStateOf(selectedIndex) }
    val movingDown = remember(selectedIndex) { selectedIndex > previousIndex }
    LaunchedEffect(selectedIndex) { previousIndex = selectedIndex }

    val fast = remember { spring<Dp>(dampingRatio = 0.72f, stiffness = 920f) }
    val slow = remember { spring<Dp>(dampingRatio = 0.72f, stiffness = 270f) }
    val safeIndex = selectedIndex.coerceIn(0, (slotCount - 1).coerceAtLeast(0))
    val targetTop = (slotHeight + slotGap) * safeIndex
    val topState = animateDpAsState(targetTop, if (movingDown) slow else fast, label = "vLensTop")
    val bottomState = animateDpAsState(targetTop + slotHeight, if (movingDown) fast else slow, label = "vLensBottom")

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val baseSurface = Glass.Surface.copy(alpha = 0.96f)
                val borderBrush = Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.20f),
                    1f to Color.White.copy(alpha = 0.08f)
                )
                val borderStroke = Stroke(width = 1.dp.toPx())
                val crPx = cornerRadius.toPx()
                val radius = CornerRadius(crPx, crPx)
                val isSolid = solidFill.isSpecified
                val hasTint = tint.isSpecified && tint != Color.Transparent

                onDrawBehind {
                    val t = topState.value.toPx()
                    val b = bottomState.value.toPx()
                    val h = (b - t).coerceAtLeast(0f)
                    val w = size.width
                    if (w <= 0.5f || h <= 0.5f) return@onDrawBehind
                    if (isSolid) {
                        drawRoundRect(
                            color = solidFill,
                            topLeft = Offset(0f, t),
                            size = Size(w, h),
                            cornerRadius = radius
                        )
                    } else {
                        drawRoundRect(baseSurface, Offset(0f, t), Size(w, h), radius)
                        if (hasTint) drawRoundRect(tint, Offset(0f, t), Size(w, h), radius)
                        drawRoundRect(borderBrush, Offset(0f, t), Size(w, h), radius, style = borderStroke)
                    }
                }
            }
    )
}

/** D-pad focusable iOS Liquid Glass segmented control with sliding droplet lens. */
@Composable
fun GlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedTint: Color = Color.White.copy(alpha = 0.16f)
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .height(44.dp)
            .liquidGlass(CircleShape, intensity = 0.85f)
            .padding(4.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val slot = maxWidth / options.size.coerceAtLeast(1)
            LiquidLensHorizontal(options.size, selectedIndex, slot, tint = selectedTint)
            Row(Modifier.fillMaxSize()) {
                options.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    val interaction = remember(index) { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = when {
                            pressed -> 0.94f
                            focused -> 1.04f
                            else -> 1f
                        },
                        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
                        label = "segScale"
                    )
                    val color by animateColorAsState(
                        targetValue = when {
                            focused -> Glass.Cyan
                            selected -> Glass.Label
                            else -> Glass.Secondary
                        },
                        animationSpec = tween(180),
                        label = "segColor"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(interactionSource = interaction, indication = null) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(index)
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .border(
                                width = 1.8.dp,
                                color = if (focused) Glass.Cyan else Color.Transparent,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = color,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            style = Glass.CompactTextStyle
                        )
                    }
                }
            }
        }
    }
}

data class GlassTab(val title: String, val icon: ImageVector)

/** Floating Deep Obsidian Dock for Phones with elastic Liquid Glass pill indicator. */
@Composable
fun LiquidTabBar(
    tabs: List<GlassTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    hasLogErrors: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    val tabShape = remember { RoundedCornerShape(17.dp) }
    val dockShape = remember { RoundedCornerShape(22.dp) }
    val slotGap = 4.dp

    Box(
        modifier = modifier
            .height(64.dp)
            .clip(dockShape)
            .background(Color(0xF20B111E))
            .border(1.dp, Color.White.copy(alpha = 0.10f), dockShape)
            .padding(5.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val count = tabs.size.coerceAtLeast(1)
            val slotWidth = ((maxWidth - slotGap * (count - 1)) / count).coerceAtLeast(0.dp)
            LiquidLensHorizontal(
                slotCount = count,
                selectedIndex = selectedIndex,
                slotWidth = slotWidth,
                slotGap = slotGap,
                cornerRadius = 17.dp,
                solidFill = Color.White
            )
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(slotGap)) {
                tabs.forEachIndexed { index, tab ->
                    val selected = index == selectedIndex
                    val interaction = remember(index) { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val focused by interaction.collectIsFocusedAsState()
                    val iconScale by animateFloatAsState(
                        targetValue = when {
                            pressed -> 0.88f
                            selected -> 1.06f
                            focused -> 1.05f
                            else -> 1f
                        },
                        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
                        label = "tabIcon"
                    )
                    val bg by animateColorAsState(
                        targetValue = if (pressed && !selected) Color.White.copy(alpha = 0.12f) else Color.Transparent,
                        animationSpec = tween(140),
                        label = "tabBg"
                    )
                    val color by animateColorAsState(
                        targetValue = when {
                            selected -> Glass.Bg
                            focused -> Glass.Label
                            else -> Glass.Secondary
                        },
                        animationSpec = tween(160),
                        label = "tabColor"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(tabShape)
                            .background(bg)
                            .border(
                                1.8.dp,
                                if (focused && !selected) Color.White else Color.Transparent,
                                tabShape
                            )
                            .clickable(interactionSource = interaction, indication = null) {
                                if (!selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(index)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title,
                                tint = color,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                            )
                            if (index == tabs.lastIndex && hasLogErrors && !selected) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .size(7.dp)
                                        .background(Glass.Red, CircleShape)
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = tab.title,
                            color = color,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            style = Glass.CompactTextStyle
                        )
                    }
                }
            }
        }
    }
}

/**
 * Auto-Expandable Deep Obsidian Navigation Rail for Tablet and Android TV.
 * Collapsed to 72dp (icons only) to maximize content breathing room; smoothly expands to 196dp
 * as an overlay when D-pad focus enters the rail — zero content relayout jitter at 60fps.
 */
@Composable
fun LiquidNavRail(
    tabs: List<GlassTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    isTv: Boolean,
    hasLogErrors: Boolean,
    modifier: Modifier = Modifier,
    isRunning: Boolean = false,
    isConnecting: Boolean = false,
    isTelegramOnly: Boolean = false,
    appVersion: String = "",
    errorTabIndex: Int = tabs.lastIndex,
    railFocusRequester: FocusRequester? = null,
    contentFocusRequester: FocusRequester? = null
) {
    val haptic = LocalHapticFeedback.current
    val railScope = rememberCoroutineScope()
    val latestContentRequester by rememberUpdatedState(contentFocusRequester)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)

    var railFocused by remember { mutableStateOf(false) }
    val expanded = railFocused || !isTv
    val railWidth by animateDpAsState(
        targetValue = if (expanded) 196.dp else 72.dp,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "obsidianRailWidth"
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(durationMillis = if (expanded) 160 else 80),
        label = "obsidianRailLabelAlpha"
    )

    Column(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .onFocusChanged { railFocused = it.hasFocus }
            .background(Color(0xEB080C15))
            .border(
                width = 1.dp,
                color = if (railFocused) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f)
            )
            .padding(horizontal = 10.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Brand Mark
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Glass.stateColor(isRunning, isConnecting, isTelegramOnly).copy(alpha = 0.28f),
                                Glass.Cyan.copy(alpha = 0.18f)
                            )
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                ChihuahuaMascot(
                    isRunning = isRunning,
                    isConnecting = isConnecting,
                    isTelegramOnly = isTelegramOnly,
                    size = 28.dp,
                    interactive = false,
                    animated = false
                )
            }
            if (labelAlpha > 0.05f) {
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.graphicsLayer { alpha = labelAlpha }) {
                    Text(
                        text = "GoGoDPI",
                        color = Glass.Label,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (appVersion.isNotBlank()) {
                        Text(
                            text = "Core $appVersion",
                            color = Glass.Tertiary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Center Navigation Slots with Vertical Stretchy Liquid Lens
        val railItemHeight = 50.dp
        val railSlotGap = 8.dp
        val railSlotsHeight = railItemHeight * tabs.size + railSlotGap * (tabs.size - 1).coerceAtLeast(0)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(railSlotsHeight)
        ) {
            LiquidLensVertical(
                slotCount = tabs.size.coerceAtLeast(1),
                selectedIndex = selectedIndex,
                slotHeight = railItemHeight,
                slotGap = railSlotGap,
                cornerRadius = 14.dp,
                solidFill = Color.White
            )
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(railSlotGap)
            ) {
                tabs.forEachIndexed { index, tab ->
                    val selected = index == selectedIndex
                    val interaction = remember(index) { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val focused by interaction.collectIsFocusedAsState()
                    val scale by animateFloatAsState(
                        targetValue = when {
                            pressed -> 0.94f
                            focused -> 1.03f
                            else -> 1f
                        },
                        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                        label = "railScale$index"
                    )
                    val itemBg by animateColorAsState(
                        targetValue = if (focused && !selected) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                        animationSpec = tween(140),
                        label = "railBg$index"
                    )
                val itemFg by animateColorAsState(
                    targetValue = when {
                        selected -> Glass.Bg
                        focused -> Color.White
                        else -> Glass.Secondary
                    },
                    animationSpec = tween(140),
                    label = "railFg$index"
                )
                val focusReqMod = if (selected && railFocusRequester != null) {
                    Modifier.focusRequester(railFocusRequester)
                } else {
                    Modifier
                }
                val rightNavMod = if (contentFocusRequester != null) {
                    Modifier
                        .focusProperties { right = contentFocusRequester }
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                                if (latestSelectedIndex != index) {
                                    onSelect(index)
                                    railScope.launch {
                                        kotlinx.coroutines.delay(50)
                                        runCatching { latestContentRequester?.requestFocus() }
                                    }
                                    true
                                } else {
                                    val target = latestContentRequester
                                    if (target != null) {
                                        runCatching { target.requestFocus() }.isSuccess
                                    } else {
                                        false
                                    }
                                }
                            } else {
                                false
                            }
                        }
                } else {
                    Modifier
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .then(focusReqMod)
                        .then(rightNavMod)
                        .onFocusChanged { st ->
                            if (st.isFocused && isTv && latestSelectedIndex != index) {
                                onSelect(index)
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(itemBg)
                        .border(
                            width = if (focused) 2.2.dp else 0.dp,
                            color = if (focused) (if (selected) Glass.Cyan else Color.White) else Color.Transparent,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable(interactionSource = interaction, indication = null) {
                            if (!selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        }
                        .padding(horizontal = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start
                ) {
                    Box {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = itemFg,
                            modifier = Modifier.size(22.dp)
                        )
                        if (index == errorTabIndex && hasLogErrors && !selected) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .size(7.dp)
                                    .background(Glass.Red, CircleShape)
                            )
                        }
                    }
                    if (labelAlpha > 0.05f) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = tab.title,
                            color = itemFg,
                            fontSize = 14.sp,
                            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.graphicsLayer { alpha = labelAlpha }
                        )
                    }
                }
            }
        }
        }

        // Bottom Live Service Status Indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val railDotAccent = if (isTelegramOnly) Glass.Telegram else Glass.Green
            Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                LivePulseDot(isActive = isRunning, isConnecting = isConnecting, size = 9.dp, activeColor = railDotAccent)
            }
            if (labelAlpha > 0.05f) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = when {
                        isConnecting -> "Подключение…"
                        isRunning && isTelegramOnly -> "TG-прокси"
                        isRunning -> "VPN Активен"
                        isTelegramOnly -> "TG-прокси выкл"
                        else -> "VPN Выкл"
                    },
                    color = when {
                        isConnecting -> Glass.Orange
                        isRunning && isTelegramOnly -> Glass.Telegram
                        isRunning -> Glass.Green
                        else -> Glass.Tertiary
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer { alpha = labelAlpha }
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Minimalist Reactive Chihuahua Mascot (Inspired by StealthSurf)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Expressive minimalist geometric Chihuahua mascot with M2 collar & glowing shield medallion,
 * resting/alert/happy mood states, 3D pearl shading, and reactive ear motion.
 */
@Composable
fun ChihuahuaMascot(
    isRunning: Boolean,
    isConnecting: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    earWigglePulse: Float = 0f,
    interactive: Boolean = false,
    animated: Boolean = true,
    isTelegramOnly: Boolean = false,
    showCollar: Boolean = false,
    trackAngleRad: Float = 0f,
    celebrationJump: Float = 0f,
    trackAngleProvider: (() -> Float)? = null,
    celebrationJumpProvider: (() -> Float)? = null
) {
    val uiForeground = LocalUiForeground.current
    val allowMotion = animated && uiForeground
    var tapPulse by remember { mutableIntStateOf(0) }
    var isBlinking by remember { mutableStateOf(false) }

    // Natural blink rhythm when active or tapped (paused in background, idle, or small static marks)
    LaunchedEffect(allowMotion, isRunning, isConnecting, tapPulse) {
        if (!allowMotion) {
            isBlinking = false
            return@LaunchedEffect
        }
        if (tapPulse > 0) {
            isBlinking = true
            delay(130)
            isBlinking = false
        }
        if (!isRunning && !isConnecting) {
            isBlinking = false
            return@LaunchedEffect
        }
        while (true) {
            val waitMs = if (isConnecting) 1800L else 3600L
            delay(waitMs)
            isBlinking = true
            delay(140)
            isBlinking = false
        }
    }

    val live = allowMotion && (isRunning || isConnecting)
    val motion = if (live) rememberInfiniteTransition(label = "chihuahuaMotion") else null
    val earAngleOffsetState = motion?.animateFloat(
        initialValue = -1.6f,
        targetValue = 2.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isConnecting) 700 else 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "earWiggle"
    )
    val floatYState = motion?.animateFloat(
        initialValue = -2.0f,
        targetValue = 2.0f,
        animationSpec = infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "mascotFloat"
    )
    val accentState = animateColorAsState(Glass.stateColor(isRunning, isConnecting, isTelegramOnly), tween(450), label = "mascotAccent")
    val eyeOpennessState = animateFloatAsState(if (isBlinking) 0.12f else 1f, tween(90), label = "blink")

    val headPath = remember { Path() }
    val leftEarPath = remember { Path() }
    val rightEarPath = remember { Path() }
    val nosePath = remember { Path() }
    val mouthPath = remember { Path() }
    val neckPath = remember { Path() }
    val collarPath = remember { Path() }
    val collarBevelPath = remember { Path() }
    val shieldPath = remember { Path() }
    val shieldGlyphPath = remember { Path() }
    val leftEyeArcPath = remember { Path() }
    val rightEyeArcPath = remember { Path() }

    val clickMod = if (interactive) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { tapPulse++ }
    } else Modifier

    val isIdle = !isRunning && !isConnecting
    val isConn = isConnecting
    val isAct = isRunning

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val jump = celebrationJumpProvider?.invoke() ?: celebrationJump
                translationY = (floatYState?.value ?: 0f) - jump * this.size.height * 0.11f
            }
            .then(clickMod)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val cx = w / 2f
                val oy = if (showCollar) -h * 0.048f else 0f
                val accent = accentState.value
                val liveRatio = if (isAct) 1f else if (isConn) 0.55f else 0.15f
                val secondaryAccent = if (isTelegramOnly) Color(0xFF0EA5E9) else Color(0xFF10B981)

                val shadowY = oy + h * (if (showCollar) 0.99f else 0.94f)
                val shadowBrush = Brush.radialGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(cx, shadowY),
                    radius = w * 0.25f
                )

                val neckBrush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF9BB0CC), Color(0xFF526480)),
                    startY = oy + h * 0.80f,
                    endY = oy + h * 0.97f
                )
                val collarStroke = Stroke(width = w * 0.068f, cap = StrokeCap.Round)
                val collarBevelColor = if (!isIdle) accent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.22f)
                val collarBevelStroke = Stroke(width = w * 0.013f, cap = StrokeCap.Round)
                val ringColor = Color(0xFFE2E8F0).copy(alpha = 0.68f)
                val ringStroke = Stroke(width = w * 0.012f)

                val ty = oy + h * 0.965f
                val tw = w * 0.066f
                val th = h * 0.072f
                val shieldGlowBrush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = if (isAct) 0.65f else 0.45f),
                        Color.Transparent
                    ),
                    center = Offset(cx, ty),
                    radius = tw * 2.5f
                )
                val shieldFillBrush = Brush.linearGradient(
                    colors = listOf(Color.White, accent, secondaryAccent),
                    start = Offset(cx - tw, ty - th),
                    end = Offset(cx + tw, ty + th)
                )
                val shieldStroke = Stroke(width = w * 0.012f)
                val shieldGlyphStroke = Stroke(width = w * 0.014f, cap = StrokeCap.Round, join = StrokeJoin.Round)

                val headFillColors = if (isIdle) {
                    listOf(Color(0xFFEAF1FC), Color(0xFFC8D7EC), Color(0xFF9BB2D0))
                } else {
                    listOf(Color.White, Color(0xFFE6F2FF), if (isTelegramOnly) Color(0xFFB5DCF6) else Color(0xFFB7E2D4))
                }
                val headFillBrush = Brush.radialGradient(
                    colors = headFillColors,
                    center = Offset(cx - w * 0.08f, oy + h * 0.43f),
                    radius = w * 0.50f
                )
                val headRimBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.95f),
                        accent.copy(alpha = if (isIdle) 0.36f else 0.86f),
                        accent.copy(alpha = if (isIdle) 0.22f else 0.60f)
                    ),
                    startY = oy + h * 0.10f,
                    endY = oy + h * 0.90f
                )
                val headRimStroke = Stroke(width = w * 0.022f, join = StrokeJoin.Round)

                val earTopColor = if (isIdle) Color(0xFF7486AA).copy(alpha = 0.28f) else accent.copy(alpha = (0.38f + 0.22f * liveRatio).coerceAtMost(0.62f))
                val earBotColor = if (isIdle) Color(0xFF7486AA).copy(alpha = 0.10f) else accent.copy(alpha = 0.18f)
                val innerEarBrush = Brush.verticalGradient(
                    colors = listOf(earTopColor, earBotColor),
                    startY = oy + h * 0.18f,
                    endY = oy + h * 0.46f
                )
                val muzzleBrush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = if (isIdle) 0.55f else 0.80f), Color.Transparent),
                    center = Offset(cx, oy + h * 0.72f),
                    radius = w * 0.13f
                )
                val browColor = if (isIdle) Color(0xFF5A6E91).copy(alpha = 0.30f) else accent.copy(alpha = 0.45f)
                val sleepStroke = Stroke(width = w * 0.022f, cap = StrokeCap.Round)
                val joyStroke = Stroke(width = w * 0.024f, cap = StrokeCap.Round)
                val eyeRadiusX = if (isConn) w * 0.052f else w * 0.051f
                val irisR = eyeRadiusX * 0.62f
                val irisStroke = Stroke(width = eyeRadiusX * 0.30f, cap = StrokeCap.Round)
                val irisColor = accent.copy(alpha = 0.44f)
                val mouthStroke = Stroke(width = w * 0.021f, cap = StrokeCap.Round, join = StrokeJoin.Round)

                onDrawBehind {
                    val eyeOpenness = eyeOpennessState.value
                    val earAngleOffset = earAngleOffsetState?.value ?: 0f
                    val curTrackAngleRad = trackAngleProvider?.invoke() ?: trackAngleRad
                    val curJump = celebrationJumpProvider?.invoke() ?: celebrationJump

                    // 1. Soft ambient drop shadow inside glass keycap
                    drawOval(
                        brush = shadowBrush,
                        topLeft = Offset(cx - w * 0.24f, shadowY - h * 0.065f),
                        size = Size(w * 0.48f, h * 0.13f)
                    )

                    // 2. Neck + Obsidian Collar + Glowing Shield Medallion (M2)
                    if (showCollar) {
                        neckPath.apply {
                            reset()
                            moveTo(cx - w * 0.145f, oy + h * 0.79f)
                            lineTo(cx - w * 0.145f, oy + h * 0.91f)
                            quadraticBezierTo(cx, oy + h * 0.99f, cx + w * 0.145f, oy + h * 0.91f)
                            lineTo(cx + w * 0.145f, oy + h * 0.79f)
                            close()
                        }
                        drawPath(path = neckPath, brush = neckBrush)

                        collarPath.apply {
                            reset()
                            moveTo(cx - w * 0.165f, oy + h * 0.84f)
                            quadraticBezierTo(cx, oy + h * 0.955f, cx + w * 0.165f, oy + h * 0.84f)
                        }
                        drawPath(path = collarPath, color = Color(0xFF162236), style = collarStroke)

                        collarBevelPath.apply {
                            reset()
                            moveTo(cx - w * 0.160f, oy + h * 0.832f)
                            quadraticBezierTo(cx, oy + h * 0.946f, cx + w * 0.160f, oy + h * 0.832f)
                        }
                        drawPath(path = collarBevelPath, color = collarBevelColor, style = collarBevelStroke)

                        drawCircle(
                            color = ringColor,
                            radius = w * 0.018f,
                            center = Offset(cx, oy + h * 0.935f),
                            style = ringStroke
                        )

                        if (!isIdle) {
                            drawCircle(brush = shieldGlowBrush, radius = tw * 2.5f, center = Offset(cx, ty))
                        }

                        shieldPath.apply {
                            reset()
                            moveTo(cx, ty - th * 0.85f)
                            lineTo(cx + tw, ty - th * 0.50f)
                            quadraticBezierTo(cx + tw * 0.92f, ty + th * 0.48f, cx, ty + th * 0.92f)
                            quadraticBezierTo(cx - tw * 0.92f, ty + th * 0.48f, cx - tw, ty - th * 0.50f)
                            close()
                        }

                        if (isIdle) {
                            drawPath(shieldPath, Color(0xFF334155), style = Fill)
                            drawPath(shieldPath, Color.White.copy(alpha = 0.28f), style = shieldStroke)
                        } else {
                            drawPath(path = shieldPath, brush = shieldFillBrush, style = Fill)
                            drawPath(shieldPath, Color.White.copy(alpha = 0.78f), style = shieldStroke)

                            shieldGlyphPath.apply {
                                reset()
                                if (isTelegramOnly && isAct) {
                                    moveTo(cx - tw * 0.42f, ty)
                                    lineTo(cx + tw * 0.42f, ty - th * 0.25f)
                                    lineTo(cx + tw * 0.14f, ty + th * 0.34f)
                                    lineTo(cx - tw * 0.08f, ty + th * 0.05f)
                                } else {
                                    moveTo(cx - tw * 0.36f, ty + th * 0.02f)
                                    lineTo(cx - tw * 0.08f, ty + th * 0.30f)
                                    lineTo(cx + tw * 0.40f, ty - th * 0.24f)
                                }
                            }
                            drawPath(path = shieldGlyphPath, color = Color(0xFF070B14), style = shieldGlyphStroke)
                        }
                    }

                    // 3. Exact Original Chihuahua Head Silhouette with Tall Upright Ears
                    val baseLift = if (isIdle) -0.020f else if (isConn) 0.030f else 0.024f
                    val leftLift = baseLift + (earAngleOffset * 0.004f) + (earWigglePulse * 0.025f)
                    val rightLift = baseLift + (earAngleOffset * 0.003f) - (earWigglePulse * 0.015f)

                    headPath.apply {
                        reset()
                        moveTo(cx, oy + h * 0.30f)
                        cubicTo(cx - w * 0.09f, oy + h * 0.30f, cx - w * 0.16f, oy + h * 0.33f, cx - w * 0.21f, oy + h * 0.38f)
                        cubicTo(
                            cx - w * 0.27f, oy + h * (0.21f - leftLift),
                            cx - w * 0.38f, oy + h * (0.08f - leftLift),
                            cx - w * 0.42f, oy + h * (0.11f - leftLift)
                        )
                        cubicTo(cx - w * 0.45f, oy + h * 0.14f, cx - w * 0.40f, oy + h * 0.36f, cx - w * 0.32f, oy + h * 0.50f)
                        cubicTo(cx - w * 0.35f, oy + h * 0.59f, cx - w * 0.32f, oy + h * 0.67f, cx - w * 0.25f, oy + h * 0.74f)
                        cubicTo(cx - w * 0.16f, oy + h * 0.83f, cx - w * 0.09f, oy + h * 0.90f, cx, oy + h * 0.90f)
                        cubicTo(cx + w * 0.09f, oy + h * 0.90f, cx + w * 0.16f, oy + h * 0.83f, cx + w * 0.25f, oy + h * 0.74f)
                        cubicTo(cx + w * 0.32f, oy + h * 0.67f, cx + w * 0.35f, oy + h * 0.59f, cx + w * 0.32f, oy + h * 0.50f)
                        cubicTo(
                            cx + w * 0.40f, oy + h * 0.36f,
                            cx + w * 0.45f, oy + h * 0.14f,
                            cx + w * 0.42f, oy + h * (0.11f - rightLift)
                        )
                        cubicTo(
                            cx + w * 0.38f, oy + h * (0.08f - rightLift),
                            cx + w * 0.27f, oy + h * (0.21f - rightLift),
                            cx + w * 0.21f, oy + h * 0.38f
                        )
                        cubicTo(cx + w * 0.16f, oy + h * 0.33f, cx + w * 0.09f, oy + h * 0.30f, cx, oy + h * 0.30f)
                        close()
                    }
                    drawPath(path = headPath, brush = headFillBrush, style = Fill)
                    drawPath(path = headPath, brush = headRimBrush, style = headRimStroke)

                    // 4. Tall Inner Ears with Soft Gradient Depth
                    leftEarPath.apply {
                        reset()
                        moveTo(cx - w * 0.37f, oy + h * (0.19f - leftLift))
                        cubicTo(cx - w * 0.32f, oy + h * 0.22f, cx - w * 0.26f, oy + h * 0.32f, cx - w * 0.24f, oy + h * 0.41f)
                        quadraticBezierTo(cx - w * 0.27f, oy + h * 0.445f, cx - w * 0.30f, oy + h * 0.46f)
                        quadraticBezierTo(cx - w * 0.35f, oy + h * (0.33f - leftLift * 0.5f), cx - w * 0.37f, oy + h * (0.19f - leftLift))
                        close()
                    }
                    rightEarPath.apply {
                        reset()
                        moveTo(cx + w * 0.37f, oy + h * (0.19f - rightLift))
                        cubicTo(cx + w * 0.32f, oy + h * 0.22f, cx + w * 0.26f, oy + h * 0.32f, cx + w * 0.24f, oy + h * 0.41f)
                        quadraticBezierTo(cx + w * 0.27f, oy + h * 0.445f, cx + w * 0.30f, oy + h * 0.46f)
                        quadraticBezierTo(cx + w * 0.35f, oy + h * (0.33f - rightLift * 0.5f), cx + w * 0.37f, oy + h * (0.19f - rightLift))
                        close()
                    }
                    drawPath(leftEarPath, innerEarBrush)
                    drawPath(rightEarPath, innerEarBrush)

                    // 5. Subtle 3D Muzzle Cushion & Delicate Brow Hints
                    drawOval(
                        brush = muzzleBrush,
                        topLeft = Offset(cx - w * 0.13f, oy + h * 0.63f),
                        size = Size(w * 0.26f, h * 0.18f)
                    )

                    val browY = oy + h * (if (isIdle) 0.495f else if (isConn) 0.465f else 0.478f)
                    drawOval(
                        color = browColor,
                        topLeft = Offset(cx - w * 0.14f - w * 0.020f, browY - h * 0.010f),
                        size = Size(w * 0.040f, h * 0.020f)
                    )
                    drawOval(
                        color = browColor,
                        topLeft = Offset(cx + w * 0.14f - w * 0.020f, browY - h * 0.010f),
                        size = Size(w * 0.040f, h * 0.020f)
                    )

                    // 6. Expressive Mood Eyes at Exact Original Coordinates
                    val eyeY = oy + h * 0.57f
                    val eyeOffsetX = w * 0.145f

                    if (isIdle && showCollar) {
                        leftEyeArcPath.apply {
                            reset()
                            moveTo(cx - eyeOffsetX - w * 0.044f, eyeY - h * 0.002f)
                            quadraticBezierTo(cx - eyeOffsetX, eyeY + h * 0.032f, cx - eyeOffsetX + w * 0.044f, eyeY - h * 0.002f)
                        }
                        rightEyeArcPath.apply {
                            reset()
                            moveTo(cx + eyeOffsetX - w * 0.044f, eyeY - h * 0.002f)
                            quadraticBezierTo(cx + eyeOffsetX, eyeY + h * 0.032f, cx + eyeOffsetX + w * 0.044f, eyeY - h * 0.002f)
                        }
                        drawPath(leftEyeArcPath, Color(0xFF121E34), style = sleepStroke)
                        drawPath(rightEyeArcPath, Color(0xFF121E34), style = sleepStroke)
                    } else if (isAct && curJump > 0.30f) {
                        leftEyeArcPath.apply {
                            reset()
                            moveTo(cx - eyeOffsetX - w * 0.045f, eyeY + h * 0.012f)
                            quadraticBezierTo(cx - eyeOffsetX, eyeY - h * 0.036f, cx - eyeOffsetX + w * 0.045f, eyeY + h * 0.012f)
                        }
                        rightEyeArcPath.apply {
                            reset()
                            moveTo(cx + eyeOffsetX - w * 0.045f, eyeY + h * 0.012f)
                            quadraticBezierTo(cx + eyeOffsetX, eyeY - h * 0.036f, cx + eyeOffsetX + w * 0.045f, eyeY + h * 0.012f)
                        }
                        drawPath(leftEyeArcPath, Color(0xFF0A1424), style = joyStroke)
                        drawPath(rightEyeArcPath, Color(0xFF0A1424), style = joyStroke)
                    } else {
                        val eyeRadiusY = (eyeRadiusX * (if (isConn) 1.06f else 1.04f * eyeOpenness)).coerceAtLeast(w * 0.008f)
                        val lookX = if (isConn) cos(curTrackAngleRad) * w * 0.013f else 0f
                        val lookY = if (isConn) sin(curTrackAngleRad) * w * 0.013f else 0f

                        val eyeTint = Color(0xFF08101E)
                        drawOval(
                            color = eyeTint,
                            topLeft = Offset(cx - eyeOffsetX - eyeRadiusX, eyeY - eyeRadiusY),
                            size = Size(eyeRadiusX * 2f, eyeRadiusY * 2f)
                        )
                        drawOval(
                            color = eyeTint,
                            topLeft = Offset(cx + eyeOffsetX - eyeRadiusX, eyeY - eyeRadiusY),
                            size = Size(eyeRadiusX * 2f, eyeRadiusY * 2f)
                        )

                        if (eyeRadiusY > w * 0.020f) {
                            drawArc(
                                color = irisColor,
                                startAngle = 15f,
                                sweepAngle = 150f,
                                useCenter = false,
                                topLeft = Offset(cx - eyeOffsetX + lookX * 0.5f - irisR, eyeY + lookY * 0.5f - irisR * 0.65f),
                                size = Size(irisR * 2f, irisR * 2f),
                                style = irisStroke
                            )
                            drawArc(
                                color = irisColor,
                                startAngle = 15f,
                                sweepAngle = 150f,
                                useCenter = false,
                                topLeft = Offset(cx + eyeOffsetX + lookX * 0.5f - irisR, eyeY + lookY * 0.5f - irisR * 0.65f),
                                size = Size(irisR * 2f, irisR * 2f),
                                style = irisStroke
                            )

                            val glintBig = w * 0.016f
                            val glintMini = w * 0.007f
                            drawCircle(Color.White, glintBig, Offset(cx - eyeOffsetX - eyeRadiusX * 0.28f + lookX, eyeY - eyeRadiusY * 0.30f + lookY))
                            drawCircle(Color.White, glintBig, Offset(cx + eyeOffsetX - eyeRadiusX * 0.28f + lookX, eyeY - eyeRadiusY * 0.30f + lookY))
                            drawCircle(Color.White.copy(alpha = 0.86f), glintMini, Offset(cx - eyeOffsetX + eyeRadiusX * 0.28f + lookX, eyeY + eyeRadiusY * 0.24f + lookY))
                            drawCircle(Color.White.copy(alpha = 0.86f), glintMini, Offset(cx + eyeOffsetX + eyeRadiusX * 0.28f + lookX, eyeY + eyeRadiusY * 0.24f + lookY))
                        }
                    }

                    // 7. Cute Original Nose + Micro Highlight & Warm W-Smile
                    nosePath.apply {
                        reset()
                        moveTo(cx - w * 0.046f, oy + h * 0.675f)
                        cubicTo(cx - w * 0.046f, oy + h * 0.655f, cx + w * 0.046f, oy + h * 0.655f, cx + w * 0.046f, oy + h * 0.675f)
                        cubicTo(cx + w * 0.046f, oy + h * 0.705f, cx + w * 0.012f, oy + h * 0.728f, cx, oy + h * 0.732f)
                        cubicTo(cx - w * 0.012f, oy + h * 0.728f, cx - w * 0.046f, oy + h * 0.705f, cx - w * 0.046f, oy + h * 0.675f)
                        close()
                    }
                    drawPath(nosePath, Color(0xFF0A1424))

                    drawOval(
                        color = Color.White.copy(alpha = 0.75f),
                        topLeft = Offset(cx - w * 0.025f, oy + h * 0.667f),
                        size = Size(w * 0.024f, h * 0.012f)
                    )

                    mouthPath.apply {
                        reset()
                        moveTo(cx, oy + h * 0.728f)
                        lineTo(cx, oy + h * 0.770f)
                        when {
                            isIdle -> {
                                moveTo(cx - w * 0.042f, oy + h * 0.782f)
                                quadraticBezierTo(cx, oy + h * 0.790f, cx + w * 0.042f, oy + h * 0.782f)
                            }
                            isConn -> {
                                moveTo(cx - w * 0.036f, oy + h * 0.784f)
                                quadraticBezierTo(cx, oy + h * 0.778f, cx + w * 0.036f, oy + h * 0.784f)
                            }
                            else -> {
                                moveTo(cx - w * 0.054f, oy + h * 0.775f)
                                quadraticBezierTo(cx - w * 0.026f, oy + h * 0.808f, cx, oy + h * 0.776f)
                                quadraticBezierTo(cx + w * 0.026f, oy + h * 0.808f, cx + w * 0.054f, oy + h * 0.775f)
                            }
                        }
                    }
                    drawPath(path = mouthPath, color = Color(0xD60A1424), style = mouthStroke)
                }
            }
    )
}

// ─────────────────────────────────────────────────────────────────────────────
//  iOS-Style Grouped List Components
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun GlassSectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        modifier = modifier.padding(start = 18.dp, top = 6.dp, bottom = 2.dp),
        color = Glass.Secondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.5.sp
    )
}

@Composable
fun GlassGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(Glass.RowShape),
        content = content
    )
}

@Composable
fun GlassDivider(startIndent: Dp = 60.dp) {
    Box(
        Modifier
            .padding(start = startIndent)
            .fillMaxWidth()
            .height(0.6.dp)
            .background(Glass.Separator)
    )
}

@Composable
fun GlassIconBadge(icon: ImageVector, color: Color, size: Dp = 32.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(
                Brush.linearGradient(
                    listOf(color, color.copy(alpha = 0.72f)),
                    start = Offset.Zero,
                    end = Offset(100f, 100f)
                )
            )
            .border(0.7.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(size * 0.3f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.58f))
    }
}

@Composable
fun GlassListRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconColor: Color = Glass.Blue,
    subtitle: String? = null,
    value: String? = null,
    valueColor: Color = Glass.Secondary,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val haptic = LocalHapticFeedback.current

    val highlight by animateColorAsState(
        targetValue = when {
            pressed -> Color.White.copy(alpha = 0.12f)
            focused -> Color.White.copy(alpha = 0.09f)
            else -> Color.Transparent
        },
        animationSpec = tween(110),
        label = "rowHighlight"
    )
    val focusBorderAlpha by animateFloatAsState(
        targetValue = if (focused) 0.96f else 0f,
        animationSpec = tween(110),
        label = "rowFocusBorder"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(highlight)
            .border(2.2.dp, Color.White.copy(alpha = focusBorderAlpha), RoundedCornerShape(14.dp))
            .then(
                if (onClick != null) Modifier.clickable(interactionSource = interaction, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                } else Modifier
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            GlassIconBadge(icon, iconColor)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = Glass.Label,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = Glass.CompactTextStyle
            )
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    color = Glass.Secondary,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = Glass.CompactTextStyle
                )
            }
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            AnimatedContent(
                targetState = value,
                transitionSpec = {
                    (slideInVertically { it / 2 } + fadeIn(tween(180)))
                        .togetherWith(slideOutVertically { -it / 2 } + fadeOut(tween(120)))
                },
                label = "rowValue"
            ) { v ->
                Text(
                    text = v,
                    color = valueColor,
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = Glass.CompactTextStyle
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        } else if (showChevron && onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Glass.Tertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun GlassSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.focusProperties { canFocus = false },
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = Glass.Green,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = Color.White.copy(alpha = 0.18f),
            uncheckedBorderColor = Color.Transparent
        )
    )
}

@Composable
fun GlassBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.18f))
            .border(0.8.dp, color.copy(alpha = 0.38f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            style = Glass.CompactTextStyle
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Rich Liquid Aurora Canvas & Motion Helpers
// ─────────────────────────────────────────────────────────────────────────────

private fun buildStaticAuroraBitmap(): ImageBitmap {
    val w = 256
    val h = 256
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    c.drawColor(Glass.Bg.toArgb())

    fun drawSoftBlob(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = r * w
        p.shader = RadialGradient(
            cx * w, cy * h, radius,
            intArrayOf(
                color.copy(alpha = alpha).toArgb(),
                color.copy(alpha = alpha * 0.35f).toArgb(),
                android.graphics.Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx * w, cy * h, radius, p)
    }

    // Subtle Deep Obsidian ambient corner blooms (rich dark contrast, never muddy)
    drawSoftBlob(Glass.Cyan, 0.88f, 0.14f, 0.65f, 0.14f)
    drawSoftBlob(Glass.Indigo, 0.84f, 0.86f, 0.62f, 0.11f)
    return bmp.asImageBitmap()
}

private fun buildHeroAuroraMaskBitmap(): ImageBitmap {
    val w = 256
    val h = 256
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val radius = 0.82f * w
    p.shader = RadialGradient(
        w * 0.30f, h * 0.42f, radius,
        intArrayOf(
            android.graphics.Color.WHITE,
            android.graphics.Color.argb(92, 255, 255, 255),
            android.graphics.Color.TRANSPARENT
        ),
        floatArrayOf(0f, 0.45f, 1f),
        Shader.TileMode.CLAMP
    )
    c.drawCircle(w * 0.30f, h * 0.42f, radius, p)
    return bmp.asImageBitmap()
}

@Composable
fun LiquidBackground(accent: Color, modifier: Modifier = Modifier, energy: Float = 1f) {
    val accentState = animateColorAsState(accent, tween(500), label = "bgAccent")
    val energyState = animateFloatAsState(energy, tween(550, easing = FastOutSlowInEasing), label = "energy")

    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                val dst = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
                drawImage(
                    image = UiBitmapCache.getStaticAurora(),
                    dstSize = dst,
                    filterQuality = FilterQuality.Low
                )
                drawImage(
                    image = UiBitmapCache.getHeroAuroraMask(),
                    dstSize = dst,
                    alpha = (0.16f + 0.16f * energyState.value).coerceIn(0f, 1f),
                    colorFilter = ColorFilter.tint(accentState.value),
                    filterQuality = FilterQuality.Low
                )
            }
    )
}

@Composable
fun SonarPulseRings(
    isActive: Boolean,
    isConnecting: Boolean,
    modifier: Modifier = Modifier,
    baseSize: Dp = 140.dp,
    activeColor: Color = Glass.Green,
    shape: Shape = CircleShape
) {
    val uiForeground = LocalUiForeground.current
    if (!uiForeground || (!isActive && !isConnecting)) return
    val ringColor by animateColorAsState(
        targetValue = if (isConnecting) Glass.Orange else activeColor,
        animationSpec = tween(300),
        label = "ringColor"
    )
    val transition = rememberInfiniteTransition(label = "sonar")
    val duration = if (isConnecting) 1400 else 2500
    val progress = (0 until 3).map { i ->
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(duration, delayMillis = duration * i / 3, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ring$i"
        )
    }
    Box(modifier.size(baseSize), contentAlignment = Alignment.Center) {
        progress.forEach { state ->
            Box(
                Modifier
                    .size(baseSize)
                    .graphicsLayer {
                        val p = state.value
                        val s = 1f + p * 0.52f
                        scaleX = s
                        scaleY = s
                        alpha = (1f - p) * 0.55f
                    }
                    .border(1.4.dp, ringColor, shape)
            )
        }
    }
}

@Composable
fun LivePulseDot(
    isActive: Boolean,
    isConnecting: Boolean,
    size: Dp = 8.dp,
    activeColor: Color = Glass.Green
) {
    val live = LocalUiForeground.current && (isActive || isConnecting)
    val transition = if (live) rememberInfiniteTransition(label = "dot") else null
    val pulseState = transition?.animateFloat(
        0.4f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dotPulse"
    )
    val color by animateColorAsState(
        targetValue = when {
            isConnecting -> Glass.Orange
            isActive -> activeColor
            else -> Glass.Tertiary
        },
        animationSpec = tween(250),
        label = "dotColor"
    )
    Box(Modifier.size(size * 1.8f), contentAlignment = Alignment.Center) {
        if (live && pulseState != null) {
            Box(
                Modifier
                    .size(size * 1.8f)
                    .graphicsLayer {
                        val pulse = pulseState.value
                        alpha = pulse * 0.35f
                        scaleX = 0.7f + pulse * 0.3f
                        scaleY = 0.7f + pulse * 0.3f
                    }
                    .background(color, CircleShape)
            )
        }
        Box(Modifier.size(size).background(color, CircleShape))
    }
}

@Composable
fun GlassProgressBar(
    progress: Float,
    statusText: String,
    modifier: Modifier = Modifier,
    barColor: Color = Glass.Cyan
) {
    val animatedState = animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "progress"
    )
    val uiForeground = LocalUiForeground.current
    val xState = if (uiForeground) {
        rememberInfiniteTransition(label = "shimmer").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "shimmerX"
        )
    } else null
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                statusText,
                color = Glass.Secondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text("${(animatedState.value * 100).toInt()}%", color = barColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
                .drawWithCache {
                    val baseBrush = Brush.horizontalGradient(
                        listOf(barColor.copy(alpha = 0.85f), Color.White.copy(alpha = 0.95f), barColor)
                    )
                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                    onDrawBehind {
                        val frac = animatedState.value.coerceAtLeast(0.02f)
                        val barW = size.width * frac
                        drawRoundRect(
                            brush = baseBrush,
                            size = Size(barW, size.height),
                            cornerRadius = corner
                        )
                        // Smooth clipped highlight sweep (no edge clamping/sticking)
                        if (barW > 12f && xState != null) {
                            val bandW = (barW * 0.30f).coerceIn(24f, 96f)
                            val sweepX = -bandW + (barW + bandW * 2f) * xState.value
                            clipRect(left = 0f, top = 0f, right = barW, bottom = size.height) {
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.36f),
                                    topLeft = Offset(sweepX, 0f),
                                    size = Size(bandW, size.height),
                                    cornerRadius = corner
                                )
                            }
                        }
                    }
                }
        )
    }
}

@Composable
fun GlassLargeTitle(text: String, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            fadeIn(tween(110)).togetherWith(fadeOut(tween(80)))
        },
        label = "largeTitle",
        modifier = modifier
    ) { t ->
        Text(
            t,
            style = Glass.CompactTextStyle.copy(
                fontSize = 28.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.7).sp
            ),
            color = Glass.Label,
            maxLines = 1
        )
    }
}

@Composable
fun DialogGlassBackdrop(blurRadius: Int = 60) {
    val view = LocalView.current
    val layout = rememberAppLayoutProfile()
    val enableWindowBlur = !layout.isTv && !isEmulatorRuntime && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    SideEffect {
        val window = (view as? DialogWindowProvider)?.window
            ?: (view.parent as? DialogWindowProvider)?.window
            ?: return@SideEffect
        window.setDimAmount(if (enableWindowBlur) 0.42f else 0.62f)
        if (enableWindowBlur) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            val attrs = window.attributes
            if (attrs.blurBehindRadius != blurRadius) {
                attrs.blurBehindRadius = blurRadius
                window.attributes = attrs
            }
        }
    }
}
