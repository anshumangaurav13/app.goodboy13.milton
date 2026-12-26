package app.goodboy13.milton.ui.topbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.goodboy13.milton.core.storage.SavedProjectSummary
import app.goodboy13.milton.ui.components.InstrumentToggleSwitch
import app.goodboy13.milton.ui.components.SectionMicroLabel
import app.goodboy13.milton.ui.theme.FloatingSurface
import app.goodboy13.milton.ui.StudioSettings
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
 * Floating document header bar containing organized File/Studio menu and inline title editor.
 */
@Composable
fun TabletTopLeftBar(
    studio: StudioSettings,
    documentTitle: String,
    hasUnsavedChanges: Boolean = false,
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
    isStrokePredictionEnabled: Boolean = false,
    onToggleStrokePrediction: () -> Unit = {},
    onToggleTimelapse: (Boolean) -> Unit = {},
    onResetView: () -> Unit = {},
    onShowKeyboardShortcuts: () -> Unit = {},
    onIsEditingTitleChange: (Boolean) -> Unit = {}
) {
    var isMenuExpanded by remember { mutableStateOf(false) }
    var activeSubmenu by remember { mutableStateOf(LeftBarSubmenu.NONE) }
    var isEditingTitle by remember { mutableStateOf(false) }
    var tempTitle by remember(documentTitle) { mutableStateOf(documentTitle) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val popupOffsetYPx = with(density) { (MiltonUiTokens.DockHeight + 4.dp).roundToPx() }

    DisposableEffect(Unit) {
        onDispose {
            onIsEditingTitleChange(false)
        }
    }

    LaunchedEffect(isEditingTitle) {
        onIsEditingTitleChange(isEditingTitle)
        if (isEditingTitle) {
            focusRequester.requestFocus()
        } else {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    FloatingSurface {
        Row(
            modifier = Modifier
                .height(MiltonUiTokens.DockHeight)
                .padding(horizontal = MiltonUiTokens.SpaceXs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MiltonUiTokens.SpaceXs)
        ) {
            // Document & Studio Menu Trigger
            Box {
                IconButton(
                    onClick = {
                        if (!isMenuExpanded) {
                            onMenuOpened()
                        } else {
                            activeSubmenu = LeftBarSubmenu.NONE
                        }
                        isMenuExpanded = !isMenuExpanded
                    },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
                        .background(if (isMenuExpanded) MiltonUiTokens.SelectionFill else Color.Transparent)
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
                            MiltonPopoverSurface(
                                shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow),
                                modifier = Modifier.width(224.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .heightIn(max = 460.dp)
                                        .verticalScroll(rememberScrollState())
                                        .padding(vertical = 6.dp)
                                ) {
                                    MenuSectionHeader("File & Project")

                                    CompactMenuItem(
                                        icon = Icons.Default.Add,
                                        iconTint = MiltonUiTokens.AccentPrimary,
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
                                        text = "Save to Library",
                                        onClick = {
                                            isMenuExpanded = false
                                            activeSubmenu = LeftBarSubmenu.NONE
                                            onManualSave()
                                        }
                                    )
                                    CompactMenuItem(
                                        icon = Icons.Default.Folder,
                                        iconTint = if (activeSubmenu == LeftBarSubmenu.SAVED_PROJECTS) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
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
                                        iconTint = if (activeSubmenu == LeftBarSubmenu.EXPORT) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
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
                                        color = MiltonUiTokens.DividerSubtle,
                                        thickness = 1.dp,
                                        modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp)
                                    )

                                    MenuSectionHeader("Canvas & Studio")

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
                                        CompactMenuItem(
                                            icon = Icons.Default.DeleteOutline,
                                            iconTint = MiltonUiTokens.AccentDestructive,
                                            text = "Clear References",
                                            onClick = {
                                                isMenuExpanded = false
                                                activeSubmenu = LeftBarSubmenu.NONE
                                                onClearReferenceImages()
                                            }
                                        )
                                    }
                                    CompactMenuItem(
                                        icon = Icons.Default.CenterFocusStrong,
                                        iconTint = MiltonUiTokens.TextSecondary,
                                        text = "Reset View (Ctrl+0)",
                                        onClick = {
                                            isMenuExpanded = false
                                            activeSubmenu = LeftBarSubmenu.NONE
                                            onResetView()
                                        }
                                    )
                                    CompactMenuItem(
                                        icon = Icons.Default.Timeline,
                                        iconTint = if (isStrokePredictionEnabled) MiltonUiTokens.AccentSurface else MiltonUiTokens.TextSecondary,
                                        text = "Stroke Prediction",
                                        toggleValue = isStrokePredictionEnabled,
                                        toggleColor = MiltonUiTokens.AccentSurface,
                                        onClick = onToggleStrokePrediction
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
                                        color = MiltonUiTokens.DividerSubtle,
                                        thickness = 1.dp,
                                        modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp)
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "RAM $appRamUsageMb MB",
                                            fontSize = MiltonUiTokens.TypeMicro,
                                            color = MiltonUiTokens.TextMuted,
                                            fontWeight = FontWeight.Medium,
                                            letterSpacing = 0.5.sp,
                                            style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                                        )
                                        Text(
                                            text = "DISK $currentProjectDiskSize",
                                            fontSize = MiltonUiTokens.TypeMicro,
                                            color = MiltonUiTokens.TextMuted,
                                            fontWeight = FontWeight.Medium,
                                            letterSpacing = 0.5.sp,
                                            style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums)
                                        )
                                    }
                                }
                            }

                            when (activeSubmenu) {
                                LeftBarSubmenu.EXPORT -> {
                                    MiltonPopoverSurface(
                                        shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow),
                                        modifier = Modifier.width(172.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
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
                                    MiltonPopoverSurface(
                                        shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow),
                                        modifier = Modifier.widthIn(min = 220.dp, max = 256.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "Saved Projects",
                                                    fontSize = MiltonUiTokens.TypeLabel,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MiltonUiTokens.TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(MiltonUiTokens.RadiusChip),
                                                    color = MiltonUiTokens.SurfaceControl,
                                                    border = androidx.compose.foundation.BorderStroke(1.dp, MiltonUiTokens.BorderSubtle)
                                                ) {
                                                    Text(
                                                        text = totalSavedProjectsSize,
                                                        fontSize = MiltonUiTokens.TypeMicro,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MiltonUiTokens.TextSecondary,
                                                        style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }

                                            HorizontalDivider(
                                                color = MiltonUiTokens.DividerSubtle,
                                                thickness = 1.dp,
                                                modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp)
                                            )

                                            if (savedProjects.isEmpty()) {
                                                Text(
                                                    text = "No saved projects yet",
                                                    fontSize = MiltonUiTokens.TypeLabel,
                                                    color = MiltonUiTokens.TextMuted,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                                                )
                                            } else {
                                                Column(
                                                    modifier = Modifier
                                                        .heightIn(max = 280.dp)
                                                        .verticalScroll(rememberScrollState())
                                                ) {
                                                    savedProjects.forEach { proj ->
                                                        SavedProjectItemRow(
                                                            project = proj,
                                                            onLoad = {
                                                                isMenuExpanded = false
                                                                activeSubmenu = LeftBarSubmenu.NONE
                                                                onLoadProject(proj.id)
                                                            },
                                                            onDelete = {
                                                                isMenuExpanded = false
                                                                activeSubmenu = LeftBarSubmenu.NONE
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
                color = MiltonUiTokens.DividerSubtle,
                thickness = 1.dp,
                modifier = Modifier.height(18.dp)
            )

            // Inline Document Title + Unsaved Indicator Dot
            if (!isEditingTitle) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 32.dp)
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
                        .clickable {
                            tempTitle = documentTitle
                            isEditingTitle = true
                        }
                        .padding(horizontal = MiltonUiTokens.SpaceSm, vertical = MiltonUiTokens.SpaceXs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = documentTitle,
                        color = MiltonUiTokens.TextPrimary,
                        fontSize = MiltonUiTokens.TypeTitle,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.14).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 182.dp)
                    )
                    if (hasUnsavedChanges) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(MiltonUiTokens.AccentCaution)
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Rename Document",
                        tint = MiltonUiTokens.TextMuted,
                        modifier = Modifier.size(11.dp)
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(end = MiltonUiTokens.SpaceXs)
                ) {
                    BasicTextField(
                        value = tempTitle,
                        onValueChange = { tempTitle = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MiltonUiTokens.TextPrimary,
                            fontSize = MiltonUiTokens.TypeSection,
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
                            .widthIn(min = 100.dp, max = 190.dp)
                            .background(MiltonUiTokens.SurfaceInset, RoundedCornerShape(MiltonUiTokens.RadiusChip))
                            .border(1.dp, MiltonUiTokens.BorderFocus, RoundedCornerShape(MiltonUiTokens.RadiusChip))
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .focusRequester(focusRequester)
                    )

                    IconButton(
                        onClick = {
                            val cleaned = tempTitle.trim()
                            if (cleaned.isNotEmpty()) onTitleChange(cleaned)
                            isEditingTitle = false
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Save Title",
                            tint = MiltonUiTokens.AccentSuccess,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            tempTitle = documentTitle
                            isEditingTitle = false
                        },
                        modifier = Modifier.size(32.dp)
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
}

@Composable
private fun MenuSectionHeader(title: String) {
    SectionMicroLabel(
        text = title,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
    )
}

@Composable
private fun CompactMenuItem(
    icon: ImageVector,
    iconTint: Color,
    text: String,
    hasSubmenu: Boolean = false,
    isSubmenuOpen: Boolean = false,
    toggleValue: Boolean? = null,
    toggleColor: Color = MiltonUiTokens.AccentPrimary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 38.dp)
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
            .background(if (isSubmenuOpen) MiltonUiTokens.SurfaceCardSelected else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = text,
            fontSize = MiltonUiTokens.TypeLabel,
            fontWeight = if (isSubmenuOpen) FontWeight.SemiBold else FontWeight.Medium,
            color = MiltonUiTokens.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (toggleValue != null) {
            InstrumentToggleSwitch(checked = toggleValue, activeColor = toggleColor)
        } else if (hasSubmenu) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = if (isSubmenuOpen) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextMuted,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun SavedProjectItemRow(
    project: SavedProjectSummary,
    onLoad: () -> Unit,
    onDelete: () -> Unit
) {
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = 4.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(MiltonUiTokens.RadiusControl))
            .clickable { onLoad() }
            .padding(start = 8.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = project.title,
                fontSize = MiltonUiTokens.TypeLabel,
                fontWeight = FontWeight.SemiBold,
                color = MiltonUiTokens.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$timeStr · ${project.layerCount}L · $sizeStr",
                fontSize = MiltonUiTokens.TypeMicro,
                color = MiltonUiTokens.TextMuted,
                style = TextStyle(fontFeatureSettings = MiltonUiTokens.TabularNums),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = "Delete ${project.title}",
                tint = MiltonUiTokens.AccentDestructive,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
