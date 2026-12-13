package app.goodboy13.milton.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Single Source of Truth for Milton studio UI colors, surface hierarchy,
 * spacing grid, typography scale, corner radii, elevations, and shared chrome.
 */
object MiltonUiTokens {
    // --- Surface Hierarchy (Neutral Studio Charcoal) ---
    val SurfaceDock = Color(0xF215171C)
    val SurfaceWindow = Color(0xF7181A20)
    val SurfacePopover = Color(0xFA1A1D24)
    val SurfaceDialog = Color(0xFF1B1E25)
    val SurfaceHeader = Color(0xFF20242D)
    val SurfaceCard = Color(0xFF222630)
    val SurfaceCardSelected = Color(0x2E3B669E)
    val SurfaceControl = Color(0xFF262B36)
    val SurfaceInset = Color(0xFF111318)
    val SurfaceZenExit = Color(0xE015171C)
    val SurfaceScrim = Color(0x880B0D12)

    // --- Borders & Dividers ---
    val BorderSubtle = Color(0x26FFFFFF)
    val BorderDefault = Color(0x38FFFFFF)
    val BorderStrong = Color(0x58FFFFFF)
    val BorderFocus = Color(0x9964B5F6)
    val DividerSubtle = Color(0x24FFFFFF)

    // --- Text Hierarchy (WCAG AA compliant on SurfaceDock / SurfaceControl) ---
    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xCCFFFFFF)
    val TextMuted = Color(0x99FFFFFF)
    val TextDisabled = Color(0x52FFFFFF)

    // --- Semantic Accents ---
    val AccentPrimary = Color(0xFF64B5F6)
    val AccentPrimarySoft = Color(0xFF90CAF9)
    val AccentPrimaryContainer = Color(0xFF243B5E)
    val AccentCaution = Color(0xFFFFB74D)
    val AccentCautionContainer = Color(0x33FFB74D)
    val AccentSuccess = Color(0xFF66BB6A)
    val AccentSuccessContainer = Color(0xFF2E7D32)
    val AccentDestructive = Color(0xFFEF6C6C)
    val AccentDestructiveContainer = Color(0x33E57373)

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
    val DockHeight = 40.dp
    val RailWidth = 52.dp
    val IconSm = 15.dp
    val IconMd = 18.dp
    val IconLg = 20.dp

    // --- Corner Radius Scale ---
    val RadiusDock = 12.dp
    val RadiusWindow = 12.dp
    val RadiusDialog = 14.dp
    val RadiusCard = 8.dp
    val RadiusControl = 6.dp
    val RadiusChip = 5.dp

    // --- Elevation Scale ---
    val ElevationDock = 10.dp
    val ElevationPopover = 16.dp
    val ElevationDialog = 24.dp

    // --- Legible Typography Scale ---
    val TypeTitle = 14.sp
    val TypeSection = 12.5.sp
    val TypeBody = 12.5.sp
    val TypeLabel = 12.sp
    val TypeCaption = 11.sp
}

private val MiltonDarkColorScheme = darkColorScheme(
    primary = MiltonUiTokens.AccentPrimary,
    onPrimary = Color(0xFF0B111A),
    primaryContainer = MiltonUiTokens.AccentPrimaryContainer,
    onPrimaryContainer = MiltonUiTokens.AccentPrimarySoft,
    secondary = MiltonUiTokens.AccentCaution,
    onSecondary = Color(0xFF171108),
    background = Color(0xFF121418),
    onBackground = MiltonUiTokens.TextPrimary,
    surface = MiltonUiTokens.SurfaceDialog,
    onSurface = MiltonUiTokens.TextPrimary,
    surfaceVariant = MiltonUiTokens.SurfaceCard,
    onSurfaceVariant = MiltonUiTokens.TextSecondary,
    outline = MiltonUiTokens.BorderDefault,
    outlineVariant = MiltonUiTokens.BorderSubtle,
    error = MiltonUiTokens.AccentDestructive,
    onError = Color(0xFF1C0909),
    surfaceTint = Color.Transparent
)

