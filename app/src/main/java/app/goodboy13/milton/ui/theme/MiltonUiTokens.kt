package app.goodboy13.milton.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.milton.R

/**
 * Alabaster & Charcoal — UI Design Baseline v1.0
 *
 * - Dual-mode warm stone / warm charcoal tonal surface stepping (zero cold blue-grays)
 * - Hairline Chrome: 1px structural dividers on pane/rail/header/table edges only
 * - Concentric geometry: 6dp outer / 4dp container padding / 2dp inner controls
 * - Typography: Space Grotesk (headings), Inter (body), JetBrains Mono (readouts, tabular-nums)
 * - Motion: Tactile Micro-Detent (80ms fast / 190ms base, cubic-bezier(0.34, 1.3, 0.64, 1), 0.985 press)
 * - Overlays: crisp 1px hairline + micro-lift shadow, zero backdrop blur
 */
val LocalDarkStudio = staticCompositionLocalOf { false }

object MiltonMotion {
    /** Tactile Micro-Detent easing curve [v1.0]. */
    val DetentEasing = CubicBezierEasing(0.34f, 1.3f, 0.64f, 1f)
    val StandardEasing = DetentEasing
    val DecelerateEasing = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f)
    val AccelerateEasing = CubicBezierEasing(0.3f, 0.0f, 1.0f, 1.0f)

    const val FastDurationMs = 80
    const val BaseDurationMs = 190
    const val ToolHighlightMs = 120
    const val PresetPreviewCrossfadeMs = 150
    const val LayerReorderMs = 180
    const val PressScale = 0.985f
    const val HoldSweepMs = 450

    // Semantic aliases used across chrome transitions
    const val EnterDurationMs = BaseDurationMs
    const val ExitDurationMs = FastDurationMs
    const val SpatialEnterMs = BaseDurationMs
    const val SpatialExitMs = FastDurationMs
    const val MicroDurationMs = FastDurationMs
}

@OptIn(ExperimentalTextApi::class)
private fun buildSpaceGroteskFamily(): FontFamily = FontFamily(
    Font(
        resId = R.font.space_grotesk,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.space_grotesk,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.space_grotesk,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.space_grotesk,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    )
)

@OptIn(ExperimentalTextApi::class)
private fun buildInterFamily(): FontFamily = FontFamily(
    Font(
        resId = R.font.inter,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(400),
            FontVariation.Setting("opsz", 14f)
        )
    ),
    Font(
        resId = R.font.inter,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(500),
            FontVariation.Setting("opsz", 14f)
        )
    ),
    Font(
        resId = R.font.inter,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(600),
            FontVariation.Setting("opsz", 14f)
        )
    ),
    Font(
        resId = R.font.inter,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(700),
            FontVariation.Setting("opsz", 14f)
        )
    )
)

@OptIn(ExperimentalTextApi::class)
private fun buildJetBrainsMonoFamily(): FontFamily = FontFamily(
    Font(
        resId = R.font.jetbrains_mono,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.jetbrains_mono,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.jetbrains_mono,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.jetbrains_mono,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    )
)

object MiltonUiTokens {
    val HeadingFontFamily: FontFamily = buildSpaceGroteskFamily()
    val FontFamily: FontFamily = buildInterFamily()
    val MonoFontFamily: FontFamily = buildJetBrainsMonoFamily()
    const val TabularNums = "tnum"

    // --- Alabaster Stone (light default) / Warm Charcoal (dark) tonal ramp ---
    val Surface0 @Composable get() = if (LocalDarkStudio.current) Color(0xFF141413) else Color(0xFFFAF9F6)
    val Surface1 @Composable get() = if (LocalDarkStudio.current) Color(0xFF1B1A18) else Color(0xFFF3F1EC)
    val Surface2 @Composable get() = if (LocalDarkStudio.current) Color(0xFF22211E) else Color(0xFFECE9E2)
    val Surface3 @Composable get() = if (LocalDarkStudio.current) Color(0xFF292724) else Color(0xFFE4E0D8)
    val Surface4 @Composable get() = if (LocalDarkStudio.current) Color(0xFF302E2A) else Color(0xFFDBD7CE)

    // Structural hairline (1px boundaries for panes, rails, headers, tables, overlays)
    val Hairline @Composable get() = Surface4
    val DotColor @Composable get() = if (LocalDarkStudio.current) Color(0xFF383530) else Color(0xFFD1CCC1)

