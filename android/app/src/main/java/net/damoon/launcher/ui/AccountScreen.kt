package net.damoon.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import net.damoon.launcher.core.Accounts
import net.damoon.launcher.core.Settings

@Composable
fun AccountScreen(vm: MainViewModel, state: UiState, modifier: Modifier, onGoSettings: () -> Unit) {
    var showOffline by remember { mutableStateOf(false) }
    val hasClientId = Settings.clientId.isNotBlank()

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("계정", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        Text(
            "Minecraft: Java Edition 정품 Microsoft 계정으로 로그인하거나, 오프라인 계정으로 혼자 플레이할 수 있어요.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        state.accounts.forEach { a ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = state.selectedAccount == a.uuid, onClick = { vm.selectAccount(a.uuid) })
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                a.offline -> "오프라인 계정 · 멀티플레이 불가"
                                a.refreshToken != null -> "Microsoft 계정 · 로그인됨"
                                else -> "Microsoft 계정 · 다시 로그인 필요"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { vm.removeAccount(a.uuid) }) { Icon(Icons.Filled.Delete, "삭제") }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Microsoft 계정", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Microsoft 로그인 화면이 앱 안에 열려요. 아이디(이메일)와 비밀번호만 입력하면 됩니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!hasClientId) {
                    NoticeCard("먼저 설정 탭에서 Microsoft Client ID 를 입력하세요.", "설정으로 이동", onGoSettings)
                }
                Button(
                    onClick = vm::startWebLogin,
                    enabled = !state.loginRunning && hasClientId,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Microsoft 계정으로 로그인") }
                TextButton(
                    onClick = vm::startLogin,
                    enabled = !state.loginRunning && hasClientId,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("다른 기기에서 코드로 로그인") }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("오프라인 계정", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "로그인 없이 이름만으로 혼자 플레이해요. 서버 접속(멀티플레이)은 할 수 없고, 1.16 이상 버전에서만 실행돼요. " +
                        "스킨은 설정 탭의 '오프라인 스킨' 에서 바꿀 수 있어요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { showOffline = true }, modifier = Modifier.fillMaxWidth()) { Text("오프라인 계정 추가") }
            }
        }
    }

    if (state.loginRunning) {
        LoginDialog(state, onCancel = vm::cancelLogin)
    }
    if (showOffline) {
        OfflineDialog(onAdd = { name -> if (vm.addOfflineAccount(name)) showOffline = false }, onDismiss = { showOffline = false })
    }
}

@Composable
private fun OfflineDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    val valid = Accounts.isValidOfflineName(name.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("오프라인 계정 추가") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(16) },
                    label = { Text("이름") },
                    singleLine = true,
                    isError = name.isNotEmpty() && !valid,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "영문·숫자·밑줄(_)로 3~16자. 멀티플레이는 할 수 없어요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (name.isNotEmpty() && !valid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(name) }, enabled = valid) { Text("추가") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

@Composable
private fun LoginDialog(state: UiState, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    val dc = state.deviceCode
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Microsoft 로그인") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (dc == null) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(8.dp))
                    Text("코드를 받는 중…")
                } else {
                    Text("아래 코드를 로그인 페이지에 입력하세요")
                    Spacer(Modifier.height(12.dp))
                    Text(dc.userCode, fontSize = 32.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("code", dc.userCode))
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dc.verificationUri)))
                    }) { Text("코드 복사하고 로그인 페이지 열기") }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.height(20.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("  승인을 기다리는 중…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text("취소") } },
    )
}
