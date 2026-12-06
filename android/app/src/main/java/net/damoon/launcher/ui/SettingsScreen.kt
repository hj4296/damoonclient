@file:OptIn(ExperimentalLayoutApi::class)

package net.damoon.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import net.damoon.launcher.core.Accounts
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

    val pickSkin = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importSkin { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }
    }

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
                "Azure Portal → 앱 등록 → 새 등록(개인 Microsoft 계정만) 후:\n" +
                    "1) 개요의 '애플리케이션(클라이언트) ID' 를 위에 넣기\n" +
                    "2) 인증 → '플랫폼 추가' → '모바일 및 데스크톱 애플리케이션' → 아래 주소를 체크(또는 입력)하고 저장 (앱 안 로그인 화면용)\n" +
                    "3) 인증 → '퍼블릭 클라이언트 흐름 허용: 예' (코드로 로그인용)\n" +
                    "Minecraft API 사용 승인(aka.ms/mce-reviewappid)을 받은 ID 여야 합니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SelectionContainer {
                Text(Accounts.REDIRECT_URI, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
            OutlinedButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("redirect", Accounts.REDIRECT_URI))
                vm.toast("주소를 복사했습니다")
            }) { Text("주소 복사") }
        }

        Section("오프라인 스킨") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    val face = state.skinFace
                    if (face != null) {
                        Image(
                            bitmap = face.asImageBitmap(),
                            contentDescription = "스킨 얼굴",
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(72.dp),
                        )
                    } else {
                        Text("기본", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(if (state.skinFace != null) "내 스킨 사용 중" else "기본 스킨 사용 중")
                    Text(
                        "오프라인 계정으로 실행할 때만 적용돼요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickSkin.launch(arrayOf("image/*")) }) { Text("스킨 파일 고르기") }
                if (state.skinFace != null) OutlinedButton(onClick = vm::clearSkin) { Text("기본 스킨으로") }
            }
            Text("팔 모양")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !state.skinSlim, onClick = { vm.setSkinSlim(false) }, label = { Text("보통 팔 (스티브형)") })
                FilterChip(selected = state.skinSlim, onClick = { vm.setSkinSlim(true) }, label = { Text("얇은 팔 (알렉스형)") })
            }
            Text(
                "64×64 PNG 스킨(예전 64×32 도 가능)을 고르세요. 스킨 사이트에서 받은 파일을 그대로 쓰면 돼요. " +
                    "팔 모양을 바꾸면 오프라인 계정의 고유 번호가 바뀌어, 길들인 동물이 주인을 알아보지 못할 수 있어요.",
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