    // Surface role aliases
    val SurfaceDock @Composable get() = Surface2
    val SurfaceWindow @Composable get() = Surface1
    val SurfacePopover @Composable get() = Surface1
    val SurfaceDialog @Composable get() = Surface1
    val SurfaceContainerLow @Composable get() = Surface1
    val SurfaceCard @Composable get() = Surface2
    val SurfaceCardSelected @Composable get() = if (LocalDarkStudio.current) Color(0xFF1F2B3C) else Color(0xFFE0ECF7)
    val SurfaceControl @Composable get() = Surface3
    val SurfaceInset @Composable get() = Surface3
    val SurfaceScrim @Composable get() = if (LocalDarkStudio.current) Color(0x8A0C0B0A) else Color(0x521A1918)

    // Overlay micro-lift ink shadow (zero backdrop blur)
    val ShadowLiftColor @Composable get() = if (LocalDarkStudio.current) Color(0x6B000000) else Color(0x1F1A1918)

    // Divider / legacy border aliases
    val DividerSubtle @Composable get() = Hairline
    val BorderSubtle @Composable get() = if (LocalDarkStudio.current) Color(0x24F4F2EC) else Color(0x1F1A1918)
    val BorderDefault @Composable get() = Hairline
    val BorderStrong @Composable get() = if (LocalDarkStudio.current) Color(0x5CF4F2EC) else Color(0x521A1918)
    val BorderFocus @Composable get() = AccentPrimary

    // --- Ink Hierarchy ---
    val TextPrimary @Composable get() = if (LocalDarkStudio.current) Color(0xFFF4F2EC) else Color(0xFF1A1918)
    val TextSecondary @Composable get() = if (LocalDarkStudio.current) Color(0xFFB8B3A9) else Color(0xFF5C5953)
    val TextMuted @Composable get() = if (LocalDarkStudio.current) Color(0xFF8C877E) else Color(0xFF78746C)
    val TextDisabled @Composable get() = if (LocalDarkStudio.current) Color(0xFF5D5A53) else Color(0xFFA6A196)

    // --- Primary Accent (#0A66C2 light / #2574D4 dark, #FFFFFF on-accent in both) ---
    val OnAccent @Composable get() = Color(0xFFFFFFFF)
    val AccentPrimary @Composable get() = if (LocalDarkStudio.current) Color(0xFF2574D4) else Color(0xFF0A66C2)
    val AccentPrimaryHover @Composable get() = if (LocalDarkStudio.current) Color(0xFF3381DE) else Color(0xFF0856A3)
    val AccentPrimaryText @Composable get() = if (LocalDarkStudio.current) Color(0xFF6BA6EE) else Color(0xFF0A66C2)
    val AccentPrimarySoft @Composable get() = AccentPrimary
    val AccentHalo @Composable get() = if (LocalDarkStudio.current) Color(0x522574D4) else Color(0x3D0A66C2)
    val AccentPrimaryContainer @Composable get() = SurfaceCardSelected
    val SelectionFill @Composable get() = AccentPrimary
    val OnSelectionFill @Composable get() = OnAccent

    // --- 4-Tone Studio Pigments (harmonized earth/studio palette) ---
    // Pigment 1: Cobalt / Studio Blue (geometry, size, tips, viewport locks) -> AccentPrimary
    // Pigment 2: Mineral Sage (surface, hardness, paper texture, wetness, success)
    val AccentSurface @Composable get() = if (LocalDarkStudio.current) Color(0xFF5BA37C) else Color(0xFF3D7A5A)
    val AccentSuccess @Composable get() = AccentSurface
    val AccentSuccessContainer @Composable get() = if (LocalDarkStudio.current) Color(0x335BA37C) else Color(0x243D7A5A)

    // Pigment 3: Raw Ochre (coverage, opacity, flow, multiply, caution)
    val AccentCoverage @Composable get() = if (LocalDarkStudio.current) Color(0xFFDC9849) else Color(0xFFC27A2C)
    val AccentCoverageText @Composable get() = if (LocalDarkStudio.current) Color(0xFFDC9849) else Color(0xFF945819)
    val AccentCaution @Composable get() = AccentCoverage
    val AccentCautionContainer @Composable get() = if (LocalDarkStudio.current) Color(0x33DC9849) else Color(0x24C27A2C)

    // Pigment 4: Burnt / Terracotta Umber (dynamics, tilt, noise, skip, jitter, stabilizer)
    val AccentDynamics @Composable get() = if (LocalDarkStudio.current) Color(0xFFC2736D) else Color(0xFF8A4F4F)

    // --- Destructive (used for 450ms hold-to-sweep fill) ---
    val AccentDestructive @Composable get() = if (LocalDarkStudio.current) Color(0xFFE05246) else Color(0xFFB42318)
    val AccentDestructiveContainer @Composable get() = if (LocalDarkStudio.current) Color(0x33E05246) else Color(0x24B42318)

