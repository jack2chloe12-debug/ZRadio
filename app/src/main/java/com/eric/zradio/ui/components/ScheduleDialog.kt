package com.eric.zradio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.eric.zradio.data.PinyinSearch
import com.eric.zradio.model.Program
import com.eric.zradio.model.ProgramList
import com.eric.zradio.model.ScheduleLane
import com.eric.zradio.model.Station
import com.eric.zradio.ui.theme.LocalRadioPalette
import kotlinx.coroutines.flow.collect

private val DAY_NAMES = listOf("一", "二", "三", "四", "五", "六", "日")

/** Multi-lane weekly programme list. Only the active lane drives auto switching. */
@Composable
fun ScheduleDialog(
    programs: List<Program>,
    lanes: List<ScheduleLane>,
    activeLaneId: Int,
    stations: List<Station>,
    favoriteIds: List<Int>,
    recentIds: List<Int>,
    playingStationId: Int?,
    playbackActive: Boolean,
    autoEnabled: Boolean,
    next: Program?,
    prefilledStation: Station?,
    focusProgramId: Int?,
    onToggleAuto: (Boolean) -> Unit,
    onSelectLane: (Int) -> Unit,
    onAddLane: (String) -> Unit,
    onRenameLane: (Int, String) -> Unit,
    onDeleteLane: (Int) -> Unit,
    onAdd: (name: String, stationId: Int, minuteOfDay: Int, daysMask: Int, laneId: Int) -> Unit,
    onUpdate: (id: Int, name: String, stationId: Int, minuteOfDay: Int, daysMask: Int, laneId: Int) -> Unit,
    onRemove: (Int) -> Unit,
    onPlay: (Station) -> Unit,
    onDismiss: () -> Unit
) {
    var editing by remember { mutableStateOf<Program?>(null) }
    var editorOpen by remember { mutableStateOf(prefilledStation != null) }
    var draftStationId by remember { mutableStateOf(prefilledStation?.id) }
    var listFocusId by remember { mutableStateOf(focusProgramId) }
    val listState = rememberLazyListState()
    var laneDialogOpen by remember { mutableStateOf(false) }
    var laneEditor by remember { mutableStateOf<ScheduleLane?>(null) }

    if (editorOpen) {
        ProgramEditorDialog(
            initial = editing,
            prefilledStationId = draftStationId,
            lanes = lanes,
            activeLaneId = activeLaneId,
            stations = stations,
            favoriteIds = favoriteIds,
            recentIds = recentIds,
            onSave = { name, stationId, minute, days, laneId ->
                val id = editing?.id
                if (id != null) onUpdate(id, name, stationId, minute, days, laneId)
                else onAdd(name, stationId, minute, days, laneId)
                editorOpen = false
                editing = null
                draftStationId = null
                listFocusId = null
            },
            onDismiss = {
                editorOpen = false
                editing = null
            }
        )
    } else {
        ProgramListDialog(
            programs = programs,
            lanes = lanes,
            activeLaneId = activeLaneId,
            stations = stations,
            playingStationId = playingStationId,
            playbackActive = playbackActive,
            autoEnabled = autoEnabled,
            next = next,
            focusProgramId = listFocusId,
            listState = listState,
            onToggleAuto = onToggleAuto,
            onSelectLane = onSelectLane,
            onAddLaneClick = {
                laneEditor = null
                laneDialogOpen = true
            },
            onEditLaneClick = {
                laneEditor = lanes.firstOrNull { it.id == activeLaneId }
                laneDialogOpen = true
            },
            onAdd = {
                editing = null
                editorOpen = true
            },
            onEdit = {
                editing = it
                editorOpen = true
            },
            onRemove = onRemove,
            onPlay = onPlay,
            onDismiss = onDismiss
        )
    }

    if (laneDialogOpen) {
        LaneEditorDialog(
            lane = laneEditor,
            canDelete = lanes.size > 1,
            onSave = { name ->
                val target = laneEditor
                if (target == null) onAddLane(name) else onRenameLane(target.id, name)
                laneDialogOpen = false
            },
            onDelete = {
                laneEditor?.let { onDeleteLane(it.id) }
                laneDialogOpen = false
            },
            onDismiss = { laneDialogOpen = false }
        )
    }
}

