package app.goodboy13.milton.ui.topbar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import app.goodboy13.milton.core.storage.SavedProjectSummary
import app.goodboy13.milton.ui.theme.DockedCorner
import app.goodboy13.milton.ui.theme.MiltonUiTokens
import app.goodboy13.milton.ui.theme.dockedEdgeBorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class LeftBarSubmenu {
    NONE,
    EXPORT,
    SAVED_PROJECTS
}

/**
 * Top-left docked header bar containing document menu and discoverable in-place title editor.
 */
@Composable
fun TabletTopLeftBar(
    documentTitle: String,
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
    onShowKeyboardShortcuts: () -> Unit = {},
    onIsEditingTitleChange: (Boolean) -> Unit = {}
) {
    val barShape = RoundedCornerShape(
        topStart = 0.dp,
        topEnd = 0.dp,
        bottomStart = 0.dp,
        bottomEnd = MiltonUiTokens.RadiusDock
    )
    var isMenuExpanded by remember { mutableStateOf(false) }
    var activeSubmenu by remember { mutableStateOf(LeftBarSubmenu.NONE) }
    var isEditingTitle by remember { mutableStateOf(false) }
    var tempTitle by remember(documentTitle) { mutableStateOf(documentTitle) }
    val focusRequester = remember { FocusRequester() }
    val density = LocalDensity.current
    val popupOffsetYPx = with(density) { 38.dp.roundToPx() }

    LaunchedEffect(isEditingTitle) {
        onIsEditingTitleChange(isEditingTitle)
    }

    Surface(
        modifier = Modifier
            .shadow(elevation = 10.dp, shape = barShape)
            .clip(barShape)
            .dockedEdgeBorder(DockedCorner.TOP_LEFT),
        shape = barShape,
        color = MiltonUiTokens.SurfaceDock,
        tonalElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Document Menu Trigger
            Box {
                IconButton(
                    onClick = {
                        isMenuExpanded = !isMenuExpanded
                        if (isMenuExpanded) {
                            activeSubmenu = LeftBarSubmenu.NONE
                            onMenuOpened()
                        }
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Menu,
                        contentDescription = "Document Menu",
                        tint = MiltonUiTokens.TextPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                }

                if (isMenuExpanded) {
                    Popup(
                        alignment = Alignment.TopStart,
                        offset = IntOffset(x = 0, y = popupOffsetYPx),
                        onDismissRequest = {
                            isMenuExpanded = false
                            activeSubmenu = LeftBarSubmenu.NONE
                        }
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Surface(
                                modifier = Modifier
                                    .width(188.dp)
                                    .shadow(elevation = 16.dp, shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow)),
                                shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow),
                                color = MiltonUiTokens.SurfacePopover,
                                border = BorderStroke(1.dp, MiltonUiTokens.BorderDefault)
                            ) {
                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    CompactMenuItem(
                                        icon = Icons.Default.Add,
                                        iconTint = MiltonUiTokens.TextSecondary,
                                        text = "New Project",
                                        onClick = {
                                            isMenuExpanded = false
                                            activeSubmenu = LeftBarSubmenu.NONE
                                            onNewProjectClick()
                                        }
                                    )

                                    CompactMenuItem(
                                        icon = Icons.Default.Save,
                                        iconTint = MiltonUiTokens.TextSecondary,
                                        text = "Save Project",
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

                                    HorizontalDivider(
                                        color = MiltonUiTokens.DividerSubtle,
                                        thickness = 1.dp,
                                        modifier = Modifier.padding(vertical = 3.dp, horizontal = 8.dp)
                                    )

                                    CompactMenuItem(
                                        icon = Icons.Default.Share,
                                        iconTint = if (activeSubmenu == LeftBarSubmenu.EXPORT) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                                        text = "Export",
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

                                    HorizontalDivider(
                                        color = MiltonUiTokens.DividerSubtle,
                                        thickness = 1.dp,
                                        modifier = Modifier.padding(vertical = 3.dp, horizontal = 8.dp)
                                    )

                                    CompactMenuItem(
                                        icon = Icons.Default.Image,
                                        iconTint = MiltonUiTokens.TextSecondary,
                                        text = "Import Image",
                                        onClick = {
                                            isMenuExpanded = false
                                            activeSubmenu = LeftBarSubmenu.NONE
                                            onImportImage()
                                        }
                                    )

                                    CompactMenuItem(
                                        icon = Icons.Default.AddPhotoAlternate,
                                        iconTint = MiltonUiTokens.TextSecondary,
                                        text = "Add Reference",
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
                                        icon = Icons.Default.Timeline,
                                        iconTint = if (isStrokePredictionEnabled) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextSecondary,
                                        text = "Stroke Prediction",
                                        toggleValue = isStrokePredictionEnabled,
                                        onClick = onToggleStrokePrediction
                                    )

                                    CompactMenuItem(
                                        icon = Icons.Default.Keyboard,
                                        iconTint = MiltonUiTokens.TextSecondary,
                                        text = "Keyboard Shortcuts",
                                        onClick = {
                                            isMenuExpanded = false
                                            activeSubmenu = LeftBarSubmenu.NONE
                                            onShowKeyboardShortcuts()
                                        }
                                    )

                                    HorizontalDivider(
                                        color = MiltonUiTokens.DividerSubtle,
                                        thickness = 1.dp,
                                        modifier = Modifier.padding(vertical = 3.dp, horizontal = 8.dp)
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "RAM: ${appRamUsageMb} MB",
                                            fontSize = 9.5.sp,
                                            color = MiltonUiTokens.TextMuted,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "Disk: $currentProjectDiskSize",
                                            fontSize = 9.5.sp,
                                            color = MiltonUiTokens.TextMuted,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }

                            when (activeSubmenu) {
                                LeftBarSubmenu.EXPORT -> {
                                    Surface(
                                        modifier = Modifier
                                            .width(150.dp)
                                            .shadow(elevation = 16.dp, shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow)),
                                        shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow),
                                        color = MiltonUiTokens.SurfacePopover,
                                        border = BorderStroke(1.dp, MiltonUiTokens.BorderDefault)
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
                                    Surface(
                                        modifier = Modifier
                                            .width(240.dp)
                                            .shadow(elevation = 16.dp, shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow)),
                                        shape = RoundedCornerShape(MiltonUiTokens.RadiusWindow),
                                        color = MiltonUiTokens.SurfacePopover,
                                        border = BorderStroke(1.dp, MiltonUiTokens.BorderDefault)
                                    ) {
                                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "Saved Projects",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MiltonUiTokens.TextPrimary
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = MiltonUiTokens.AccentPrimary.copy(alpha = 0.16f),
                                                    border = BorderStroke(0.5.dp, MiltonUiTokens.AccentPrimary.copy(alpha = 0.45f))
                                                ) {
                                                    Text(
                                                        text = "Total: $totalSavedProjectsSize",
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MiltonUiTokens.AccentPrimarySoft,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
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
                                                    text = "No saved projects found",
                                                    fontSize = 11.sp,
                                                    color = MiltonUiTokens.TextMuted,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                                )
                                            } else {
                                                Column(
                                                    modifier = Modifier
                                                        .heightIn(max = 260.dp)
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

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(16.dp)
                    .background(MiltonUiTokens.DividerSubtle)
            )

            // Discoverable inline-editable title (tap or long-press)
            if (!isEditingTitle) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(MiltonUiTokens.RadiusChip))
                        .pointerInput(documentTitle) {
                            detectTapGestures(
                                onTap = {
                                    tempTitle = documentTitle
                                    isEditingTitle = true
                                },
                                onLongPress = {
                                    tempTitle = documentTitle
                                    isEditingTitle = true
                                }
                            )
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = documentTitle,
                        color = MiltonUiTokens.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 200.dp)
                    )
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Rename artwork",
                        tint = MiltonUiTokens.TextMuted,
                        modifier = Modifier.size(11.dp)
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    BasicTextField(
                        value = tempTitle,
                        onValueChange = { tempTitle = it },
                        textStyle = TextStyle(
                            color = MiltonUiTokens.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        cursorBrush = SolidColor(MiltonUiTokens.AccentPrimary),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            val trimmed = tempTitle.trim()
                            if (trimmed.isNotEmpty()) {
                                onTitleChange(trimmed)
                            }
                            isEditingTitle = false
                        }),
                        modifier = Modifier
                            .widthIn(min = 90.dp, max = 190.dp)
                            .background(MiltonUiTokens.SurfaceControl, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .focusRequester(focusRequester)
                    )

                    LaunchedEffect(Unit) {
                        focusRequester.requestFocus()
                    }

                    IconButton(
                        onClick = {
                            val trimmed = tempTitle.trim()
                            if (trimmed.isNotEmpty()) {
                                onTitleChange(trimmed)
                            }
                            isEditingTitle = false
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Confirm Title",
                            tint = MiltonUiTokens.AccentSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            tempTitle = documentTitle
                            isEditingTitle = false
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel Edit",
                            tint = MiltonUiTokens.AccentDestructive,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CompactMenuItem(
    icon: ImageVector,
    iconTint: Color,
    text: String,
    hasSubmenu: Boolean = false,
    isSubmenuOpen: Boolean = false,
    toggleValue: Boolean? = null,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        color = if (isSubmenuOpen) MiltonUiTokens.AccentPrimary.copy(alpha = 0.20f) else Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                color = MiltonUiTokens.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (toggleValue != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (toggleValue) MiltonUiTokens.AccentPrimaryContainer
                            else MiltonUiTokens.SurfaceControl
                        )
                        .border(
                            1.dp,
                            if (toggleValue) MiltonUiTokens.AccentPrimary else MiltonUiTokens.BorderDefault,
                            RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (toggleValue) "ON" else "OFF",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (toggleValue) MiltonUiTokens.AccentPrimarySoft else MiltonUiTokens.TextMuted
                    )
                }
            } else if (hasSubmenu) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = if (isSubmenuOpen) MiltonUiTokens.AccentPrimary else MiltonUiTokens.TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
internal fun SavedProjectItemRow(
    project: SavedProjectSummary,
    onLoad: () -> Unit,
    onDelete: () -> Unit
) {
    val dateStr = remember(project.modifiedAt) {
        val sdf = SimpleDateFormat("MMM dd, HH:mm", Locale.US)
        sdf.format(Date(project.modifiedAt))
    }
    val sizeStr = remember(project.sizeOnDiskBytes) {
        when {
            project.sizeOnDiskBytes < 1024 -> "${project.sizeOnDiskBytes} B"
            project.sizeOnDiskBytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", project.sizeOnDiskBytes / 1024.0)
            else -> String.format(Locale.US, "%.1f MB", project.sizeOnDiskBytes / (1024.0 * 1024.0))
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onLoad() }
            .padding(start = 8.dp, end = 3.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = project.title,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiltonUiTokens.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = dateStr,
                    fontSize = 9.5.sp,
                    color = MiltonUiTokens.TextMuted
                )
                Text(
                    text = "•",
                    fontSize = 9.5.sp,
                    color = MiltonUiTokens.TextDisabled
                )
                Text(
                    text = sizeStr,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiltonUiTokens.AccentPrimarySoft
                )
            }
        }

        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(26.dp)
        ) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = "Delete",
                tint = MiltonUiTokens.AccentDestructive.copy(alpha = 0.85f),
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
