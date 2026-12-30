package com.spatialdex.launcher.ui.desktop

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spatialdex.launcher.ui.HiddenPointerIcon
import com.spatialdex.launcher.ui.theme.XrTokens
import com.spatialdex.privilege.LaunchableApp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlinx.coroutines.delay

@Composable
fun DesktopHomeScreen(
    apps: List<LaunchableApp>,
    onLaunchApp: (LaunchableApp) -> Unit,
    onHome: () -> Unit = {},
    onApps: () -> Unit = {},
    onRecenter: () -> Unit = {},
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    statusLine: String? = null,
    showLauncher: Boolean = true,
    toolbarVisible: Boolean = false,
    hideSystemPointer: Boolean = false,
    searchQuery: String = "",
    onSearchActivated: () -> Unit = {},
    pageIndex: Int = 0,
    onPageIndexChange: (Int) -> Unit = {},
    onPageCountChange: (Int) -> Unit = {},
    appsFocused: Boolean = false,
    pointerNx: Float = 0.5f,
    pointerNy: Float = 0.5f,
    onHitRegionsChanged: (DesktopHomeHitRegions) -> Unit = {},
) {
    val context = LocalContext.current
    val hiddenPointer = remember(context) { HiddenPointerIcon.compose(context) }
    var headerRect by remember { mutableStateOf<NormalizedRect?>(null) }
    var searchRect by remember { mutableStateOf<NormalizedRect?>(null) }
    var libraryRect by remember { mutableStateOf<NormalizedRect?>(null) }
    var toolbarRect by remember { mutableStateOf<NormalizedRect?>(null) }

    fun publishRegions() {
        onHitRegionsChanged(
            DesktopHomeHitRegions(
                header = headerRect,
                search = searchRect,
                library = libraryRect,
                toolbar = toolbarRect,
            ),
        )
    }

    BoxWithConstraints(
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
                    if (showLauncher) {
                        MaterialTheme.colorScheme.scrim.copy(alpha = XrTokens.HomeScrimAlpha)
                    } else {
                        MaterialTheme.colorScheme.scrim.copy(alpha = 0f)
                    },
                ),
    ) {
        val rootW = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val rootH = constraints.maxHeight.coerceAtLeast(1).toFloat()

        fun Rect.toNormalized(): NormalizedRect =
            NormalizedRect(
                left = (left / rootW).coerceIn(0f, 1f),
                top = (top / rootH).coerceIn(0f, 1f),
                right = (right / rootW).coerceIn(0f, 1f),
                bottom = (bottom / rootH).coerceIn(0f, 1f),
            )

        if (showLauncher) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 36.dp, vertical = 20.dp)
                        .padding(bottom = if (toolbarVisible) 72.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SpatialHomeHeader(
                    appCount = apps.size,
                    statusLine = statusLine,
                    searchQuery = searchQuery,
                    onSearchActivated = onSearchActivated,
                    appsFocused = appsFocused,
                    onSearchBounds = { rect ->
                        searchRect = rect.toNormalized()
                        publishRegions()
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                headerRect = coords.boundsInRoot().toNormalized()
                                publishRegions()
                            },
                )
                Spacer(Modifier.height(18.dp))
                SpatialAppLibrary(
                    apps = apps,
                    searchQuery = searchQuery,
                    pageIndex = pageIndex,
                    onPageIndexChange = onPageIndexChange,
                    onPageCountChange = onPageCountChange,
                    pointerNx = pointerNx,
                    pointerNy = pointerNy,
                    rootWidth = rootW,
                    rootHeight = rootH,
                    onLaunchApp = onLaunchApp,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .onGloballyPositioned { coords ->
                                libraryRect = coords.boundsInRoot().toNormalized()
                                publishRegions()
                            },
                )
            }
        }

        if (toolbarVisible) {
            SpatialHomeToolbar(
                onBack = onBack,
                onHome = onHome,
                onApps = onApps,
                onRecenter = onRecenter,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp)
                        .onGloballyPositioned { coords ->
                            toolbarRect = coords.boundsInRoot().toNormalized()
                            publishRegions()
                        },
            )
        }
    }
}

