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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeChild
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

    fun stateColor(isRunning: Boolean, isConnecting: Boolean): Color = when {
        isConnecting -> Orange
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
        onDrawBehind {
            drawRect(baseSurface)
            drawRect(topSheen)
        }
    }
    .then(
        if (tint.isSpecified && tint != Color.Transparent) {
            Modifier.drawBehind { drawRect(tint) }
        } else Modifier
    )
    .border(
        BorderStroke(
            borderWidth,
            Brush.linearGradient(
                0f to Color.White.copy(alpha = (0.16f * intensity).coerceAtMost(0.28f)),
                0.5f to Color.White.copy(alpha = (0.08f * intensity).coerceAtMost(0.14f)),
                1f to Color.White.copy(alpha = (0.05f * intensity).coerceAtMost(0.10f))
            )
        ),
        shape
    )

private val isEmulatorRuntime: Boolean by lazy {
    Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
        Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
        Build.FINGERPRINT.startsWith("generic") ||
        Build.MODEL.contains("Emulator", ignoreCase = true)
}

/** Frosted glass chrome with real RenderEffect backdrop blur (API 31+ phones/tablets) and zero-cost optical frost on TV/emulators. */
fun Modifier.frostedGlass(
    hazeState: HazeState,
    shape: Shape,
    tint: Color = Color(0xFF0A0F1D).copy(alpha = 0.60f),
    blurRadius: Dp = 18.dp,
    disableBlur: Boolean = false
): Modifier = if (disableBlur || isEmulatorRuntime || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
    this.liquidGlass(shape, tint = tint, intensity = 1.04f)
} else {
    this
        .hazeChild(
            state = hazeState,
            shape = shape,
            style = HazeStyle(tint = tint, blurRadius = blurRadius, noiseFactor = 0f)
        )
        .liquidGlass(shape, intensity = 1.02f)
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
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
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
    modifier: Modifier = Modifier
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
        contentPadding = PaddingValues(horizontal = 14.dp)
    ) {
        Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
            Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun LiquidLensHorizontal(
    slotCount: Int,
    selectedIndex: Int,
    slotWidth: Dp,
    modifier: Modifier = Modifier,
    tint: Color = Color.White.copy(alpha = 0.14f)
) {
    var previousIndex by remember { mutableIntStateOf(selectedIndex) }
    val movingRight = remember(selectedIndex) { selectedIndex > previousIndex }
    LaunchedEffect(selectedIndex) { previousIndex = selectedIndex }

    val fast = spring<Dp>(dampingRatio = 0.72f, stiffness = 920f)
    val slow = spring<Dp>(dampingRatio = 0.72f, stiffness = 270f)
    val target = slotWidth * selectedIndex.coerceIn(0, (slotCount - 1).coerceAtLeast(0))
    val left by animateDpAsState(target, if (movingRight) slow else fast, label = "lensLeft")
    val right by animateDpAsState(target + slotWidth, if (movingRight) fast else slow, label = "lensRight")

    Box(
        modifier = modifier
            .offset(x = left)
            .width((right - left).coerceAtLeast(0.dp))
            .fillMaxHeight()
            .liquidGlass(CircleShape, tint = tint, intensity = 1.25f)
    )
}

@Composable
private fun LiquidLensVertical(
    slotCount: Int,
    selectedIndex: Int,
    slotHeight: Dp,
    modifier: Modifier = Modifier,
    tint: Color = Color.White.copy(alpha = 0.14f)
) {
    var previousIndex by remember { mutableIntStateOf(selectedIndex) }
    val movingDown = remember(selectedIndex) { selectedIndex > previousIndex }
    LaunchedEffect(selectedIndex) { previousIndex = selectedIndex }

    val fast = spring<Dp>(dampingRatio = 0.72f, stiffness = 920f)
    val slow = spring<Dp>(dampingRatio = 0.72f, stiffness = 270f)
    val target = slotHeight * selectedIndex.coerceIn(0, (slotCount - 1).coerceAtLeast(0))
    val top by animateDpAsState(target, if (movingDown) slow else fast, label = "vLensTop")
    val bottom by animateDpAsState(target + slotHeight, if (movingDown) fast else slow, label = "vLensBottom")

    Box(
        modifier = modifier
            .offset(y = top)
            .height((bottom - top).coerceAtLeast(0.dp))
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(22.dp), tint = tint, intensity = 1.25f)
    )
}

