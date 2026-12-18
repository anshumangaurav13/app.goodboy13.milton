package app.goodboy13.milton.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Single Source of Truth for Milton studio UI colors, surface hierarchy,
 * spacing grid, typography scale, corner radii, elevations, and shared chrome.
 */
private val LocalDarkStudio = staticCompositionLocalOf { false }

object MiltonUiTokens {
    // --- Surface Hierarchy ---
    val SurfaceDock @Composable get() = if (LocalDarkStudio.current) Color(0xF215171C) else Color(0xF6FFFFFF)
    val SurfaceWindow @Composable get() = if (LocalDarkStudio.current) Color(0xF7181A20) else Color(0xF9FFFFFF)
    val SurfacePopover @Composable get() = if (LocalDarkStudio.current) Color(0xFA1A1D24) else Color(0xFAFFFFFF)
    val SurfaceDialog @Composable get() = if (LocalDarkStudio.current) Color(0xFF1B1E25) else Color(0xFFFFFFFF)
    val SurfaceHeader @Composable get() = if (LocalDarkStudio.current) Color(0xFF20242D) else Color(0xFFF7F8FB)
    val SurfaceCard @Composable get() = if (LocalDarkStudio.current) Color(0xFF222630) else Color(0xFFF1F4F8)
    val SurfaceCardSelected @Composable get() = if (LocalDarkStudio.current) Color(0x2E3B669E) else Color(0xFFE4EDFF)
    val SurfaceControl @Composable get() = if (LocalDarkStudio.current) Color(0xFF262B36) else Color(0xFFF0F3F8)
    val SurfaceInset @Composable get() = if (LocalDarkStudio.current) Color(0xFF111318) else Color(0xFFE9EDF4)
    val SurfaceZenExit @Composable get() = if (LocalDarkStudio.current) Color(0xE015171C) else Color(0xEFFFFFFF)
    val SurfaceScrim @Composable get() = if (LocalDarkStudio.current) Color(0x880B0D12) else Color(0x660B0D12)

    // --- Borders & Dividers ---
    val BorderSubtle @Composable get() = if (LocalDarkStudio.current) Color(0x26FFFFFF) else Color(0x14233452)
    val BorderDefault @Composable get() = if (LocalDarkStudio.current) Color(0x38FFFFFF) else Color(0x24233452)
    val BorderStrong @Composable get() = if (LocalDarkStudio.current) Color(0x58FFFFFF) else Color(0x50233452)
    val BorderFocus @Composable get() = if (LocalDarkStudio.current) Color(0x9964B5F6) else Color(0x993466ED)
    val DividerSubtle @Composable get() = if (LocalDarkStudio.current) Color(0x24FFFFFF) else Color(0x23233452)

    // --- Text Hierarchy ---
    val TextPrimary @Composable get() = if (LocalDarkStudio.current) Color(0xFFF5F7FA) else Color(0xFF202633)
    val TextSecondary @Composable get() = if (LocalDarkStudio.current) Color(0xCCFFFFFF) else Color(0xFF394353)
    val TextMuted @Composable get() = if (LocalDarkStudio.current) Color(0x99FFFFFF) else Color(0xFF627083)
    val TextDisabled @Composable get() = if (LocalDarkStudio.current) Color(0x52FFFFFF) else Color(0xFF9EA7B5)

    // --- Semantic Accents ---
    val AccentPrimary @Composable get() = if (LocalDarkStudio.current) Color(0xFF64B5F6) else Color(0xFF285BE0)
    val AccentPrimarySoft @Composable get() = if (LocalDarkStudio.current) Color(0xFF90CAF9) else Color(0xFF1D51CC)
    val AccentPrimaryContainer @Composable get() = if (LocalDarkStudio.current) Color(0xFF243B5E) else Color(0xFFE3EDFF)
    val AccentCaution @Composable get() = if (LocalDarkStudio.current) Color(0xFFFFB74D) else Color(0xFF985200)
    val AccentCautionContainer @Composable get() = if (LocalDarkStudio.current) Color(0x33FFB74D) else Color(0x20F69720)
    val AccentSuccess @Composable get() = if (LocalDarkStudio.current) Color(0xFF66BB6A) else Color(0xFF18754B)
    val AccentSuccessContainer @Composable get() = if (LocalDarkStudio.current) Color(0xFF2E7D32) else Color(0xFFD9F5E6)
    val AccentDestructive @Composable get() = if (LocalDarkStudio.current) Color(0xFFEF6C6C) else Color(0xFFC73840)
    val AccentDestructiveContainer @Composable get() = if (LocalDarkStudio.current) Color(0x33E57373) else Color(0x18D63745)