@Composable
fun SpatialHomeHeader(
    appCount: Int,
    statusLine: String?,
    searchQuery: String,
    onSearchActivated: () -> Unit,
    appsFocused: Boolean,
    onSearchBounds: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(15_000)
        }
    }
    val timeText = remember(now) { now.format(DateTimeFormatter.ofPattern("h:mm")) }
    val dateText = remember(now) { now.format(DateTimeFormatter.ofPattern("EEE, MMM d")) }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            timeText,
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 40.sp, lineHeight = 44.sp),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            dateText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (statusLine != null) {
            Text(
                statusLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (appCount == 0) {
            Text(
                "Loading apps…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SpatialSearchField(
            query = searchQuery,
            focused = appsFocused,
            onClick = onSearchActivated,
            modifier =
                Modifier
                    .widthIn(max = XrTokens.SearchMaxWidth)
                    .fillMaxWidth(0.42f)
                    .onGloballyPositioned { coords ->
                        onSearchBounds(coords.boundsInRoot())
                    },
        )
    }
}

@Composable
private fun SpatialSearchField(
    query: String,
    focused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier =
            modifier
                .height(XrTokens.SearchHeight)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f))
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color =
                        if (focused) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        },
                    shape = shape,
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp)
                .semantics { contentDescription = "Search apps" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = query.ifEmpty { "Search apps" },
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (query.isEmpty()) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun SpatialAppLibrary(
    apps: List<LaunchableApp>,
    searchQuery: String,
    pageIndex: Int,
    onPageIndexChange: (Int) -> Unit,
    onPageCountChange: (Int) -> Unit,
    pointerNx: Float,
    pointerNy: Float,
    rootWidth: Float,
    rootHeight: Float,
    onLaunchApp: (LaunchableApp) -> Unit,
    modifier: Modifier = Modifier,
) {
    val filtered =
        remember(apps, searchQuery) {
            val q = searchQuery.trim()
            if (q.isEmpty()) {
                apps
            } else {
                apps.filter { it.label.contains(q, ignoreCase = true) }
            }
        }
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.TopCenter) {
        when {
            apps.isEmpty() -> {
                LaunchedEffect(Unit) { onPageCountChange(1) }
                Text(
                    "Loading apps…",
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            filtered.isEmpty() -> {
                LaunchedEffect(searchQuery) { onPageCountChange(1) }
                Text(
                    "No apps match “$searchQuery”",
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> {
                val hGap = 8.dp
                val vGap = 10.dp
                val dotsHeight = 28.dp
                val tileHeight = XrTokens.HomeIconCell + 8.dp
                val columns =
                    max(
                        1,
                        ((maxWidth + hGap) / (XrTokens.HomeIconCell + hGap)).toInt(),
                    )
                val rows =
                    max(
                        1,
                        ((maxHeight - dotsHeight + vGap) / (tileHeight + vGap)).toInt(),
                    )
                val pageSize = (columns * rows).coerceAtLeast(1)
                val pageCount = max(1, (filtered.size + pageSize - 1) / pageSize)
                val safePage = pageIndex.coerceIn(0, pageCount - 1)
                LaunchedEffect(pageCount) { onPageCountChange(pageCount) }
                LaunchedEffect(safePage, pageIndex) {
                    if (safePage != pageIndex) onPageIndexChange(safePage)
                }
                val pageApps =
                    remember(filtered, safePage, pageSize) {
                        filtered.drop(safePage * pageSize).take(pageSize)
                    }
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(vGap),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        pageApps.chunked(columns).forEach { rowApps ->
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(hGap, Alignment.CenterHorizontally),
                            ) {
                                rowApps.forEach { app ->
                                    SpatialAppTile(
                                        app = app,
                                        pointerNx = pointerNx,
                                        pointerNy = pointerNy,
                                        rootWidth = rootWidth,
                                        rootHeight = rootHeight,
                                        onClick = { onLaunchApp(app) },
                                    )
                                }
                            }
                        }
                    }
                    HomePageDots(
                        pageCount = pageCount,
                        pageIndex = safePage,
                        onPageIndexChange = onPageIndexChange,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomePageDots(
    pageCount: Int,
    pageIndex: Int,
    onPageIndexChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.height(28.dp).padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pageCount <= 1) {
            Spacer(Modifier.size(8.dp))
        } else {
            repeat(pageCount) { index ->
                val selected = index == pageIndex
                Box(
                    modifier =
                        Modifier
                            .size(if (selected) 10.dp else 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                },
                            )
                            .clickable { onPageIndexChange(index) }
                            .semantics { contentDescription = "Page ${index + 1}" },
                )
            }
        }
    }
}

@Composable
fun SpatialHomeToolbar(
    onBack: () -> Unit,
    onHome: () -> Unit,
    onApps: () -> Unit,
    onRecenter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolbarAction(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
            ToolbarAction(Icons.Filled.Home, "Home", onHome)
            ToolbarAction(Icons.Filled.Apps, "Apps", onApps)
            ToolbarAction(Icons.Filled.MyLocation, "Recenter", onRecenter)
        }
    }
}

@Composable
private fun ToolbarAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .size(XrTokens.HomeAction)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(26.dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SpatialAppTile(
    app: LaunchableApp,
    pointerNx: Float,
    pointerNy: Float,
    rootWidth: Float,
    rootHeight: Float,
    onClick: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    Column(
        modifier =
            Modifier
                .width(XrTokens.HomeIconCell)
                .defaultMinSize(minWidth = XrTokens.MinTarget, minHeight = XrTokens.MinTarget)
                .onGloballyPositioned { coords ->
                    val bounds = coords.boundsInRoot()
                    hovered =
                        bounds.contains(
                            Offset(pointerNx * rootWidth, pointerNy * rootHeight),
                        )
                }
                .clip(RoundedCornerShape(20.dp))
                .background(
                    if (hovered) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    } else {
                        MaterialTheme.colorScheme.scrim.copy(alpha = 0f)
                    },
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 8.dp)
                .semantics { contentDescription = app.label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(app, hovered = hovered)
        Spacer(Modifier.height(6.dp))
        Text(
            app.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AppIcon(
    app: LaunchableApp,
    hovered: Boolean,
) {
    val bitmap = remember(app.packageName, app.activityName, app.icon) { app.icon?.toImageBitmap() }
    val ring =
        if (hovered) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0f)
        }
    Box(
        modifier =
            Modifier
                .size(XrTokens.HomeIcon)
                .border(if (hovered) 2.dp else 0.dp, ring, CircleShape)
                .padding(2.dp)
                .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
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
