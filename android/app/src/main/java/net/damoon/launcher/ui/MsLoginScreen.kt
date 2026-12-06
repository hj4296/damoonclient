package net.damoon.launcher.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import net.damoon.launcher.core.Accounts

private enum class LoginProblem { REDIRECT, CLIENT }

/**
 * 앱 안 Microsoft 로그인 화면
 * Microsoft 의 로그인 페이지를 그대로 띄우므로 아이디·비밀번호(와 2단계 인증)를 여기서 입력합니다.
 * 앱은 비밀번호를 보지 않고, 로그인이 끝나 돌아오는 주소에서 인증 코드만 받습니다.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MsLoginScreen(
    url: String,
    busy: Boolean,
    onRedirect: (String) -> Unit,
    onCancel: () -> Unit,
    onUseCode: () -> Unit,
) {
    var loading by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<LoginProblem?>(null) }
    val redirect by rememberUpdatedState(onRedirect)

    BackHandler(onBack = onCancel)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Microsoft 로그인", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "아이디(이메일)와 비밀번호를 입력하세요",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onCancel) { Text("취소") }
            }
            if (loading && !busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!busy) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            // 매번 새로 로그인하도록 이전 로그인 기록을 지움 (다른 계정 추가 가능)
                            CookieManager.getInstance().removeAllCookies(null)
                            WebStorage.getInstance().deleteAllData()
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.setSupportMultipleWindows(false)
                                webViewClient = object : WebViewClient() {
                                    var done = false

                                    fun catchRedirect(view: WebView, target: String): Boolean {
                                        if (!Accounts.isRedirect(target)) return false
                                        if (!done) {
                                            done = true
                                            view.stopLoading()
                                            redirect(target)
                                        }
                                        return true
                                    }

                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                        catchRedirect(view, request.url.toString())

                                    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                        loading = true
                                        catchRedirect(view, url)
                                    }

                                    override fun onPageFinished(view: WebView, url: String) {
                                        loading = false
                                        if (done) return
                                        // Azure 앱 설정 문제로 Microsoft 가 오류 페이지를 보여 주는 경우 안내
                                        view.evaluateJavascript("(document.body && document.body.innerText || '').slice(0, 6000)") { text ->
                                            problem = when {
                                                "AADSTS50011" in text || "redirect_uri" in text -> LoginProblem.REDIRECT
                                                "AADSTS700016" in text || "unauthorized_client" in text -> LoginProblem.CLIENT
                                                else -> problem
                                            }
                                        }
                                    }
                                }
                                loadUrl(url)
                            }
                        },
                        onRelease = { it.stopLoading(); it.destroy() },
                    )
                } else {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("마인크래프트 계정을 확인하는 중…")
                    }
                }

                problem?.let { p ->
                    Card(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp)) {
                        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Azure 앱 설정이 필요해요", fontWeight = FontWeight.SemiBold)
                            Text(
                                when (p) {
                                    LoginProblem.REDIRECT ->
                                        "Azure Portal → 앱 등록 → 내 앱 → 인증 → '플랫폼 추가' → '모바일 및 데스크톱 애플리케이션' 에서 아래 주소를 체크(또는 입력)하고 저장하세요.\n${Accounts.REDIRECT_URI}"
                                    LoginProblem.CLIENT ->
                                        "Client ID 를 찾을 수 없거나 개인 Microsoft 계정용 앱이 아니에요. 설정 탭의 Client ID 를 확인하세요."
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onUseCode) { Text("코드로 로그인하기") }
                                OutlinedButton(onClick = onCancel) { Text("닫기") }
                            }
                        }
                    }
                }
            }
        }
    }
}