@Composable
private fun ProgramListDialog(
    programs: List<Program>,
    lanes: List<ScheduleLane>,
    activeLaneId: Int,
    stations: List<Station>,
    playingStationId: Int?,
    playbackActive: Boolean,
    autoEnabled: Boolean,
    next: Program?,
    focusProgramId: Int?,
    listState: LazyListState,
    onToggleAuto: (Boolean) -> Unit,
    onSelectLane: (Int) -> Unit,
    onAddLaneClick: () -> Unit,
    onEditLaneClick: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Program) -> Unit,
    onRemove: (Int) -> Unit,
    onPlay: (Station) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val byId = remember(stations) { stations.associateBy { it.id } }
    LaunchedEffect(focusProgramId, programs) {
        val index = programs.indexOfFirst { it.id == focusProgramId }
        if (index >= 0) listState.scrollToItem(index)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = palette.surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("节目单", color = palette.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = when {
                                !autoEnabled -> "自动切换已关闭 · 手动选台优先"
                                next != null -> "下一个 " + next.timeLabel + " " + ProgramList.daysLabel(next.daysMask) + " · " + displayName(next, byId)
                                else -> "当前线路暂无节目"
                            },
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Text("自动切换", color = palette.textSecondary, fontSize = 11.sp)
                    Spacer(Modifier.width(6.dp))
                    Switch(checked = autoEnabled, onCheckedChange = onToggleAuto)
                }
                if (autoEnabled) {
                    Text("后台提醒延迟跨分钟时将跳过该节目，请允许精确闹钟。", color = palette.textSecondary, fontSize = 12.sp)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        lanes.forEach { lane ->
                            OutlinedButton(
                                onClick = { onSelectLane(lane.id) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = lane.name,
                                    color = if (lane.id == activeLaneId) palette.amber else palette.textSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                    IconButton(onClick = onAddLaneClick, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Add, "新建线路", tint = palette.textSecondary, modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = onEditLaneClick, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Edit, "重命名线路", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))

                if (programs.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("当前线路还没有节目，点下面“添加节目”", color = palette.textSecondary, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                        items(programs.size) { i ->
                            val p = programs[i]
                            val station = byId[p.stationId]
                            val isPlaying = playbackActive && p.stationId == playingStationId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isPlaying || p.id == focusProgramId) palette.amberSoft else palette.card)
                                    .clickable(enabled = station != null) { station?.let(onPlay) }
                                    .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.width(58.dp)) {
                                    Text(p.timeLabel, color = palette.amber, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text(ProgramList.daysLabel(p.daysMask), color = palette.textSecondary, fontSize = 10.5.sp)
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = displayName(p, byId),
                                        color = palette.textPrimary,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = station?.name ?: "电台已删除",
                                        color = palette.textSecondary,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isPlaying) {
                                    Text("播放中", color = palette.amber, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(4.dp))
                                }
                                IconButton(onClick = { onEdit(p) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.Edit, "编辑", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { onRemove(p.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.Close, "删除", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.cardActive)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onAdd) { Text("+ 添加节目", color = palette.amber) }
                    TextButton(onClick = onDismiss) { Text("完成", color = palette.textSecondary) }
                }
            }
        }
    }
}

@Composable
private fun LaneEditorDialog(
    lane: ScheduleLane?,
    canDelete: Boolean,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRadioPalette.current
    var name by remember { mutableStateOf(lane?.name ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = if (lane == null) "新建线路" else "重命名线路",
                color = palette.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("线路名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(name) }) { Text("保存", color = palette.amber) }
        },
        dismissButton = {
            Row {
                if (lane != null && canDelete) {
                    TextButton(onClick = onDelete) { Text("删除", color = palette.coral) }
                }
                TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
            }
        }
    )
}

private fun displayName(p: Program, byId: Map<Int, Station>): String =
    p.name.ifBlank { byId[p.stationId]?.name ?: "未命名节目" }

@Composable
private fun ProgramEditorDialog(
    initial: Program?,
    prefilledStationId: Int?,
    lanes: List<ScheduleLane>,
    activeLaneId: Int,
    stations: List<Station>,
    favoriteIds: List<Int>,
    recentIds: List<Int>,
    onSave: (name: String, stationId: Int, minuteOfDay: Int, daysMask: Int, laneId: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val byId = remember(stations) { stations.associateBy { it.id } }
    var hour by remember { mutableStateOf(initial?.minuteOfDay?.div(60) ?: 19) }
    var minute by remember { mutableStateOf(initial?.minuteOfDay?.rem(60) ?: 30) }
    var daysMask by remember { mutableStateOf(initial?.daysMask ?: Program.ALL_DAYS) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var stationId by remember { mutableStateOf(initial?.stationId ?: prefilledStationId ?: stations.firstOrNull()?.id ?: 0) }
    var laneId by remember { mutableStateOf(initial?.laneId ?: activeLaneId) }
    var pickerOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val station = byId[stationId]

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = palette.surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(if (initial == null) "添加节目" else "编辑节目", color = palette.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WheelColumn(values = (0..23).toList(), selected = hour, onSelected = { hour = it })
                    Text(":", color = palette.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp))
                    WheelColumn(values = (0..59).toList(), selected = minute, onSelected = { minute = it })
                }

                Text("重复 · " + ProgramList.daysLabel(daysMask), color = palette.textSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DAY_NAMES.forEachIndexed { i, label ->
                        val on = daysMask and (1 shl i) != 0
                        OutlinedButton(
                            onClick = {
                                val nextMask = daysMask xor (1 shl i)
                                if (nextMask and Program.ALL_DAYS != 0) daysMask = nextMask
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Text(label, color = if (on) palette.amber else palette.textSecondary, fontSize = 12.sp)
                        }
                    }
                }

                Text("节目单线路", color = palette.textSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    lanes.forEach { lane ->
                        OutlinedButton(
                            onClick = { laneId = lane.id },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                        ) {
                            Text(lane.name, color = if (laneId == lane.id) palette.amber else palette.textSecondary)
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("节目名（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(onClick = { pickerOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = station?.name ?: "选择电台",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                error?.let { Text(it, color = palette.coral, fontSize = 12.sp) }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (station == null) error = "选一个可用电台"
                            else if (daysMask and Program.ALL_DAYS == 0) error = "至少选一天"
                            else if (lanes.none { it.id == laneId }) error = "选一条线路"
                            else onSave(name, stationId, hour * 60 + minute, daysMask, laneId)
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("保存", color = palette.textPrimary) }
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Text("取消", color = palette.textSecondary)
                    }
                }
            }
        }
    }

    if (pickerOpen) {
        StationPickerDialog(
            stations = stations,
            favoriteIds = favoriteIds,
            recentIds = recentIds,
            onPick = {
                stationId = it.id
                pickerOpen = false
            },
            onDismiss = { pickerOpen = false }
        )
    }
}

@Composable
private fun WheelColumn(
    values: List<Int>,
    selected: Int,
    onSelected: (Int) -> Unit
) {
    val palette = LocalRadioPalette.current
    val itemHeight = 36.dp
    val padded = remember(values) { List<Int?>(2) { null } + values.map { it as Int? } + List<Int?>(2) { null } }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = selected.coerceIn(0, values.lastIndex))
    val fling = rememberSnapFlingBehavior(state, SnapPosition.Start)
    val currentSelection by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelected)

    LaunchedEffect(selected) {
        if (!state.isScrollInProgress && state.firstVisibleItemIndex != selected) {
            state.scrollToItem(selected)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress to state.firstVisibleItemIndex }
            .collect { (scrolling, index) ->
                if (!scrolling) {
                    values.getOrNull(index)?.let { if (it != currentSelection) select(it) }
                }
            }
    }

    Box(modifier = Modifier.height(itemHeight * 5).width(72.dp)) {
        LazyColumn(
            state = state,
            flingBehavior = fling,
            modifier = Modifier.fillMaxSize()
        ) {
            items(padded.size) { i ->
                val v = padded[i]
                Box(Modifier.fillMaxWidth().height(itemHeight), contentAlignment = Alignment.Center) {
                    if (v != null) {
                        Text(
                            text = "%02d".format(v),
                            color = if (v == selected) palette.amber else palette.textSecondary,
                            fontSize = if (v == selected) 19.sp else 14.sp,
                            fontWeight = if (v == selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(itemHeight)
                .border(1.dp, palette.amber.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
        )
    }
}

@Composable
private fun StationPickerDialog(
    stations: List<Station>,
    favoriteIds: List<Int>,
    recentIds: List<Int>,
    onPick: (Station) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRadioPalette.current
    var query by remember { mutableStateOf("") }
    val byId = remember(stations) { stations.associateBy { it.id } }
    val ordered = remember(stations, favoriteIds, recentIds, query) {
        val q = query.trim()
        val favs = favoriteIds.mapNotNull { byId[it] }
        val recents = recentIds.mapNotNull { byId[it] }
        (favs + recents + stations).distinctBy { it.id }.filter { PinyinSearch.matches(it, q) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = palette.surface) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("选择电台", color = palette.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("搜索电台") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = palette.textSecondary) },
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(ordered.size) { i ->
                        val s = ordered[i]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPick(s) }
                                .padding(horizontal = 8.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.name, color = palette.textPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (favoriteIds.contains(s.id)) {
                                Text("收藏", color = palette.amber, fontSize = 10.5.sp)
                            } else if (recentIds.contains(s.id)) {
                                Text("最近", color = palette.textSecondary, fontSize = 10.5.sp)
                            }
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("取消", color = palette.textSecondary)
                }
            }
        }
    }
}