/** D-pad focusable iOS Liquid Glass segmented control with sliding droplet lens. */
@Composable
fun GlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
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
            LiquidLensHorizontal(options.size, selectedIndex, slot, tint = Color.White.copy(alpha = 0.16f))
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
                        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
    }
}

data class GlassTab(val title: String, val icon: ImageVector)

/** Floating Deep Obsidian Dock for Phones. */
@Composable
fun LiquidTabBar(
    tabs: List<GlassTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    @Suppress("UNUSED_PARAMETER") hazeState: HazeState,
    modifier: Modifier = Modifier,
    hasLogErrors: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xF20B111E))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
            .padding(5.dp)
    ) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    targetValue = when {
                        selected -> Color.White
                        pressed -> Color.White.copy(alpha = 0.12f)
                        else -> Color.Transparent
                    },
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
                        .clip(RoundedCornerShape(17.dp))
                        .background(bg)
                        .border(1.8.dp, if (focused && !selected) Color.White else Color.Transparent, RoundedCornerShape(17.dp))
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
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.title,
                        color = color,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Auto-Expandable Deep Obsidian Navigation Rail for Tablet and Android TV.
 * Collapsed to 74dp (icons only) to maximize content breathing room; smoothly expands to 196dp
 * as an overlay when D-pad focus enters the rail — zero content relayout jitter at 60fps.
 */
