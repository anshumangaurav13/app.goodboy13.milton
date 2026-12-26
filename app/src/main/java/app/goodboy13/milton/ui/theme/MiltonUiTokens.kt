package app.goodboy13.milton.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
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
import androidx.compose.animation.core.CubicBezierEasing

/**
 * Single Source of Truth for Milton studio-instrument UI tokens:
 * - Warm off-white paper (light) / matte neutral charcoal (dark) neutral canvas chrome
 * - Purposeful functional color families (WCAG AA on both light & dark):
 *   - Geometry / Primary (Cobalt): spatial tools, size, tips, viewport locks, selection
 *   - Coverage (Amber): opacity, flow, multiply, pooling, liquify strength, caution
 *   - Surface (Teal): hardness, paper texture, wetness, stroke prediction
 *   - Dynamics (Plum): tilt, noise, skip, jitter, streamline
 *   - Signal status (Green success / Crimson destructive)
 * - Crisp tight corners with flat tonal & hairline hierarchy (zero drop shadows)
 * - Inter Tight variable font with tabular numeric figures
 * - M3 Standard utilitarian non-overshooting motion curves
 */
private val LocalDarkStudio = staticCompositionLocalOf { false }

object MiltonMotion {
    val StandardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    val DecelerateEasing = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f)
    val AccelerateEasing = CubicBezierEasing(0.3f, 0.0f, 1.0f, 1.0f)

    const val EnterDurationMs = 150
    const val ExitDurationMs = 95
    const val SpatialEnterMs = 180
    const val SpatialExitMs = 115
    const val MicroDurationMs = 110
}

@OptIn(ExperimentalTextApi::class)
private fun buildInterTightFamily(): FontFamily = FontFamily(
    Font(
        resId = R.font.inter_tight,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.inter_tight,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.inter_tight,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.inter_tight,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    ),
    Font(
        resId = R.font.inter_tight_italic,
        weight = FontWeight.Normal,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.inter_tight_italic,
        weight = FontWeight.Medium,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.inter_tight_italic,
        weight = FontWeight.SemiBold,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.inter_tight_italic,
        weight = FontWeight.Bold,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    )
)

object MiltonUiTokens {
    val FontFamily: FontFamily = buildInterTightFamily()
    const val TabularNums = "tnum"

    // --- Tonal Surface Hierarchy (Warm Drafting Paper / Matte Charcoal) ---
    val SurfaceDock @Composable get() = if (LocalDarkStudio.current) Color(0xF5171615) else Color(0xF7F7F6F2)
    val SurfaceWindow @Composable get() = if (LocalDarkStudio.current) Color(0xFA1A1917) else Color(0xFCF7F6F2)
    val SurfacePopover @Composable get() = if (LocalDarkStudio.current) Color(0xFC1C1B19) else Color(0xFEF7F6F2)
    val SurfaceDialog @Composable get() = if (LocalDarkStudio.current) Color(0xFF1A1917) else Color(0xFFF7F6F2)
    val SurfaceContainerLow @Composable get() = if (LocalDarkStudio.current) Color(0xFF201F1C) else Color(0xFFF1EFEA)
    val SurfaceCard @Composable get() = if (LocalDarkStudio.current) Color(0xFF242320) else Color(0xFFEBE8E2)
    val SurfaceCardSelected @Composable get() = if (LocalDarkStudio.current) Color(0xFF212B3A) else Color(0xFFE1EAF6)
    val SurfaceControl @Composable get() = if (LocalDarkStudio.current) Color(0xFF262521) else Color(0xFFEFEDE8)
    val SurfaceInset @Composable get() = if (LocalDarkStudio.current) Color(0xFF11100F) else Color(0xFFE2DFD8)
    val SurfaceScrim @Composable get() = if (LocalDarkStudio.current) Color(0x8A0C0B0A) else Color(0x66141311)

    // --- Hairlines: outline (interactive) vs outline-variant (recessive dividers) ---
    val BorderSubtle @Composable get() = if (LocalDarkStudio.current) Color(0x1FF0EEE9) else Color(0x1F171614)
    val BorderDefault @Composable get() = if (LocalDarkStudio.current) Color(0x38F0EEE9) else Color(0x33171614)
    val BorderStrong @Composable get() = if (LocalDarkStudio.current) Color(0x66F0EEE9) else Color(0x5C171614)
    val BorderFocus @Composable get() = AccentPrimary
    val DividerSubtle @Composable get() = if (LocalDarkStudio.current) Color(0x1FF0EEE9) else Color(0x1C171614)

