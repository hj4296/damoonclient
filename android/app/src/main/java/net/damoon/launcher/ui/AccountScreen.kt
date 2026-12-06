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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.damoon.launcher.core.Settings

@Composable
fun AccountScreen(vm: MainViewModel, state: UiState, modifier: Modifier, onGoSettings: () -> Unit) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("계정", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        Text(
            "Minecraft: Java Edition 정품 Microsoft 계정으로 로그인합니다. 데스크톱 다문 클라이언트와 같은 Client ID 를 쓰면 됩니다.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (Settings.clientId.isBlank()) {
            NoticeCard("먼저 설정 탭에서 Microsoft Client ID 를 입력하세요.", "설정으로 이동", onGoSettings)
        }

        state.accounts.forEach { a ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = state.selectedAccount == a.uuid, onClick = { vm.selectAccount(a.uuid) })
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontWeight = FontWeight.SemiBold)
                        Text(if (a.refreshToken != null) "로그인됨" else "다시 로그인 필요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { vm.removeAccount(a.uuid) }) { Icon(Icons.Filled.Delete, "삭제") }
                }
            }
        }

        Button(
            onClick = vm::startLogin,
            enabled = !state.loginRunning && Settings.clientId.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Microsoft 계정 추가") }
    }

    if (state.loginRunning) {
        LoginDialog(state, onCancel = vm::cancelLogin)
    }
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