@Composable
fun LiquidNavRail(
    tabs: List<GlassTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    @Suppress("UNUSED_PARAMETER") hazeState: HazeState,
    isTv: Boolean,
    hasLogErrors: Boolean,
    modifier: Modifier = Modifier,
    isRunning: Boolean = false,
    isConnecting: Boolean = false,
    appVersion: String = "",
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
                                Glass.stateColor(isRunning, isConnecting).copy(alpha = 0.28f),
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
                    size = 28.dp,
                    interactive = false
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

        // Center Navigation Slots
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    targetValue = when {
                        selected -> Color.White
                        focused -> Color.White.copy(alpha = 0.14f)
                        else -> Color.Transparent
                    },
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
                        .padding(horizontal = 14.dp),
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
                        if (index == tabs.lastIndex && hasLogErrors && !selected) {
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

        // Bottom Live VPN Status Indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LivePulseDot(isActive = isRunning, isConnecting = isConnecting, size = 9.dp)
            if (labelAlpha > 0.05f) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when {
                        isConnecting -> "Подключение…"
                        isRunning -> "VPN Активен"
                        else -> "VPN Выкл"
                    },
                    color = when {
                        isConnecting -> Glass.Orange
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
 * Expressive minimalist geometric Chihuahua mascot with reactive ear motion,
 * periodic organic blinks, and Liquid Glass glow synced to protection state.
 * Tapping lets the user interact directly (playful ear perk & blink).
 */
@Composable
fun ChihuahuaMascot(
    isRunning: Boolean,
    isConnecting: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    earWigglePulse: Float = 0f,
    interactive: Boolean = false
) {
    val uiForeground = LocalUiForeground.current
    var tapPulse by remember { mutableIntStateOf(0) }
    var isBlinking by remember { mutableStateOf(false) }

    // Natural blink rhythm (automatically paused when UI is in background)
    LaunchedEffect(uiForeground, isConnecting, tapPulse) {
        if (!uiForeground) {
            isBlinking = false
            return@LaunchedEffect
        }
        if (tapPulse > 0) {
            isBlinking = true
            delay(130)
            isBlinking = false
        }
        while (true) {
            val waitMs = if (isConnecting) 1800L else 3600L
            delay(waitMs)
            isBlinking = true
            delay(140)
            isBlinking = false
        }
    }

    val live = uiForeground && (isRunning || isConnecting)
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
    val tapScaleState = animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium),
        label = "tapScale"
    )
    val accentState = animateColorAsState(Glass.stateColor(isRunning, isConnecting), tween(450), label = "mascotAccent")
    val liveRatioState = animateFloatAsState(if (isRunning) 1f else if (isConnecting) 0.55f else 0.15f, tween(450), label = "liveRatio")
    val eyeOpennessState = animateFloatAsState(if (isBlinking) 0.12f else 1f, tween(90), label = "blink")

    val headPath = remember { Path() }
    val leftEarPath = remember { Path() }
    val rightEarPath = remember { Path() }
    val nosePath = remember { Path() }
    val mouthPath = remember { Path() }

    val clickMod = if (interactive) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { tapPulse++ }
    } else Modifier

    val accentColor = accentState.value
    val liveRatio = liveRatioState.value
    val headFillBrush = remember(accentColor, liveRatio) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.96f),
                Color(0xFFDCEEFF).copy(alpha = 0.88f),
                accentColor.copy(alpha = 0.28f + 0.14f * liveRatio)
            )
        )
    }
    val headRimBrush = remember(accentColor) {
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.9f), accentColor.copy(alpha = 0.65f))
        )
    }

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                translationY = floatYState?.value ?: 0f
                scaleX = tapScaleState.value
                scaleY = tapScaleState.value
            }
            .then(clickMod)
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val accent = accentColor
        val eyeOpenness = eyeOpennessState.value
        val earAngleOffset = earAngleOffsetState?.value ?: 0f

        val earLift = (if (isRunning || isConnecting) 0.03f else -0.02f) + (earAngleOffset * 0.005f) + (earWigglePulse * 0.022f)

        // Minimal Chihuahua head path with signature tall upright ears (reused Path avoids 60fps GC)
        headPath.apply {
            reset()
            moveTo(cx, h * 0.30f)
            // Left brow & ear
            cubicTo(cx - w * 0.09f, h * 0.30f, cx - w * 0.16f, h * 0.33f, cx - w * 0.21f, h * 0.38f)
            // Left ear peak
            cubicTo(
                cx - w * 0.27f, h * (0.21f - earLift),
                cx - w * 0.38f, h * (0.08f - earLift),
                cx - w * 0.42f, h * (0.11f - earLift)
            )
            // Left ear outer sweep to cheek
            cubicTo(cx - w * 0.45f, h * 0.14f, cx - w * 0.40f, h * 0.36f, cx - w * 0.32f, h * 0.50f)
            // Left cheek down to rounded chin
            cubicTo(cx - w * 0.35f, h * 0.59f, cx - w * 0.32f, h * 0.67f, cx - w * 0.25f, h * 0.74f)
            cubicTo(cx - w * 0.16f, h * 0.83f, cx - w * 0.09f, h * 0.90f, cx, h * 0.90f)
            // Right chin & cheek mirrored
            cubicTo(cx + w * 0.09f, h * 0.90f, cx + w * 0.16f, h * 0.83f, cx + w * 0.25f, h * 0.74f)
            cubicTo(cx + w * 0.32f, h * 0.67f, cx + w * 0.35f, h * 0.59f, cx + w * 0.32f, h * 0.50f)
            // Right ear outer sweep up to peak
            cubicTo(
                cx + w * 0.40f, h * 0.36f,
                cx + w * 0.45f, h * 0.14f,
                cx + w * 0.42f, h * (0.11f + earLift * 0.5f)
            )
            // Right ear inner curve back to crown
            cubicTo(
                cx + w * 0.38f, h * (0.08f + earLift * 0.5f),
                cx + w * 0.27f, h * (0.21f + earLift * 0.5f),
                cx + w * 0.21f, h * 0.38f
            )
            cubicTo(cx + w * 0.16f, h * 0.33f, cx + w * 0.09f, h * 0.30f, cx, h * 0.30f)
            close()
        }

        // Translucent frosted liquid glass body fill (cached Brush — zero 60fps allocations)
        drawPath(
            path = headPath,
            brush = headFillBrush,
            style = Fill
        )
        // Specular outline rim
        drawPath(
            path = headPath,
            brush = headRimBrush,
            style = Stroke(width = w * 0.022f, join = StrokeJoin.Round)
        )

        // Minimal inner ear accents
        leftEarPath.apply {
            reset()
            moveTo(cx - w * 0.37f, h * (0.19f - earLift))
            cubicTo(cx - w * 0.32f, h * 0.22f, cx - w * 0.26f, h * 0.32f, cx - w * 0.24f, h * 0.41f)
            lineTo(cx - w * 0.30f, h * 0.46f)
            close()
        }
        rightEarPath.apply {
            reset()
            moveTo(cx + w * 0.37f, h * (0.19f + earLift * 0.5f))
            cubicTo(cx + w * 0.32f, h * 0.22f, cx + w * 0.26f, h * 0.32f, cx + w * 0.24f, h * 0.41f)
            lineTo(cx + w * 0.30f, h * 0.46f)
            close()
        }
        val innerEarColor = accent.copy(alpha = 0.28f + 0.22f * liveRatio)
        drawPath(leftEarPath, innerEarColor)
        drawPath(rightEarPath, innerEarColor)

        // Expressive eyes
        val eyeY = h * 0.57f
        val eyeOffsetX = w * 0.145f
        val eyeRadiusX = w * 0.048f
        val eyeRadiusY = eyeRadiusX * eyeOpenness

        val eyeTint = Color(0xFF0A1424)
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

        // Bright glass catchlights in eyes when open
        if (!isBlinking) {
            val glintR = w * 0.015f
            drawCircle(Color.White.copy(alpha = 0.9f), glintR, Offset(cx - eyeOffsetX - eyeRadiusX * 0.28f, eyeY - eyeRadiusX * 0.32f))
            drawCircle(Color.White.copy(alpha = 0.9f), glintR, Offset(cx + eyeOffsetX - eyeRadiusX * 0.28f, eyeY - eyeRadiusX * 0.32f))
        }

        // Cute rounded triangular nose
        nosePath.apply {
            reset()
            moveTo(cx - w * 0.048f, h * 0.675f)
            cubicTo(cx - w * 0.048f, h * 0.655f, cx + w * 0.048f, h * 0.655f, cx + w * 0.048f, h * 0.675f)
            cubicTo(cx + w * 0.048f, h * 0.705f, cx + w * 0.012f, h * 0.728f, cx, h * 0.732f)
            cubicTo(cx - w * 0.012f, h * 0.728f, cx - w * 0.048f, h * 0.705f, cx - w * 0.048f, h * 0.675f)
            close()
        }
        drawPath(nosePath, Color(0xFF0A1424))

        // Minimal mouth / happy whisker curve
        mouthPath.apply {
            reset()
            moveTo(cx, h * 0.728f)
            lineTo(cx, h * 0.772f)
            moveTo(cx - w * 0.052f, h * (if (isRunning) 0.775f else 0.785f))
            quadraticBezierTo(cx, h * (if (isRunning) 0.808f else 0.790f), cx + w * 0.052f, h * (if (isRunning) 0.775f else 0.785f))
        }
        drawPath(
            path = mouthPath,
            color = Color(0xCC0A1424),
            style = Stroke(width = w * 0.024f, cap = StrokeCap.Round)
        )
    }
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
fun GlassDivider(startIndent: Dp = 58.dp) {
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
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(highlight)
            .border(2.2.dp, Color.White.copy(alpha = focusBorderAlpha), RoundedCornerShape(14.dp))
            .then(
                if (onClick != null) Modifier.clickable(interactionSource = interaction, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                } else Modifier
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            GlassIconBadge(icon, iconColor)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = Glass.Label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = Glass.Secondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp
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
                Text(v, color = valueColor, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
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
                    colorFilter = ColorFilter.tint(accent),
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
    baseSize: Dp = 140.dp
) {
    val uiForeground = LocalUiForeground.current
    if (!uiForeground || (!isActive && !isConnecting)) return
    val ringColor by animateColorAsState(
        targetValue = if (isConnecting) Glass.Orange else Glass.Green,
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
                    .border(1.4.dp, ringColor, CircleShape)
            )
        }
    }
}

@Composable
fun LivePulseDot(isActive: Boolean, isConnecting: Boolean, size: Dp = 8.dp) {
    val live = LocalUiForeground.current && (isActive || isConnecting)
    val transition = if (live) rememberInfiniteTransition(label = "dot") else null
    val pulseState = transition?.animateFloat(
        0.4f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dotPulse"
    )
    val color by animateColorAsState(
        targetValue = when {
            isConnecting -> Glass.Orange
            isActive -> Glass.Green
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
    val shimmer = rememberInfiniteTransition(label = "shimmer")
    val xState = shimmer.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "shimmerX"
    )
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
                        if (barW > 12f) {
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
            style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.7).sp),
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
