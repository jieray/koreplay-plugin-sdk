package com.github.tvbox.osc.mobile.ext.gallery

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 图库的 Tab 页面。状态都放在 [GallerySession] 里，由 remember 持有，
 * 切走 Tab 再回来时保留当前来源与列表。
 */
@Composable
internal fun GalleryScreen(bottomPadding: Dp, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val session = remember(context) { GallerySession(context) }
    var viewing by remember(session) { mutableStateOf(false) }
    var page by remember(session) { mutableStateOf(0) }
    var urlDraft by remember(session) { mutableStateOf(session.webUrl) }
    val scope = rememberCoroutineScope()

    // 目录扫描和网页抓取都会阻塞，放到 IO 线程；Compose 状态可以跨线程写入。
    fun load(block: () -> Unit) {
        scope.launch(Dispatchers.IO) { block() }
    }

    // 重新进入页面（或重启后）恢复上次的来源。
    LaunchedEffect(session) {
        if (session.hasSource && session.entries.isEmpty()) {
            withContext(Dispatchers.IO) { session.refreshIfPossible() }
        }
    }

    val pickDirectory = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            session.selectSource(GallerySource.LOCAL)
            load { session.reloadLocal(tree) }
        }
    }

    if (viewing && session.entries.isNotEmpty()) {
        ImageViewer(
            session = session,
            startPage = clampPage(page, session.entries.size),
            bottomPadding = bottomPadding,
            onPageChanged = { page = it },
            onClose = { viewing = false },
        )
        return
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = bottomPadding)) {
        GalleryTopBar(
            session = session,
            onOpenSettings = onOpenSettings,
            onPickDirectory = { pickDirectory.launch(null) },
            onRefresh = { load { session.refreshIfPossible() } },
            onSelectSource = { option ->
                if (session.selectSource(option)) load { session.refreshIfPossible() }
            },
        )
        if (session.source == GallerySource.WEB) {
            UrlBar(
                draft = urlDraft,
                onDraftChange = { urlDraft = it },
                onOpen = { load { session.reloadWeb(urlDraft) } },
            )
        }
        ModeRow(session) { mode ->
            session.selectMode(mode)
            if (mode == GalleryMode.SOURCE) load { session.refreshIfPossible() }
        }
        Box(Modifier.fillMaxSize()) {
            when {
                session.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                session.entries.isEmpty() -> EmptyHint(session)
                else -> GalleryGrid(session) { index ->
                    page = index
                    viewing = true
                }
            }
        }
    }
}

@Composable
private fun GalleryTopBar(
    session: GallerySession,
    onOpenSettings: () -> Unit,
    onPickDirectory: () -> Unit,
    onRefresh: () -> Unit,
    onSelectSource: (GallerySource) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("图库", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(16.dp))
        SourceSwitch(session, onSelectSource)
        Spacer(Modifier.weight(1f))
        when (session.source) {
            GallerySource.LOCAL -> BarIcon(Icons.Rounded.FolderOpen, "选择目录", onPickDirectory)
            GallerySource.WEB -> BarIcon(Icons.Rounded.Refresh, "刷新", onRefresh)
        }
        Spacer(Modifier.width(6.dp))
        BarIcon(Icons.Rounded.Settings, "设置", onOpenSettings)
    }
}

@Composable
private fun SourceSwitch(session: GallerySession, onSelect: (GallerySource) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (option in GallerySource.values()) {
            val selected = session.source == option
            Box(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    option.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
            }
        }
    }
}

