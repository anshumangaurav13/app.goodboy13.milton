package app.goodboy13.milton.ui.topbar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.goodboy13.milton.core.storage.SavedProjectSummary
import app.goodboy13.milton.ui.StudioSettings
import app.goodboy13.milton.ui.components.HoldToSweepButton
import app.goodboy13.milton.ui.components.HoverKeycap
import app.goodboy13.milton.ui.components.InstrumentToggleSwitch
import app.goodboy13.milton.ui.components.MonoEmptyState
import app.goodboy13.milton.ui.components.SectionMicroLabel
import app.goodboy13.milton.ui.components.ValueDragControl
import app.goodboy13.milton.ui.components.detentClickable
import app.goodboy13.milton.ui.components.detentPress
import app.goodboy13.milton.ui.components.rememberReducedMotion
import app.goodboy13.milton.ui.components.thinAutoHideScrollbar
import app.goodboy13.milton.ui.components.tonalWellInput
import app.goodboy13.milton.ui.theme.MiltonPopoverSurface
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class LeftBarSubmenu {
    NONE,
    EXPORT,
    SAVED_PROJECTS
}

/**
 * Left-side document header cluster hosted inside the full-width docked top chrome bar.
 */
@Composable
fun TabletTopLeftBar(
    studio: StudioSettings,
    documentTitle: String,
    hasUnsavedChanges: Boolean = false,
    isSaving: Boolean = false,
    onTitleChange: (String) -> Unit,
    onNewProjectClick: () -> Unit,
    onManualSave: () -> Unit,
    savedProjects: List<SavedProjectSummary>,
    totalSavedProjectsSize: String,
    currentProjectDiskSize: String,
    appRamUsageMb: Int,
    onLoadProject: (String) -> Unit,
    onDeleteSavedProject: (String) -> Unit,
    onMenuOpened: () -> Unit,
    onExportMilton: () -> Unit,
    onExportPng: () -> Unit,
    onExportJpg: () -> Unit,
    onImportMilton: () -> Unit,
    onImportImage: () -> Unit = {},
    hasReferenceImages: Boolean = false,
    onAddReferenceImage: () -> Unit = {},
    onClearReferenceImages: () -> Unit = {},
    stabilizer: Float,
    onStabilizerChange: (Float) -> Unit,
    isStrokePredictionEnabled: Boolean = false,
    onToggleStrokePrediction: () -> Unit = {},
    onToggleTimelapse: (Boolean) -> Unit = {},
    onResetView: () -> Unit = {},
    onShowKeyboardShortcuts: () -> Unit = {},
    onTextInputActiveChanged: (String, Boolean) -> Unit = { _, _ -> }
) {
    var isMenuExpanded by remember { mutableStateOf(false) }
    var activeSubmenu by remember { mutableStateOf(LeftBarSubmenu.NONE) }
    var isEditingTitle by remember { mutableStateOf(false) }
    var tempTitle by remember(documentTitle) { mutableStateOf(documentTitle) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val popupOffsetYPx = with(density) { (MiltonUiTokens.DockHeight + 1.dp).roundToPx() }
    val reducedMotion = rememberReducedMotion()
    val savePulse by if (isSaving && !reducedMotion) {
        rememberInfiniteTransition(label = "SavePulse").animateFloat(
            initialValue = 1f,
            targetValue = 0.62f,
            animationSpec = infiniteRepeatable(
                animation = tween(450),
                repeatMode = RepeatMode.Reverse
            ),
            label = "SavePulseAlpha"
        )
    } else {
        remember(isSaving) { mutableStateOf(if (isSaving) 0.72f else 1f) }
    }

    DisposableEffect(Unit) {
        onDispose {
            onTextInputActiveChanged("title", false)
        }
    }

    LaunchedEffect(isEditingTitle) {
        onTextInputActiveChanged("title", isEditingTitle)
        if (isEditingTitle) {
            focusRequester.requestFocus()
        } else {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    Row(
        modifier = Modifier.height(MiltonUiTokens.TouchTargetMin),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MiltonUiTokens.PadContainer)
    ) {
        // Document & Studio Menu Trigger
        Box {
            Box(
                modifier = Modifier
                    .size(MiltonUiTokens.TouchTargetMin)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                    .background(if (isMenuExpanded) MiltonUiTokens.SelectionFill else Color.Transparent)
                    .detentClickable {
                        if (!isMenuExpanded) {
                            onMenuOpened()
                        } else {
                            activeSubmenu = LeftBarSubmenu.NONE
                        }
                        isMenuExpanded = !isMenuExpanded
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "Document & Studio Menu",
                    tint = if (isMenuExpanded) MiltonUiTokens.OnSelectionFill else MiltonUiTokens.TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }

            if (isMenuExpanded) {
                Popup(
                    alignment = Alignment.TopStart,
                    offset = IntOffset(0, popupOffsetYPx),
                    properties = PopupProperties(focusable = true),
                    onDismissRequest = {
                        isMenuExpanded = false
                        activeSubmenu = LeftBarSubmenu.NONE
                    }
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        val menuScroll = rememberScrollState()
                        MiltonPopoverSurface(
                            shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter),
                            modifier = Modifier.width(248.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 500.dp)
                                    .thinAutoHideScrollbar(menuScroll)
                                    .verticalScroll(menuScroll)
                                    .padding(MiltonUiTokens.PadContainer)
                            ) {
                                MenuSectionHeader("File & Project")

                                CompactMenuItem(
                                    icon = Icons.Default.Add,
                                    iconTint = MiltonUiTokens.AccentPrimaryText,
                                    text = "New Project",
                                    onClick = {
                                        isMenuExpanded = false
                                        activeSubmenu = LeftBarSubmenu.NONE
                                        onNewProjectClick()
                                    }
                                )
                                CompactMenuItem(
                                    icon = Icons.Default.Save,
                                    iconTint = MiltonUiTokens.AccentSuccess,
                                    text = if (isSaving) "Saving…" else "Save to Library",
                                    shortcut = "Ctrl+S",
                                    modifier = Modifier.graphicsLayer { alpha = savePulse },
                                    onClick = {
                                        isMenuExpanded = false
                                        activeSubmenu = LeftBarSubmenu.NONE
                                        onManualSave()
                                    }
                                )
                                CompactMenuItem(
                                    icon = Icons.Default.Folder,
                                    iconTint = if (activeSubmenu == LeftBarSubmenu.SAVED_PROJECTS) MiltonUiTokens.AccentPrimaryText else MiltonUiTokens.TextSecondary,
                                    text = "Saved Projects",
                                    hasSubmenu = true,
                                    isSubmenuOpen = activeSubmenu == LeftBarSubmenu.SAVED_PROJECTS,
                                    onClick = {
                                        activeSubmenu = if (activeSubmenu == LeftBarSubmenu.SAVED_PROJECTS) {
                                            LeftBarSubmenu.NONE
                                        } else {
                                            onMenuOpened()
                                            LeftBarSubmenu.SAVED_PROJECTS
                                        }
                                    }
                                )
                                CompactMenuItem(
                                    icon = Icons.Default.Share,
                                    iconTint = if (activeSubmenu == LeftBarSubmenu.EXPORT) MiltonUiTokens.AccentPrimaryText else MiltonUiTokens.TextSecondary,
                                    text = "Export Artwork",
                                    hasSubmenu = true,
                                    isSubmenuOpen = activeSubmenu == LeftBarSubmenu.EXPORT,
                                    onClick = {
                                        activeSubmenu = if (activeSubmenu == LeftBarSubmenu.EXPORT) {
                                            LeftBarSubmenu.NONE
                                        } else {
                                            LeftBarSubmenu.EXPORT
                                        }
                                    }
                                )
                                CompactMenuItem(
                                    icon = Icons.Default.FolderOpen,
                                    iconTint = MiltonUiTokens.TextSecondary,
                                    text = "Import .milton",
                                    onClick = {
                                        isMenuExpanded = false
                                        activeSubmenu = LeftBarSubmenu.NONE
                                        onImportMilton()
                                    }
                                )
                                CompactMenuItem(
                                    icon = Icons.Default.Image,
                                    iconTint = MiltonUiTokens.TextSecondary,
                                    text = "Import Tracing Layer",
                                    onClick = {
                                        isMenuExpanded = false
                                        activeSubmenu = LeftBarSubmenu.NONE
                                        onImportImage()
                                    }
                                )

                                HorizontalDivider(
                                    color = MiltonUiTokens.Hairline,
                                    thickness = 1.dp,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )

                                MenuSectionHeader("Canvas & Studio")

                                ValueDragControl(
                                    label = "Stabilizer",
                                    value = stabilizer * 100f,
                                    onValueChange = { onStabilizerChange(it / 100f) },
                                    valueRange = 0f..100f,
                                    unit = "%",
                                    displayDecimals = 0,
                                    fillColor = MiltonUiTokens.AccentDynamics,
                                    height = MiltonUiTokens.TouchTargetMin,
                                    onTextInputActiveChanged = { onTextInputActiveChanged("stabilizer", it) }
                                )
                                CompactMenuItem(
                                    icon = Icons.Default.Timeline,
                                    iconTint = if (isStrokePredictionEnabled) MiltonUiTokens.AccentSurface else MiltonUiTokens.TextSecondary,
                                    text = "Stroke Prediction",
                                    toggleValue = isStrokePredictionEnabled,
                                    toggleColor = MiltonUiTokens.AccentSurface,
                                    onClick = onToggleStrokePrediction
                                )

                                val options = studio.current
                                CompactMenuItem(
                                    icon = Icons.Default.DarkMode,
                                    iconTint = MiltonUiTokens.TextSecondary,
                                    text = "Dark theme",
                                    toggleValue = options.dark,
                                    onClick = { studio.update(options.copy(dark = !options.dark)) }
                                )
                                CompactMenuItem(
                                    icon = Icons.Default.VisibilityOff,
                                    iconTint = MiltonUiTokens.TextSecondary,
                                    text = "Hide while drawing",
                                    toggleValue = options.autoHide,
                                    onClick = { studio.update(options.copy(autoHide = !options.autoHide)) }
                                )
                                CompactMenuItem(
                                    icon = Icons.Default.Palette,
                                    iconTint = MiltonUiTokens.TextSecondary,
                                    text = "Recent colors on rail",
                                    toggleValue = options.showRailColors,
                                    onClick = { studio.update(options.copy(showRailColors = !options.showRailColors)) }
                                )
                                CompactMenuItem(
                                    icon = Icons.Outlined.Map,
                                    iconTint = MiltonUiTokens.TextSecondary,
                                    text = "Navigator map",
                                    toggleValue = options.showNavigator,
                                    onClick = { studio.update(options.copy(showNavigator = !options.showNavigator)) }
                                )
                                CompactMenuItem(
                                    icon = Icons.Default.AddPhotoAlternate,
                                    iconTint = MiltonUiTokens.TextSecondary,
                                    text = "Add Reference Board",
                                    onClick = {
                                        isMenuExpanded = false
                                        activeSubmenu = LeftBarSubmenu.NONE
                                        onAddReferenceImage()
                                    }
                                )
                                if (hasReferenceImages) {
                                    Box(modifier = Modifier.padding(vertical = 2.dp)) {
                                        HoldToSweepButton(
                                            idleLabel = "Clear References",
                                            holdingLabel = "Clearing…",
                                            height = 38.dp,
                                            horizontalPadding = 8.dp,
                                            leadingIcon = { tint ->
                                                Icon(Icons.Default.DeleteOutline, null, tint = tint, modifier = Modifier.size(15.dp))
                                            },
                                            onConfirm = {
                                                isMenuExpanded = false
                                                activeSubmenu = LeftBarSubmenu.NONE
                                                onClearReferenceImages()
                                            }
                                        )
                                    }
                                }
                                CompactMenuItem(
                                    icon = Icons.Default.CenterFocusStrong,
                                    iconTint = MiltonUiTokens.TextSecondary,
                                    text = "Reset View",
                                    shortcut = "Ctrl+0",
                                    onClick = {
                                        isMenuExpanded = false
                                        activeSubmenu = LeftBarSubmenu.NONE
                                        onResetView()
                                    }
                                )
                                CompactMenuItem(
                                    icon = Icons.Outlined.Videocam,
                                    iconTint = if (options.timelapseEnabled) MiltonUiTokens.AccentDestructive else MiltonUiTokens.TextSecondary,
                                    text = "Timelapse",
                                    toggleValue = options.timelapseEnabled,
                                    toggleColor = MiltonUiTokens.AccentPrimary,
                                    onClick = {
                                        val next = !options.timelapseEnabled
                                        studio.update(options.copy(timelapseEnabled = next))
                                        onToggleTimelapse(next)
                                    }
                                )
                                CompactMenuItem(
                                    icon = Icons.Default.Keyboard,
                                    iconTint = MiltonUiTokens.TextSecondary,
                                    text = "Shortcuts & Gestures",
                                    onClick = {
                                        isMenuExpanded = false
                                        activeSubmenu = LeftBarSubmenu.NONE
                                        onShowKeyboardShortcuts()
                                    }
                                )

                                HorizontalDivider(
                                    color = MiltonUiTokens.Hairline,
                                    thickness = 1.dp,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "RAM $appRamUsageMb MB",
                                        fontFamily = MiltonUiTokens.MonoFontFamily,
                                        fontSize = MiltonUiTokens.TypeMicro,
                                        color = MiltonUiTokens.TextMuted,
                                        fontWeight = FontWeight.Medium,
                                        style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                                    )
                                    Text(
                                        text = "DISK $currentProjectDiskSize",
                                        fontFamily = MiltonUiTokens.MonoFontFamily,
                                        fontSize = MiltonUiTokens.TypeMicro,
                                        color = MiltonUiTokens.TextMuted,
                                        fontWeight = FontWeight.Medium,
                                        style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                                    )
                                }
                            }
                        }

                        when (activeSubmenu) {
                            LeftBarSubmenu.EXPORT -> {
                                MiltonPopoverSurface(
                                    shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter),
                                    modifier = Modifier.width(184.dp)
                                ) {
                                    Column(modifier = Modifier.padding(MiltonUiTokens.PadContainer)) {
                                        MenuSectionHeader("Export")
                                        CompactMenuItem(
                                            icon = Icons.Default.Image,
                                            iconTint = MiltonUiTokens.TextSecondary,
                                            text = "PNG Image",
                                            onClick = {
                                                isMenuExpanded = false
                                                activeSubmenu = LeftBarSubmenu.NONE
                                                onExportPng()
                                            }
                                        )
                                        CompactMenuItem(
                                            icon = Icons.Default.Photo,
                                            iconTint = MiltonUiTokens.TextSecondary,
                                            text = "JPG Image",
                                            onClick = {
                                                isMenuExpanded = false
                                                activeSubmenu = LeftBarSubmenu.NONE
                                                onExportJpg()
                                            }
                                        )
                                        CompactMenuItem(
                                            icon = Icons.Default.UploadFile,
                                            iconTint = MiltonUiTokens.TextSecondary,
                                            text = ".milton Project",
                                            onClick = {
                                                isMenuExpanded = false
                                                activeSubmenu = LeftBarSubmenu.NONE
                                                onExportMilton()
                                            }
                                        )
                                    }
                                }
                            }
                            LeftBarSubmenu.SAVED_PROJECTS -> {
                                val projScroll = rememberScrollState()
                                MiltonPopoverSurface(
                                    shape = RoundedCornerShape(MiltonUiTokens.RadiusOuter),
                                    modifier = Modifier.widthIn(min = 250.dp, max = 286.dp)
                                ) {
                                    Column(modifier = Modifier.padding(MiltonUiTokens.PadContainer)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Saved Projects",
                                                fontFamily = MiltonUiTokens.HeadingFontFamily,
                                                fontSize = MiltonUiTokens.TypeTitle,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MiltonUiTokens.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                                                    .background(MiltonUiTokens.Surface3)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = totalSavedProjectsSize,
                                                    fontFamily = MiltonUiTokens.MonoFontFamily,
                                                    fontSize = MiltonUiTokens.TypeMicro,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MiltonUiTokens.TextSecondary,
                                                    style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                                                )
                                            }
                                        }

                                        HorizontalDivider(
                                            color = MiltonUiTokens.Hairline,
                                            thickness = 1.dp,
                                            modifier = Modifier.padding(vertical = 4.dp)
                                        )

                                        if (savedProjects.isEmpty()) {
                                            MonoEmptyState(telemetry = "NO PROJECTS // 0 RECORDS")
                                        } else {
                                            Column(
                                                modifier = Modifier
                                                    .heightIn(max = 300.dp)
                                                    .thinAutoHideScrollbar(projScroll)
                                                    .verticalScroll(projScroll)
                                            ) {
                                                savedProjects.forEachIndexed { idx, proj ->
                                                    SavedProjectItemRow(
                                                        project = proj,
                                                        zebraBand = idx % 2 == 1,
                                                        onLoad = {
                                                            isMenuExpanded = false
                                                            activeSubmenu = LeftBarSubmenu.NONE
                                                            onLoadProject(proj.id)
                                                        },
                                                        onDeleteConfirmed = {
                                                            onDeleteSavedProject(proj.id)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            LeftBarSubmenu.NONE -> {}
                        }
                    }
                }
            }
        }

        VerticalDivider(
            color = MiltonUiTokens.Hairline,
            thickness = 1.dp,
            modifier = Modifier.height(22.dp)
        )

        // Inline Document Title + Unsaved Ochre Dot
        if (!isEditingTitle) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = MiltonUiTokens.TouchTargetMin)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                    .detentClickable {
                        tempTitle = documentTitle
                        isEditingTitle = true
                    }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = documentTitle,
                    fontFamily = MiltonUiTokens.HeadingFontFamily,
                    color = MiltonUiTokens.TextPrimary,
                    fontSize = MiltonUiTokens.TypeTitle,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.15).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 220.dp)
                )
                if (hasUnsavedChanges) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MiltonUiTokens.AccentCaution)
                    )
                }
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Rename Document",
                    tint = MiltonUiTokens.TextMuted,
                    modifier = Modifier.size(12.dp)
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BasicTextField(
                    value = tempTitle,
                    onValueChange = { tempTitle = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = MiltonUiTokens.HeadingFontFamily,
                        color = MiltonUiTokens.TextPrimary,
                        fontSize = MiltonUiTokens.TypeTitle,
                        fontWeight = FontWeight.SemiBold
                    ),
                    cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            val cleaned = tempTitle.trim()
                            if (cleaned.isNotEmpty()) onTitleChange(cleaned)
                            isEditingTitle = false
                        }
                    ),
                    modifier = Modifier
                        .widthIn(min = 120.dp, max = 210.dp)
                        .height(36.dp)
                        .tonalWellInput(focused = true)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .focusRequester(focusRequester)
                )

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                        .background(MiltonUiTokens.Surface3)
                        .detentClickable {
                            val cleaned = tempTitle.trim()
                            if (cleaned.isNotEmpty()) onTitleChange(cleaned)
                            isEditingTitle = false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Save Title",
                        tint = MiltonUiTokens.AccentSuccess,
                        modifier = Modifier.size(17.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                        .background(MiltonUiTokens.Surface3)
                        .detentClickable {
                            tempTitle = documentTitle
                            isEditingTitle = false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cancel Rename",
                        tint = MiltonUiTokens.AccentDestructive,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuSectionHeader(title: String) {
    SectionMicroLabel(
        text = title,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

@Composable
private fun CompactMenuItem(
    icon: ImageVector,
    iconTint: Color,
    text: String,
    shortcut: String? = null,
    hasSubmenu: Boolean = false,
    isSubmenuOpen: Boolean = false,
    toggleValue: Boolean? = null,
    toggleColor: Color = MiltonUiTokens.AccentPrimary,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val bg = when {
        isSubmenuOpen -> MiltonUiTokens.SurfaceCardSelected
        hovered || pressed -> MiltonUiTokens.Surface3
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 40.dp)
            .detentPress(pressed)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(bg)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            fontFamily = MiltonUiTokens.FontFamily,
            fontSize = MiltonUiTokens.TypeLabel,
            fontWeight = if (isSubmenuOpen) FontWeight.SemiBold else FontWeight.Medium,
            color = MiltonUiTokens.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (shortcut != null) {
            HoverKeycap(keys = shortcut, visible = hovered)
        }
        if (toggleValue != null) {
            InstrumentToggleSwitch(checked = toggleValue, activeColor = toggleColor)
        } else if (hasSubmenu) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = if (isSubmenuOpen) MiltonUiTokens.AccentPrimaryText else MiltonUiTokens.TextMuted,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun SavedProjectItemRow(
    project: SavedProjectSummary,
    zebraBand: Boolean,
    onLoad: () -> Unit,
    onDeleteConfirmed: () -> Unit
) {
    var confirmSweepOpen by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val timeStr = remember(project.modifiedAt) {
        dateFormat.format(Date(project.modifiedAt))
    }
    val sizeStr = remember(project.sizeOnDiskBytes) {
        val bytes = project.sizeOnDiskBytes
        when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
            else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        }
    }

    val rowBg = if (zebraBand) MiltonUiTokens.Surface2 else Color.Transparent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
            .background(rowBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = MiltonUiTokens.TouchTargetMin)
                .clickable { onLoad() }
                .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.title,
                    fontFamily = MiltonUiTokens.FontFamily,
                    fontSize = MiltonUiTokens.TypeLabel,
                    fontWeight = FontWeight.SemiBold,
                    color = MiltonUiTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$timeStr · ${project.layerCount}L · $sizeStr",
                    fontFamily = MiltonUiTokens.MonoFontFamily,
                    fontSize = MiltonUiTokens.TypeMicro,
                    color = MiltonUiTokens.TextMuted,
                    style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(MiltonUiTokens.RadiusInner))
                    .background(if (confirmSweepOpen) MiltonUiTokens.AccentDestructiveContainer else Color.Transparent)
                    .detentClickable { confirmSweepOpen = !confirmSweepOpen },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (confirmSweepOpen) Icons.Default.Close else Icons.Default.DeleteOutline,
                    contentDescription = if (confirmSweepOpen) "Cancel delete" else "Delete ${project.title}",
                    tint = if (confirmSweepOpen) MiltonUiTokens.AccentDestructive else MiltonUiTokens.TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        AnimatedVisibility(visible = confirmSweepOpen) {
            Box(modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp)) {
                HoldToSweepButton(
                    idleLabel = "Hold to delete",
                    holdingLabel = "Deleting…",
                    height = 36.dp,
                    horizontalPadding = 8.dp,
                    leadingIcon = { tint ->
                        Icon(Icons.Default.DeleteOutline, null, tint = tint, modifier = Modifier.size(15.dp))
                    },
                    onConfirm = {
                        confirmSweepOpen = false
                        onDeleteConfirmed()
                    }
                )
            }
        }
    }
}