    // --- Text Hierarchy (WCAG AA >= 4.5:1) ---
    val TextPrimary @Composable get() = if (LocalDarkStudio.current) Color(0xFFF0EEE9) else Color(0xFF171614)
    val TextSecondary @Composable get() = if (LocalDarkStudio.current) Color(0xFFC2BEB5) else Color(0xFF47443E)
    val TextMuted @Composable get() = if (LocalDarkStudio.current) Color(0xFF918D84) else Color(0xFF66625A)
    val TextDisabled @Composable get() = if (LocalDarkStudio.current) Color(0xFF5A5750) else Color(0xFFA8A39A)

    // --- Purposeful Functional Color Families (WCAG AA >= 5.5:1 on surfaces & inverted OnAccent) ---
    val OnAccent @Composable get() = if (LocalDarkStudio.current) Color(0xFF11100F) else Color(0xFFF7F6F2)

    // Geometry, spatial controls, size, tips, viewport locks, active selection
    val AccentPrimary @Composable get() = if (LocalDarkStudio.current) Color(0xFF6BA3F0) else Color(0xFF1D56A8)
    val AccentPrimarySoft @Composable get() = AccentPrimary
    val AccentPrimaryContainer @Composable get() = if (LocalDarkStudio.current) Color(0xFF1E2E45) else Color(0xFFDFEAF8)
    val SelectionFill @Composable get() = AccentPrimary
    val OnSelectionFill @Composable get() = OnAccent

    // Coverage, opacity, flow, multiply, pooling, strength, unsaved/caution
    val AccentCoverage @Composable get() = if (LocalDarkStudio.current) Color(0xFFE6A24C) else Color(0xFF995200)
    val AccentCaution @Composable get() = AccentCoverage
    val AccentCautionContainer @Composable get() = if (LocalDarkStudio.current) Color(0x2EE6A24C) else Color(0x1F995200)

    // Surface, hardness, paper texture, wetness, stroke prediction
    val AccentSurface @Composable get() = if (LocalDarkStudio.current) Color(0xFF57B8A9) else Color(0xFF17695E)

    // Dynamics, tilt, noise, skip, jitter, streamline
    val AccentDynamics @Composable get() = if (LocalDarkStudio.current) Color(0xFFB392D9) else Color(0xFF6A4B8A)

    // --- State Layers (on-surface translucent overlays) ---
    val StateLayerHover @Composable get() = TextPrimary.copy(alpha = 0.08f)
    val StateLayerPress @Composable get() = TextPrimary.copy(alpha = 0.12f)

    // --- Semantic Status Signals ---
    val AccentSuccess @Composable get() = if (LocalDarkStudio.current) Color(0xFF6BB587) else Color(0xFF1E6B42)
    val AccentSuccessContainer @Composable get() = if (LocalDarkStudio.current) Color(0x2E6BB587) else Color(0x1F1E6B42)
    val AccentDestructive @Composable get() = if (LocalDarkStudio.current) Color(0xFFE06C6C) else Color(0xFFB33232)
    val AccentDestructiveContainer @Composable get() = if (LocalDarkStudio.current) Color(0x2EE06C6C) else Color(0x1CB33232)

    // --- Dual-Tone Canvas Overlay Contrast Strokes ---
    val OverlayDarkCasing = Color(0xCC121110)
    val OverlayLightStroke = Color(0xF5F7F6F2)
    val OverlayHandleFill = Color(0xFFF7F6F2)
    val OverlayHandleStroke = Color(0xFF1D56A8)
    val OverlayCutoutDark = Color(0xFF171615)

    // --- 4dp Spacing Scale ---
    val SpaceXxs = 2.dp
    val SpaceXs = 4.dp
    val SpaceSm = 8.dp
    val SpaceMd = 12.dp
    val SpaceLg = 16.dp
    val SpaceXl = 24.dp

    // --- Ergonomics & Instrument Sizing ---
    val TouchTargetMin = 48.dp
    val TouchTargetCompact = 40.dp
    val DockHeight = 46.dp
    val RailWidth = 54.dp
    val IconSm = 15.dp
    val IconMd = 18.dp
    val IconLg = 20.dp