private val MiltonTypography = Typography(
    titleMedium = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = MiltonUiTokens.TextPrimary
    ),
    titleSmall = TextStyle(
        fontSize = MiltonUiTokens.TypeTitle,
        fontWeight = FontWeight.SemiBold,
        color = MiltonUiTokens.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = MiltonUiTokens.TypeBody,
        fontWeight = FontWeight.Normal,
        color = MiltonUiTokens.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = MiltonUiTokens.TypeLabel,
        fontWeight = FontWeight.Medium,
        color = MiltonUiTokens.TextPrimary
    ),
    labelSmall = TextStyle(
        fontSize = MiltonUiTokens.TypeCaption,
        fontWeight = FontWeight.Medium,
        color = MiltonUiTokens.TextMuted
    )
)

/**
 * Root Material 3 dark theme for Milton studio chrome so surfaceTint, ripples,
 * dialogs, and text defaults remain consistent over any canvas paper color.
 */
@Composable
fun MiltonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MiltonDarkColorScheme,
        typography = MiltonTypography,
        content = content
    )
}

enum class DockedCorner {
    TOP_LEFT,
    TOP_RIGHT,
    LEFT_CENTER
}

/**
 * Shared studio surface for screen-docked bars and rails.
 */
@Composable
fun MiltonDockedSurface(
    corner: DockedCorner,
    shape: Shape,
    modifier: Modifier = Modifier,
    radius: Dp = MiltonUiTokens.RadiusDock,
    color: Color = MiltonUiTokens.SurfaceDock,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier
            .shadow(elevation = MiltonUiTokens.ElevationDock, shape = shape)
            .clip(shape)
            .dockedEdgeBorder(corner = corner, radius = radius),
        shape = shape,
        color = color,
        tonalElevation = 0.dp,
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
        border = BorderStroke(1.dp, borderColor),
        content = content
    )
}

/**
 * Draws a crisp hairline border only on the exposed inner edges of screen-docked chrome
 * (skipping edges flush against device screen boundaries).
 */
fun Modifier.dockedEdgeBorder(
    corner: DockedCorner,
    radius: Dp = MiltonUiTokens.RadiusDock,
    color: Color = MiltonUiTokens.BorderDefault,
    strokeWidth: Dp = 1.dp
): Modifier = this.drawBehind {
    val sw = strokeWidth.toPx()
    val r = radius.toPx()
    val w = size.width
    val h = size.height
    val path = Path().apply {
        when (corner) {
            DockedCorner.TOP_LEFT -> {
                moveTo(w - sw / 2f, 0f)
                lineTo(w - sw / 2f, h - r)
                arcTo(
                    rect = Rect(w - 2f * r + sw / 2f, h - 2f * r + sw / 2f, w - sw / 2f, h - sw / 2f),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(0f, h - sw / 2f)
            }
            DockedCorner.TOP_RIGHT -> {
                moveTo(sw / 2f, 0f)
                lineTo(sw / 2f, h - r)
                arcTo(
                    rect = Rect(sw / 2f, h - 2f * r + sw / 2f, 2f * r - sw / 2f, h - sw / 2f),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false
                )
                lineTo(w, h - sw / 2f)
            }
            DockedCorner.LEFT_CENTER -> {
                moveTo(0f, sw / 2f)
                lineTo(w - r, sw / 2f)
                arcTo(
                    rect = Rect(w - 2f * r + sw / 2f, sw / 2f, w - sw / 2f, 2f * r - sw / 2f),
                    startAngleDegrees = 270f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(w - sw / 2f, h - r)
                arcTo(
                    rect = Rect(w - 2f * r + sw / 2f, h - 2f * r + sw / 2f, w - sw / 2f, h - sw / 2f),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(0f, h - sw / 2f)
            }
        }
    }
    drawPath(path = path, color = color, style = Stroke(width = sw))
}