    // --- State Layers ---
    val StateLayerHover @Composable get() = TextPrimary.copy(alpha = 0.06f)
    val StateLayerPress @Composable get() = TextPrimary.copy(alpha = 0.11f)

    // --- Dual-Tone Canvas Overlay Contrast Strokes ---
    val OverlayDarkCasing = Color(0xCC141413)
    val OverlayLightStroke = Color(0xF5FAF9F6)
    val OverlayHandleFill = Color(0xFFFAF9F6)
    val OverlayHandleStroke = Color(0xFF0A66C2)
    val OverlayCutoutDark = Color(0xFF141413)

    // --- 4dp Spacing Scale ---
    val SpaceXxs = 2.dp
    val SpaceXs = 4.dp
    val SpaceSm = 8.dp
    val SpaceMd = 12.dp
    val SpaceLg = 16.dp
    val SpaceXl = 24.dp

    // --- Ergonomics & Target Sizing (coarse pointer >= 44dp) ---
    val TouchTargetMin = 44.dp
    val TouchTargetCompact = 36.dp
    val DockHeight = 52.dp      // 4dp pad top + 44dp control + 4dp pad bottom
    val StatusBarHeight = 40.dp
    val RailWidth = 64.dp       // 4dp pad left + 56dp stacked CAD button + 4dp pad right
    val IconSm = 15.dp
    val IconMd = 18.dp
    val IconLg = 20.dp

    // --- Concentric Corner Radius Scale: outer (6dp) - pad (4dp) = inner (2dp) ---
    val RadiusOuter = 6.dp
    val PadContainer = 4.dp
    val RadiusInner = 2.dp

    val RadiusDock = RadiusOuter
    val RadiusWindow = RadiusOuter
    val RadiusDialog = RadiusOuter
    val RadiusCard = RadiusInner
    val RadiusControl = RadiusInner
    val RadiusChip = RadiusInner

    // --- Typography Scale ---
    val TypeHeadline = 16.sp
    val TypeTitle = 14.sp
    val TypeSection = 12.sp
    val TypeBody = 14.sp
    val TypeLabel = 12.sp
    val TypeMono = 11.5.sp
    val TypeCaption = 11.sp
    val TypeMicro = 10.sp
    val LabelTracking = 0.72.sp // 0.06em at 12sp
}

private val NoFontPadding = PlatformTextStyle(includeFontPadding = false)

private val MiltonTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = MiltonUiTokens.HeadingFontFamily,
        fontSize = MiltonUiTokens.TypeHeadline,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.25).sp,
        platformStyle = NoFontPadding
    ),
    titleMedium = TextStyle(
        fontFamily = MiltonUiTokens.HeadingFontFamily,
        fontSize = MiltonUiTokens.TypeHeadline,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.22).sp,
        platformStyle = NoFontPadding
    ),
    titleSmall = TextStyle(
        fontFamily = MiltonUiTokens.HeadingFontFamily,
        fontSize = MiltonUiTokens.TypeTitle,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.15).sp,
        platformStyle = NoFontPadding
    ),
    bodyMedium = TextStyle(
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeBody,
        fontWeight = FontWeight.Normal,
        lineHeight = 19.sp,
        platformStyle = NoFontPadding
    ),
    labelLarge = TextStyle(
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeLabel,
        fontWeight = FontWeight.Medium,
        platformStyle = NoFontPadding
    ),
    labelMedium = TextStyle(
        fontFamily = MiltonUiTokens.MonoFontFamily,
        fontSize = MiltonUiTokens.TypeCaption,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = MiltonUiTokens.TabularNums,
        platformStyle = NoFontPadding
    ),
    labelSmall = TextStyle(
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeLabel,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = MiltonUiTokens.LabelTracking,
        platformStyle = NoFontPadding
    )
)