    // --- Crisp Corner Radius Scale (Sharp containers vs. pill toggles/thumbs) ---
    val RadiusDock = 6.dp
    val RadiusWindow = 6.dp
    val RadiusDialog = 8.dp
    val RadiusCard = 4.dp
    val RadiusControl = 4.dp
    val RadiusChip = 2.dp

    // --- Typography Scale ---
    val TypeHeadline = 15.sp
    val TypeTitle = 13.5.sp
    val TypeSection = 12.5.sp
    val TypeBody = 12.5.sp
    val TypeLabel = 12.sp
    val TypeCaption = 10.5.sp
    val TypeMicro = 10.sp
}

private val NoFontPadding = PlatformTextStyle(includeFontPadding = false)

private val MiltonTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeHeadline,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.22).sp,
        platformStyle = NoFontPadding
    ),
    titleMedium = TextStyle(
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeHeadline,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        platformStyle = NoFontPadding
    ),
    titleSmall = TextStyle(
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeTitle,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.14).sp,
        platformStyle = NoFontPadding
    ),
    bodyMedium = TextStyle(
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeBody,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.1).sp,
        lineHeight = 17.sp,
        platformStyle = NoFontPadding
    ),
    labelLarge = TextStyle(
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeLabel,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.06).sp,
        platformStyle = NoFontPadding
    ),
    labelMedium = TextStyle(
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeCaption,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = MiltonUiTokens.TabularNums,
        platformStyle = NoFontPadding
    ),
    labelSmall = TextStyle(
        fontFamily = MiltonUiTokens.FontFamily,
        fontSize = MiltonUiTokens.TypeMicro,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        platformStyle = NoFontPadding
    )
)

private val InstrumentRippleAlpha = RippleAlpha(
    draggedAlpha = 0.14f,
    focusedAlpha = 0.12f,
    hoveredAlpha = 0.08f,
    pressedAlpha = 0.12f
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
            background = MiltonUiTokens.SurfaceInset,
            onBackground = MiltonUiTokens.TextPrimary,
            surface = MiltonUiTokens.SurfaceDialog,
            onSurface = MiltonUiTokens.TextPrimary,
            surfaceVariant = MiltonUiTokens.SurfaceCard,
            onSurfaceVariant = MiltonUiTokens.TextSecondary,
            surfaceContainerLowest = MiltonUiTokens.SurfaceInset,
            surfaceContainerLow = MiltonUiTokens.SurfaceContainerLow,
            surfaceContainer = MiltonUiTokens.SurfaceCard,
            surfaceContainerHigh = MiltonUiTokens.SurfaceControl,
            surfaceContainerHighest = MiltonUiTokens.SurfaceCardSelected,
            outline = MiltonUiTokens.BorderDefault,
            outlineVariant = MiltonUiTokens.BorderSubtle,
            scrim = MiltonUiTokens.SurfaceScrim,
            error = MiltonUiTokens.AccentDestructive,
            onError = MiltonUiTokens.OnSelectionFill,
            surfaceTint = Color.Transparent
        )
        val rippleConfig = RippleConfiguration(color = ink, rippleAlpha = InstrumentRippleAlpha)
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MiltonTypography
        ) {
            CompositionLocalProvider(
                LocalRippleConfiguration provides rippleConfig,
                content = content
            )
        }
    }
}

@Composable
fun FloatingSurface(
    modifier: Modifier = Modifier,
    radius: Dp = MiltonUiTokens.RadiusDock,
    content: @Composable () -> Unit
) {
    MiltonPopoverSurface(
        shape = RoundedCornerShape(radius),
        modifier = modifier,
        color = MiltonUiTokens.SurfaceDock,
        borderColor = MiltonUiTokens.BorderDefault,
        elevation = 0.dp,
        content = content
    )
}

/**
 * Flat studio-instrument surface defined by stepped tonal luminance and crisp hairlines.
 */
@Composable
fun MiltonPopoverSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    color: Color = MiltonUiTokens.SurfacePopover,
    borderColor: Color = MiltonUiTokens.BorderDefault,
    elevation: Dp = 0.dp,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = color,
        tonalElevation = 0.dp,
        shadowElevation = elevation,
        border = BorderStroke(1.dp, borderColor),
        content = content
    )
}