@Composable
private fun BarIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f), modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun UrlBar(draft: String, onDraftChange: (String) -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).height(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = draft,
                onValueChange = onDraftChange,
                singleLine = true,
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (draft.isEmpty()) {
                            Text("输入含图片的网页地址", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
                        }
                        inner()
                    }
                },
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.height(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary)
                .clickable(onClick = onOpen)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("打开", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

@Composable
private fun ModeRow(session: GallerySession, onSelect: (GalleryMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (mode in GalleryMode.values()) {
            val selected = session.mode == mode
            val label = when (mode) {
                GalleryMode.SOURCE -> session.source.label
                GalleryMode.FAVORITES -> "收藏"
                GalleryMode.RECENTS -> "最近"
            }
            Text(
                label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier.clip(RoundedCornerShape(999.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { onSelect(mode) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        if (session.mode != GalleryMode.SOURCE && session.entries.isNotEmpty()) {
            Text(
                "${session.entries.size} 张",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
            )
        }
    }
}

@Composable
private fun GalleryGrid(session: GallerySession, onOpen: (Int) -> Unit) {
    val entries = session.entries
    LazyVerticalGrid(
        columns = GridCells.Adaptive(108.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(entries.size) { index ->
            val entry = entries[index]
            Thumbnail(entry, session.isFavorite(entry)) { onOpen(index) }
        }
    }
}

@Composable
private fun Thumbnail(entry: GalleryEntry, favorite: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = onClick),
    ) {
        GalleryImage(entry.url, Modifier.fillMaxSize())
        if (favorite) {
            Icon(
                Icons.Rounded.Star,
                "已收藏",
                tint = Color(0xFFFFCC00),
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(16.dp),
            )
        }
        Text(
            entry.title,
            fontSize = 11.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun EmptyHint(session: GallerySession) {
    val message = session.error ?: when (session.source) {
        GallerySource.LOCAL -> if (session.hasSource) "这个目录里没有图片" else "点右上角选择图片目录"
        GallerySource.WEB -> if (session.hasSource) "没有找到图片" else "在上面输入一个含图片的网页地址"
    }
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Rounded.PhotoLibrary,
                null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                modifier = Modifier.size(44.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(message, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        }
    }
}

@Composable
private fun ImageViewer(
    session: GallerySession,
    startPage: Int,
    bottomPadding: Dp,
    onPageChanged: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val entries = session.entries
    val pagerState = rememberPagerState(initialPage = startPage, pageCount = { entries.size })
    val current = clampPage(pagerState.currentPage, entries.size)
    var favorite by remember(current) { mutableStateOf(session.isFavorite(entries[current])) }
    var toast by remember(entries) { mutableStateOf<String?>(null) }

    BackHandler { onClose() }

    LaunchedEffect(current) {
        onPageChanged(current)
        session.recordRecent(entries[current])
        session.prefetch(entries, current)
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize().padding(bottom = bottomPadding)) { page ->
            val entry = entries[page]
            val zoom = remember(page) { ZoomState() }
            Box(Modifier.fillMaxSize().zoomable(zoom), contentAlignment = Alignment.Center) {
                GalleryImage(
                    entry.url,
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offsetX
                        translationY = zoom.offsetY
                    },
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ViewerIcon(Icons.Rounded.Close, "关闭", onClick = onClose)
            Spacer(Modifier.weight(1f))
            Text("${current + 1} / ${entries.size}", fontSize = 13.sp, color = Color.White.copy(alpha = 0.85f))
            Spacer(Modifier.weight(1f))
            ViewerIcon(
                if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                if (favorite) "取消收藏" else "收藏",
                tint = if (favorite) Color(0xFFFFCC00) else Color.White,
            ) {
                val added = session.toggleFavorite(entries[current])
                favorite = added
                toast = if (added) "已收藏" else "已取消收藏"
            }
        }
        toast?.let { text ->
            Text(
                text,
                fontSize = 12.sp,
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.18f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ViewerIcon(
    icon: ImageVector,
    description: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** 统一走 SingletonAsyncImage，缩略图裁切、大图完整显示。 */
@Composable
internal fun GalleryImage(url: String, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop) {
    coil3.compose.AsyncImage(
        model = url,
        contentDescription = null,
        modifier = modifier,
        placeholder = null,
        error = null,
        contentScale = contentScale,
    )
}

/**
 * 双指缩放 + 放大后拖动。宿主的 SDK 没有导出 detectTransformGestures，
 * 这里直接用导出的 PointerEvent 计算两指距离与中心点位移。
 */
internal class ZoomState {
    var scale by mutableStateOf(1f)
        private set
    var offsetX by mutableStateOf(0f)
        private set
    var offsetY by mutableStateOf(0f)
        private set

    fun apply(factor: Float, pan: Offset, viewportWidth: Int, viewportHeight: Int) {
        val next = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        scale = next
        val maxX = (next - 1f) * viewportWidth / 2f
        val maxY = (next - 1f) * viewportHeight / 2f
        offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
        offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
        if (next <= MIN_SCALE) {
            offsetX = 0f
            offsetY = 0f
        }
    }

    private companion object {
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 4f
    }
}

private fun Modifier.zoomable(zoom: ZoomState): Modifier = pointerInput(zoom) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.size >= 2) {
                val first = pressed[0]
                val second = pressed[1]
                val previousDistance = (first.previousPosition - second.previousPosition).getDistance()
                val distance = (first.position - second.position).getDistance()
                val factor = if (previousDistance > 1f) distance / previousDistance else 1f
                val previousCenter = (first.previousPosition + second.previousPosition) / 2f
                val center = (first.position + second.position) / 2f
                zoom.apply(factor, center - previousCenter, size.width, size.height)
                pressed.forEach { it.consume() }
            } else if (pressed.size == 1 && zoom.scale > 1f) {
                val change = pressed[0]
                zoom.apply(1f, change.position - change.previousPosition, size.width, size.height)
                change.consume()
            }
        }
    }
}
