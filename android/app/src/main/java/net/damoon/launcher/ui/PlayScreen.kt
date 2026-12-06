@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package net.damoon.launcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import net.damoon.launcher.core.Components
import net.damoon.launcher.core.Instance
import net.damoon.launcher.core.Loader
import net.damoon.launcher.core.Renderer
import net.damoon.launcher.core.Settings
import net.damoon.launcher.core.Versions

@Composable
fun PlayScreen(vm: MainViewModel, state: UiState, modifier: Modifier, onGoAccounts: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Instance?>(null) }
    var deleting by remember { mutableStateOf<Instance?>(null) }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.padding(top = 20.dp, bottom = 4.dp)) {
                    Text("Damoon Client", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    val acc = state.accounts.firstOrNull { it.uuid == state.selectedAccount }
                    Text(
                        when {
                            acc == null -> "계정이 없습니다"
                            acc.offline -> "${acc.name} (오프라인) 계정으로 플레이 · 멀티플레이 불가"
                            else -> "${acc.name} 계정으로 플레이"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.accounts.isEmpty()) {
                item {
                    NoticeCard("계정을 추가해야 플레이할 수 있어요. Microsoft 계정이나 오프라인 계정을 추가하세요.", "계정 추가", onGoAccounts)
                }
            }
            val missing = state.components.filter { !it.ok && (it.name.startsWith("자바") || it.name.startsWith("LWJGL")) }
            if (missing.isNotEmpty()) {
                item {
                    NoticeCard("이 설치 파일에는 게임 실행 부품(${missing.joinToString { it.name }})이 없습니다. 깃허브 자동 빌드로 만든 설치 파일을 사용하세요.", null, null)
                }
            }
            state.progress?.let { p ->
                item { ProgressCard(p.label, p.done, p.total, onCancel = vm::cancelPlay) }
            }
            if (state.instances.isEmpty()) {
                item {
                    Text(
                        "아래 '새 인스턴스' 버튼으로 마인크래프트 버전을 추가하세요.\n지원 버전: 1.13 ~ 1.21.11",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            items(state.instances, key = { it.id }) { inst ->
                InstanceCard(
                    inst = inst,
                    busy = state.busyInstance == inst.id,
                    anyBusy = state.busyInstance != null,
                    onPlay = { vm.play(inst) },
                    onVerify = { vm.play(inst, verify = true) },
                    onEdit = { editing = inst },
                    onDelete = { deleting = inst },
                )
            }
            item { Spacer(Modifier.height(88.dp)) }
        }
        ExtendedFloatingActionButton(
            onClick = { creating = true; vm.loadVersions() },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("새 인스턴스") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (creating) {
        NewInstanceDialog(vm, state, onDismiss = { creating = false })
    }
    editing?.let { inst ->
        EditInstanceDialog(inst, onDismiss = { editing = null }, onSave = { vm.updateInstance(it); editing = null })
    }
    deleting?.let { inst ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("인스턴스 삭제") },
            text = { Text("'${inst.name}'과 그 안의 월드·모드·설정을 모두 삭제할까요?") },
            confirmButton = { TextButton(onClick = { vm.deleteInstance(inst); deleting = null }) { Text("삭제") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("취소") } },
        )
    }
}

@Composable
fun NoticeCard(text: String, action: String?, onAction: (() -> Unit)?) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp)) {
            Text(text)
            if (action != null && onAction != null) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onAction) { Text(action) }
            }
        }
    }
}