    // --- Dual-Tone Canvas Overlay Contrast Strokes ---
    val OverlayDarkCasing = Color(0xCC0C0E12)
    val OverlayLightStroke = Color(0xF2FFFFFF)
    val OverlayHandleFill = Color(0xFFFFFFFF)
    val OverlayHandleStroke = Color(0xFF1976D2)
    val OverlayCutoutDark = Color(0xFF161920)

    // --- 4dp Spacing Scale ---
    val SpaceXxs = 2.dp
    val SpaceXs = 4.dp
    val SpaceSm = 8.dp
    val SpaceMd = 12.dp
    val SpaceLg = 16.dp
    val SpaceXl = 24.dp

    // --- Ergonomics & Sizing ---
    val TouchTargetMin = 48.dp
    val TouchTargetCompact = 40.dp
    val DockHeight = 50.dp
    val RailWidth = 60.dp
    val IconSm = 15.dp
    val IconMd = 18.dp
    val IconLg = 20.dp

    // --- Corner Radius Scale ---
    val RadiusDock = 17.dp
    val RadiusWindow = 19.dp
    val RadiusDialog = 14.dp
    val RadiusCard = 8.dp
    val RadiusControl = 10.dp
    val RadiusChip = 5.dp

    // --- Elevation Scale ---
    val ElevationDock = 7.dp
    val ElevationPopover = 10.dp
    val ElevationDialog = 24.dp

    // --- Legible Typography Scale ---
    val TypeTitle = 14.sp
    val TypeSection = 12.5.sp
    val TypeBody = 12.5.sp
    val TypeLabel = 12.sp
    val TypeCaption = 11.sp
}

private val MiltonTypography = Typography(
    titleMedium = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleSmall = TextStyle(
        fontSize = MiltonUiTokens.TypeTitle,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = MiltonUiTokens.TypeBody,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = MiltonUiTokens.TypeLabel,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontSize = MiltonUiTokens.TypeCaption,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun MiltonTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDarkStudio provides dark) {
        val scheme = if (dark) darkColorScheme() else lightColorScheme()
        MaterialTheme(
            colorScheme = scheme.copy(
                primary = MiltonUiTokens.AccentPrimary,
                primaryContainer = MiltonUiTokens.AccentPrimaryContainer,
                onPrimaryContainer = MiltonUiTokens.AccentPrimarySoft,
                background = MiltonUiTokens.SurfaceInset,
                onBackground = MiltonUiTokens.TextPrimary,
                surface = MiltonUiTokens.SurfaceDialog,
                onSurface = MiltonUiTokens.TextPrimary,
                surfaceVariant = MiltonUiTokens.SurfaceCard,
                onSurfaceVariant = MiltonUiTokens.TextSecondary,
                outline = MiltonUiTokens.BorderStrong,
                outlineVariant = MiltonUiTokens.BorderSubtle,
                error = MiltonUiTokens.AccentDestructive,
                surfaceTint = Color.Transparent
            ),
            typography = MiltonTypography,
            content = content
        )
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
        borderColor = MiltonUiTokens.BorderSubtle,
        elevation = MiltonUiTokens.ElevationDock,
        content = content
    )
}

/**
 * Shared studio surface for anchored popovers and floating utility cards.
 */
@Composable
fun MiltonPopoverSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    color: Color = MiltonUiTokens.SurfacePopover,
    borderColor: Color = MiltonUiTokens.BorderDefault,
    elevation: Dp = MiltonUiTokens.ElevationPopover,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.shadow(elevation = elevation, shape = shape),
        shape = shape,
        color = color,
        tonalElevation = 0.dp,
        border = BorderStroke(0.7.dp, borderColor),
        content = content
    )
}