private val InstrumentRippleAlpha = RippleAlpha(
    draggedAlpha = 0.12f,
    focusedAlpha = 0.10f,
    hoveredAlpha = 0.06f,
    pressedAlpha = 0.10f
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiltonTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDarkStudio provides dark) {
        val baseScheme = if (dark) darkColorScheme() else lightColorScheme()
        val ink = MiltonUiTokens.TextPrimary
        val colorScheme = baseScheme.copy(
            primary = MiltonUiTokens.AccentPrimary,
            onPrimary = MiltonUiTokens.OnAccent,
            primaryContainer = MiltonUiTokens.AccentPrimaryContainer,
            onPrimaryContainer = MiltonUiTokens.TextPrimary,
            secondary = MiltonUiTokens.AccentSurface,
            onSecondary = MiltonUiTokens.OnAccent,
            tertiary = MiltonUiTokens.AccentCoverage,
            onTertiary = MiltonUiTokens.OnAccent,
            background = MiltonUiTokens.Surface0,
            onBackground = MiltonUiTokens.TextPrimary,
            surface = MiltonUiTokens.Surface1,
            onSurface = MiltonUiTokens.TextPrimary,
            surfaceVariant = MiltonUiTokens.Surface2,
            onSurfaceVariant = MiltonUiTokens.TextSecondary,
            surfaceContainerLowest = MiltonUiTokens.Surface0,
            surfaceContainerLow = MiltonUiTokens.Surface1,
            surfaceContainer = MiltonUiTokens.Surface2,
            surfaceContainerHigh = MiltonUiTokens.Surface3,
            surfaceContainerHighest = MiltonUiTokens.Surface4,
            outline = MiltonUiTokens.Hairline,
            outlineVariant = MiltonUiTokens.BorderSubtle,
            scrim = MiltonUiTokens.SurfaceScrim,
            error = MiltonUiTokens.AccentDestructive,
            onError = MiltonUiTokens.OnAccent,
            surfaceTint = Color.Transparent
        )
        val rippleConfig = RippleConfiguration(color = ink, rippleAlpha = InstrumentRippleAlpha)
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MiltonTypography
        ) {
            ProvideTextStyle(
                TextStyle(
                    fontFamily = MiltonUiTokens.FontFamily,
                    color = ink,
                    platformStyle = NoFontPadding
                )
            ) {
                CompositionLocalProvider(
                    LocalRippleConfiguration provides rippleConfig,
                    content = content
                )
            }
        }
    }
}

/**
 * Draw crisp 1px structural hairline boundaries on selected edges only.
 */
fun Modifier.hairlineBorders(
    color: Color,
    top: Boolean = false,
    bottom: Boolean = false,
    start: Boolean = false,
    end: Boolean = false,
    thickness: Dp = 1.dp
): Modifier = drawWithContent {
    drawContent()
    val strokePx = thickness.toPx()
    val half = strokePx * 0.5f
    if (top) {
        drawLine(color, Offset(0f, half), Offset(size.width, half), strokePx)
    }
    if (bottom) {
        val y = size.height - half
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokePx)
    }
    if (start) {
        drawLine(color, Offset(half, 0f), Offset(half, size.height), strokePx)
    }
    if (end) {
        val x = size.width - half
        drawLine(color, Offset(x, 0f), Offset(x, size.height), strokePx)
    }
}

/**
 * Solid docked HUD chrome panel with directional 1px hairline boundaries and zero drop shadow.
 */
@Composable
fun DockedSurface(
    modifier: Modifier = Modifier,
    color: Color = MiltonUiTokens.Surface2,
    borderTop: Boolean = false,
    borderBottom: Boolean = false,
    borderStart: Boolean = false,
    borderEnd: Boolean = false,
    content: @Composable () -> Unit
) {
    val hairline = MiltonUiTokens.Hairline
    Surface(
        modifier = modifier.hairlineBorders(
            color = hairline,
            top = borderTop,
            bottom = borderBottom,
            start = borderStart,
            end = borderEnd
        ),
        color = color,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        content = content
    )
}

/**
 * Compact floating readout/chip overlay with 1px hairline + subtle ink micro-lift (zero blur).
 */
@Composable
fun FloatingSurface(
    modifier: Modifier = Modifier,
    radius: Dp = MiltonUiTokens.RadiusOuter,
    content: @Composable () -> Unit
) {
    MiltonPopoverSurface(
        shape = RoundedCornerShape(radius),
        modifier = modifier,
        color = MiltonUiTokens.Surface1,
        borderColor = MiltonUiTokens.Hairline,
        elevation = 4.dp,
        content = content
    )
}

/**
 * Overlay surface (menus, popovers, dialogs, floating palettes):
 * crisp 1px hairline border + micro-lift shadow, strictly zero backdrop blur.
 */
@Composable
fun MiltonPopoverSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    color: Color = MiltonUiTokens.Surface1,
    borderColor: Color = MiltonUiTokens.Hairline,
    elevation: Dp = 6.dp,
    content: @Composable () -> Unit
) {
    val shadowTint = MiltonUiTokens.ShadowLiftColor
    val liftedModifier = if (elevation > 0.dp) {
        modifier.shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = shadowTint,
            spotColor = shadowTint
        )
    } else {
        modifier
    }
    Surface(
        modifier = liftedModifier,
        shape = shape,
        color = color,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, borderColor),
        content = content
    )
}