@Composable
private fun ProgressCard(label: String, done: Int, total: Int, onCancel: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (total > 0) "$label  $done / $total" else label,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) { Text("취소") }
            }
            if (total > 0) {
                LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun InstanceCard(
    inst: Instance,
    busy: Boolean,
    anyBusy: Boolean,
    onPlay: () -> Unit,
    onVerify: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(inst.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${inst.mc} · ${inst.loader.label} · ${inst.memoryMb}MB · ${inst.renderer.label.substringBefore(" (")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (busy) {
                CircularProgressIndicator(Modifier.padding(12.dp).width(28.dp))
            } else {
                Button(onClick = onPlay, enabled = !anyBusy) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(4.dp))
                    Text("플레이")
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "더보기") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("설정 편집") }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text("파일 검증 후 실행") }, enabled = !anyBusy, onClick = { menu = false; onVerify() })
                    DropdownMenuItem(text = { Text("삭제") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

@Composable
private fun RendererChips(selected: Renderer, onSelect: (Renderer) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Renderer.entries.forEach { r ->
            val available = Components.rendererAvailable(r)
            FilterChip(
                selected = selected == r,
                onClick = { onSelect(r) },
                enabled = available,
                label = { Text(r.label.substringBefore(" (")) },
            )
        }
    }
}

@Composable
private fun MemorySlider(value: Int, onChange: (Int) -> Unit) {
    val max = (Settings.deviceMemoryMb() * 0.6f).toInt().coerceAtLeast(1536) / 256 * 256
    Text("메모리: ${value}MB", style = MaterialTheme.typography.labelLarge)
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange((it / 256).toInt() * 256) },
        valueRange = 768f..max.toFloat(),
    )
}

@Composable
private fun NewInstanceDialog(vm: MainViewModel, state: UiState, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var version by remember { mutableStateOf<String?>(null) }
    var loader by remember { mutableStateOf(Loader.VANILLA) }
    var memory by remember { mutableStateOf(Settings.recommendedMemoryMb()) }
    var renderer by remember { mutableStateOf(Settings.defaultRenderer) }
    var picking by remember { mutableStateOf(false) }

    // 기본 선택: 지원 범위의 최신 정식 버전
    LaunchedEffect(state.versions) {
        if (version == null) version = state.versions.firstOrNull { it.type == "release" && Versions.isSupported(it, state.versionFloorTime) }?.id
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("새 인스턴스") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("이름 (비워 두면 자동)") }, singleLine = true)
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.versionsLoading) "버전 목록 불러오는 중…" else "버전: ${version ?: "선택"}")
                }
                Text("모드 로더", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Loader.entries.forEach { l ->
                        FilterChip(selected = loader == l, onClick = { loader = l }, label = { Text(l.label) })
                    }
                }
                MemorySlider(memory) { memory = it }
                Text("렌더러", style = MaterialTheme.typography.labelLarge)
                RendererChips(renderer) { renderer = it }
            }
        },
        confirmButton = {
            TextButton(enabled = version != null, onClick = {
                vm.createInstance(name.trim(), version!!, loader, memory, renderer)
                onDismiss()
            }) { Text("만들기") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )

    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("마인크래프트 버전") },
            text = {
                if (state.versionsLoading) {
                    CircularProgressIndicator()
                } else {
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(state.versions, key = { it.id }) { v ->
                            val ok = Versions.isSupported(v, state.versionFloorTime)
                            Column(
                                Modifier.fillMaxWidth()
                                    .clickable(enabled = ok) { version = v.id; picking = false }
                                    .padding(vertical = 10.dp),
                            ) {
                                Text(
                                    v.id + if (v.type == "snapshot") "  (스냅샷)" else "",
                                    color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    fontWeight = if (v.id == version) FontWeight.Bold else FontWeight.Normal,
                                )
                                if (!ok) Text("아직 안드로이드에서 지원하지 않음", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("닫기") } },
        )
    }
}

@Composable
private fun EditInstanceDialog(inst: Instance, onDismiss: () -> Unit, onSave: (Instance) -> Unit) {
    var name by remember { mutableStateOf(inst.name) }
    var memory by remember { mutableStateOf(inst.memoryMb) }
    var renderer by remember { mutableStateOf(inst.renderer) }
    var jvmArgs by remember { mutableStateOf(inst.jvmArgs) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("인스턴스 설정") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("이름") }, singleLine = true)
                Text("${inst.mc} · ${inst.loader.label}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                MemorySlider(memory) { memory = it }
                Text("렌더러", style = MaterialTheme.typography.labelLarge)
                RendererChips(renderer) { renderer = it }
                OutlinedTextField(
                    value = jvmArgs,
                    onValueChange = { jvmArgs = it },
                    label = { Text("추가 JVM 인자 (고급)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                )
                Text("게임 폴더: ${inst.dir.absolutePath}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(inst.copy(name = name.ifBlank { inst.name }, memoryMb = memory, renderer = renderer, jvmArgs = jvmArgs.trim())) }) { Text("저장") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
