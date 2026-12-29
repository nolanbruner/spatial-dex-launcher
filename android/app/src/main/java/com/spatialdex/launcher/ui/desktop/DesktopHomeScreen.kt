package com.spatialdex.launcher.ui.desktop

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.spatialdex.launcher.ui.HiddenPointerIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spatialdex.launcher.ui.theme.XrTokens
import com.spatialdex.privilege.LaunchableApp

// TODO: improve desktop UI/UX. Home and Apps still do the same thing, the phone
// controller still shows debug chrome, and the launcher/toolbar layout is a
// first-pass grid rather than a finished desktop.
@Composable
fun DesktopHomeScreen(
    apps: List<LaunchableApp>,
    onLaunchApp: (LaunchableApp) -> Unit,
    onHome: () -> Unit = {},
    onApps: () -> Unit = {},
    onRecenter: () -> Unit = {},
    onBack: () -> Unit = {},
    onSwitchView: () -> Unit = {},
    onCloseLauncher: () -> Unit = {},
    viewLabel: String = "View",
    canCloseLauncher: Boolean = false,
    modifier: Modifier = Modifier,
    glassesChrome: Boolean = false,
    statusLine: String? = null,
    showLauncher: Boolean = true,
    toolbarVisible: Boolean = false,
    emptyBackdrop: Boolean = false,
    hideSystemPointer: Boolean = false,
) {
    val compact = !glassesChrome
    val context = LocalContext.current
    val hiddenPointer = remember(context) { HiddenPointerIcon.compose(context) }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .then(
                    if (hideSystemPointer) {
                        Modifier.pointerHoverIcon(hiddenPointer, overrideDescendants = true)
                    } else {
                        Modifier
                    },
                )
                .background(
                    when {
                        showLauncher && glassesChrome -> MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)
                        showLauncher -> MaterialTheme.colorScheme.surface
                        emptyBackdrop -> MaterialTheme.colorScheme.surface
                        else -> MaterialTheme.colorScheme.scrim.copy(alpha = 0f)
                    },
                ),
    ) {
        if (showLauncher) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (compact) 12.dp else 32.dp,
                            vertical = if (compact) 8.dp else 20.dp,
                        )
                        .padding(bottom = if (toolbarVisible) 88.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier =
                        Modifier
                            .widthIn(max = 1280.dp)
                            .fillMaxWidth()
                            .weight(1f)
                            .fillMaxHeight(),
                    shape = RoundedCornerShape(XrTokens.PanelCorner),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 10.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(if (compact) 12.dp else 28.dp),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Home",
                                    style =
                                        if (compact) {
                                            MaterialTheme.typography.titleMedium
                                        } else {
                                            MaterialTheme.typography.headlineSmall
                                        },
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    if (apps.isEmpty()) {
                                        "Loading your apps…"
                                    } else if (compact) {
                                        "${apps.size} apps"
                                    } else {
                                        "Tap an app to open it  ·  ${apps.size} apps"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (canCloseLauncher) {
                                IconButton(
                                    onClick = onCloseLauncher,
                                    modifier =
                                        Modifier
                                            .defaultMinSize(
                                                minWidth = XrTokens.MinTarget,
                                                minHeight = XrTokens.MinTarget,
                                            )
                                            .semantics { contentDescription = "Close app launcher" },
                                ) {
                                    Icon(
                                        Icons.Filled.KeyboardArrowDown,
                                        contentDescription = null,
                                    )
                                }
                            }
                        }
                        if (statusLine != null) {
                            Text(
                                statusLine,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (compact) 2 else 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        when {
                            apps.isEmpty() ->
                                Text(
                                    "Loading apps…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            else ->
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = if (compact) 76.dp else 112.dp),
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    contentPadding = PaddingValues(bottom = 12.dp, top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
                                ) {
                                    items(apps, key = { it.packageName + "/" + it.activityName }) { app ->
                                        AppTile(app = app, compact = compact, onClick = { onLaunchApp(app) })
                                    }
                                }
                        }
                    }
                }
            }
        }

        if (toolbarVisible) {
            DesktopToolbar(
                compact = compact,
                onBack = onBack,
                onHome = onHome,
                onApps = onApps,
                onRecenter = onRecenter,
                onSwitchView = onSwitchView,
                viewLabel = viewLabel,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun DesktopToolbar(
    compact: Boolean,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onApps: () -> Unit,
    onRecenter: () -> Unit,
    onSwitchView: () -> Unit,
    viewLabel: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolbarAction(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack, compact, Modifier.weight(1f))
            ToolbarAction(Icons.Filled.Home, "Home", onHome, compact, Modifier.weight(1f))
            ToolbarAction(Icons.Filled.Apps, "Apps", onApps, compact, Modifier.weight(1f))
            ToolbarAction(Icons.Filled.ViewInAr, viewLabel, onSwitchView, compact, Modifier.weight(1f))
            ToolbarAction(Icons.Filled.MyLocation, "Recenter", onRecenter, compact, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ToolbarAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier =
            modifier
                .defaultMinSize(minWidth = XrTokens.MinTarget, minHeight = XrTokens.MinTarget)
                .semantics { contentDescription = label },
        contentPadding = PaddingValues(horizontal = if (compact) 6.dp else 10.dp, vertical = 8.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(if (compact) 20.dp else XrTokens.MinAffordance),
        )
        if (!compact) {
            Spacer(Modifier.size(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AppTile(
    app: LaunchableApp,
    compact: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                .clickable(onClick = onClick)
                .padding(if (compact) 6.dp else 10.dp)
                .defaultMinSize(minWidth = XrTokens.MinTarget, minHeight = XrTokens.MinTarget)
                .semantics { contentDescription = app.label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(app, compact = compact)
        Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
        Text(
            app.label,
            style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 108.dp),
        )
    }
}

@Composable
private fun AppIcon(
    app: LaunchableApp,
    compact: Boolean = false,
) {
    val iconSize = if (compact) 48.dp else 64.dp
    val bitmap = remember(app.packageName, app.activityName, app.icon) { app.icon?.toImageBitmap() }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier.size(iconSize).clip(RoundedCornerShape(18.dp)),
        )
    } else {
        Box(
            modifier =
                Modifier
                    .size(iconSize)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                app.label.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

private fun Drawable.toImageBitmap() =
    run {
        val width = intrinsicWidth.coerceAtLeast(1)
        val height = intrinsicHeight.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        setBounds(0, 0, canvas.width, canvas.height)
        draw(canvas)
        bitmap.asImageBitmap()
    }
