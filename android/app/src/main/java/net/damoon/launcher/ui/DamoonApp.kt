package net.damoon.launcher.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private data class Tab(val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("플레이", Icons.Filled.PlayArrow),
    Tab("계정", Icons.Filled.Person),
    Tab("설정", Icons.Filled.Settings),
)

@Composable
fun DamoonApp(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    // 앱 안 Microsoft 로그인 화면은 탭 화면 전체를 덮음 (키보드 입력이 잘 되도록 별도 창 대신 같은 화면에 표시)
    state.webLoginUrl?.let { url ->
        MsLoginScreen(
            url = url,
            busy = state.webLoginBusy,
            onRedirect = vm::onWebLoginRedirect,
            onCancel = vm::cancelWebLogin,
            onUseCode = vm::switchToCodeLogin,
        )
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        val m = Modifier.padding(padding)
        when (tab) {
            0 -> PlayScreen(vm, state, m, onGoAccounts = { tab = 1 })
            1 -> AccountScreen(vm, state, m, onGoSettings = { tab = 2 })
            else -> SettingsScreen(vm, state, m)
        }
    }
}
