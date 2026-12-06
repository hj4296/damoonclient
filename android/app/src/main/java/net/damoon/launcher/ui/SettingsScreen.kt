@file:OptIn(ExperimentalLayoutApi::class)

package net.damoon.launcher.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import net.damoon.launcher.core.Paths
import net.damoon.launcher.core.Renderer
import net.damoon.launcher.core.Settings
import java.io.File

@Composable
fun SettingsScreen(vm: MainViewModel, state: UiState, modifier: Modifier) {
    val ctx = LocalContext.current
    var clientId by remember { mutableStateOf(Settings.clientId) }
    var scale by remember { mutableFloatStateOf(Settings.renderScale) }
    var sens by remember { mutableFloatStateOf(Settings.sensitivity) }
    var opacity by remember { mutableFloatStateOf(Settings.controlsOpacity) }
    var btnScale by remember { mutableFloatStateOf(Settings.buttonScale) }
    var renderer by remember { mutableStateOf(Settings.defaultRenderer) }
    var snapshots by remember { mutableStateOf(Settings.showSnapshots) }
    var showLog by remember { mutableStateOf<File?>(null) }

    val pickRenderer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importRenderer { dest ->
            ctx.contentResolver.openInputStream(uri)!!.use { input -> dest.outputStream().use { input.copyTo(it) } }
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("설정", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Section("Microsoft 로그인") {
            OutlinedTextField(
                value = clientId,
                onValueChange = { clientId = it; Settings.clientId = it },
                label = { Text("Client ID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Azure Portal → 앱 등록 → 새 등록(개인 Microsoft 계정만) → 인증에서 '퍼블릭 클라이언트 흐름 허용: 예' → " +
                    "개요의 애플리케이션(클라이언트) ID 를 넣으세요. Minecraft API 사용 승인(aka.ms/mce-reviewappid)을 받은 ID 여야 합니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Section("화면") {
            Text("렌더링 해상도: ${(scale * 100).toInt()}% (낮출수록 빠름)")
            Slider(value = scale, onValueChange = { scale = it; Settings.renderScale = it }, valueRange = 0.3f..1f)
            Text("기본 렌더러")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Renderer.entries.forEach { r ->
                    FilterChip(selected = renderer == r, onClick = { renderer = r; Settings.defaultRenderer = r }, label = { Text(r.label.substringBefore(" (")) })
                }
            }
            Text(
                "1.13 ~ 1.16 은 GL4ES, 1.17 이상은 OpenGL 3.2 를 지원하는 렌더러(MobileGlues 등)가 필요합니다. " +
                    "렌더러 .so 파일을 직접 넣을 수도 있어요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { pickRenderer.launch(arrayOf("*/*")) }) { Text("렌더러 파일(.so) 넣기") }
        }

        Section("터치 조작") {
            Text("시점 감도: ${"%.1f".format(sens)}")
            Slider(value = sens, onValueChange = { sens = it; Settings.sensitivity = it }, valueRange = 0.2f..3f)
            Text("버튼 투명도: ${(opacity * 100).toInt()}%")
            Slider(value = opacity, onValueChange = { opacity = it; Settings.controlsOpacity = it }, valueRange = 0.1f..1f)
            Text("버튼 크기: ${(btnScale * 100).toInt()}%")
            Slider(value = btnScale, onValueChange = { btnScale = it; Settings.buttonScale = it }, valueRange = 0.6f..1.6f)
            Text(
                "게임 중: 왼쪽 아래 조이스틱으로 이동(끝까지 밀면 달리기), 빈 곳을 끌면 시점 회전, 짧게 탭하면 공격, 길게 누르면 부수기, 핫바를 탭하면 슬롯 선택.\n" +
                    "메뉴에서: 탭 = 클릭, 길게 누르기 = 오른쪽 클릭, 두 손가락 위아래 = 스크롤. 키보드·마우스를 연결하면 그대로 쓸 수 있어요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Section("버전 목록") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("스냅샷도 표시", modifier = Modifier.weight(1f))
                Switch(checked = snapshots, onCheckedChange = { snapshots = it; Settings.showSnapshots = it })
            }
        }

        Section("부품 상태") {
            state.components.forEach { c ->
                Row {
                    Text(if (c.ok) "✓ " else "✗ ", color = if (c.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Column {
                        Text(c.name)
                        Text(c.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        Section("로그 · 폴더") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showLog = Paths.gameLogFile }) { Text("게임 로그 보기") }
                OutlinedButton(onClick = { showLog = File(Paths.logs, "launch_args.txt") }) { Text("실행 인자 보기") }
            }
            Text(
                "게임 폴더(모드·월드): ${Paths.instances.absolutePath}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    showLog?.let { file ->
        val text = remember(file) {
            if (!file.isFile) "아직 기록이 없습니다." else file.readLines().takeLast(400).joinToString("\n")
        }
        AlertDialog(
            onDismissRequest = { showLog = null },
            title = { Text(file.name) },
            text = {
                SelectionContainer {
                    Text(
                        text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState(Int.MAX_VALUE)),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showLog = null }) { Text("닫기") } },
            dismissButton = {
                TextButton(onClick = {
                    if (file.isFile) {
                        val shareFile = File(Paths.logs, "share-${file.name}.txt").also { file.copyTo(it, overwrite = true) }
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", shareFile)
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(send, "로그 공유"))
                    }
                }) { Text("공유") }
            },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}
