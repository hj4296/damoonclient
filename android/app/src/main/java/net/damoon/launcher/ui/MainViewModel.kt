package net.damoon.launcher.ui

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.damoon.launcher.core.Account
import net.damoon.launcher.core.Accounts
import net.damoon.launcher.core.Components
import net.damoon.launcher.core.DeviceCode
import net.damoon.launcher.core.Instance
import net.damoon.launcher.core.Instances
import net.damoon.launcher.core.LaunchBuilder
import net.damoon.launcher.core.Loader
import net.damoon.launcher.core.Paths
import net.damoon.launcher.core.Progress
import net.damoon.launcher.core.Renderer
import net.damoon.launcher.core.Settings
import net.damoon.launcher.core.Skins
import net.damoon.launcher.core.VersionEntry
import net.damoon.launcher.core.Versions
import net.damoon.launcher.core.WebLogin
import java.io.File

data class UiState(
    val instances: List<Instance> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val selectedAccount: String? = null,
    val versions: List<VersionEntry> = emptyList(),
    val versionsLoading: Boolean = false,
    val versionFloorTime: String? = null,
    val busyInstance: String? = null,
    val progress: Progress? = null,
    val deviceCode: DeviceCode? = null,
    val loginRunning: Boolean = false,
    /** 앱 안 Microsoft 로그인 화면에 띄울 주소 (null 이면 닫힘) */
    val webLoginUrl: String? = null,
    /** 로그인 화면이 끝난 뒤 계정 확인 중 */
    val webLoginBusy: Boolean = false,
    val components: List<Components.Status> = emptyList(),
    /** 오프라인 스킨 미리보기(얼굴). null 이면 기본 스킨 */
    val skinFace: Bitmap? = null,
    val skinSlim: Boolean = false,
)

class MainViewModel : ViewModel() {
    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    /** 게임 화면을 열라는 신호 */
    private val _launch = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val launchRequests = _launch.asSharedFlow()

    private var playJob: Job? = null
    private var loginJob: Job? = null
    private var webLogin: WebLogin? = null

    init {
        refresh()
    }

    fun toast(msg: String) {
        _messages.tryEmit(msg)
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            val store = Accounts.load()
            val selected = Accounts.selected()?.uuid
            val face = runCatching { Skins.face() }.getOrNull()
            _state.update {
                it.copy(
                    instances = Instances.list(),
                    accounts = store.accounts,
                    selectedAccount = selected,
                    components = Components.status(),
                    skinFace = face,
                    skinSlim = Settings.skinSlim,
                )
            }
        }
    }

    fun loadVersions() {
        if (_state.value.versionsLoading) return
        _state.update { it.copy(versionsLoading = true) }
        viewModelScope.launch {
            try {
                val all = Versions.list(includeSnapshots = Settings.showSnapshots)
                val floor = all.firstOrNull { it.id == Versions.MIN_SUPPORTED }?.releaseTime
                _state.update { it.copy(versions = all, versionFloorTime = floor) }
            } catch (e: Exception) {
                toast("버전 목록을 불러오지 못했습니다: ${e.message}")
            } finally {
                _state.update { it.copy(versionsLoading = false) }
            }
        }
    }

    fun createInstance(name: String, mc: String, loader: Loader, memoryMb: Int, renderer: Renderer) {
        viewModelScope.launch(Dispatchers.IO) {
            Instances.create(name, mc, loader, memoryMb, renderer)
            refresh()
        }
    }

    fun updateInstance(inst: Instance) {
        viewModelScope.launch(Dispatchers.IO) {
            Instances.update(inst)
            refresh()
        }
    }

    fun deleteInstance(inst: Instance) {
        viewModelScope.launch(Dispatchers.IO) {
            Instances.delete(inst.id)
            refresh()
            toast("'${inst.name}' 인스턴스를 삭제했습니다")
        }
    }

    /* ---------- 실행 ---------- */

    fun play(inst: Instance, verify: Boolean = false) {
        if (playJob?.isActive == true) return
        playJob = viewModelScope.launch {
            _state.update { it.copy(busyInstance = inst.id, progress = Progress("준비", 0, 0)) }
            try {
                val account = Accounts.selected() ?: throw IllegalStateException("먼저 계정 탭에서 계정을 추가하세요.")
                _state.update { it.copy(progress = Progress("계정 확인", 0, 0)) }
                val fresh = Accounts.ensureFresh(account, Settings.clientId)
                val prepared = withContext(Dispatchers.IO) {
                    LaunchBuilder.prepare(inst, fresh, verify) { p -> _state.update { it.copy(progress = p) } }
                }
                withContext(Dispatchers.IO) {
                    prepared.spec.write(Paths.launchSpecFile)
                    Paths.exitCodeFile.delete()
                    File(Paths.logs, "launch_args.txt").writeText(
                        "자바: ${prepared.spec.javaHome}\n렌더러: ${prepared.spec.rendererLib}\n\n[JVM]\n" +
                            prepared.spec.jvmArgs.joinToString("\n") + "\n\n[메인 클래스] ${prepared.spec.mainClass}\n\n[게임]\n" +
                            LaunchBuilder.redact(prepared.spec.gameArgs).joinToString("\n"),
                    )
                    File(Paths.logs, ".pending").writeText(inst.name)
                }
                _launch.tryEmit(Unit)
            } catch (e: CancellationException) {
                toast("취소했습니다")
            } catch (e: Exception) {
                toast(e.message ?: e.toString())
            } finally {
                _state.update { it.copy(busyInstance = null, progress = null) }
                refresh()
            }
        }
    }

    fun cancelPlay() {
        playJob?.cancel()
    }

    /** 게임에서 돌아왔을 때 종료 결과 확인 */
    fun checkLastExit() {
        val pending = File(Paths.logs, ".pending")
        if (!pending.isFile) return
        val name = pending.readText()
        pending.delete()
        val code = Paths.exitCodeFile.takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull()
        when {
            code == 0 -> {}
            code == null -> toast("'$name' 게임이 예기치 않게 종료되었습니다. 설정 → 게임 로그를 확인하세요.")
            else -> toast("'$name' 게임이 오류로 종료되었습니다 (코드 $code). 설정 → 게임 로그를 확인하세요.")
        }
    }

    /* ---------- 계정 ---------- */

    /** 앱 안 로그인 화면 열기 (Microsoft 로그인 페이지에서 아이디·비밀번호 입력) */
    fun startWebLogin() {
        if (_state.value.webLoginUrl != null || loginJob?.isActive == true) return
        try {
            val login = Accounts.startWebLogin(Settings.clientId)
            webLogin = login
            _state.update { it.copy(webLoginUrl = login.url, webLoginBusy = false) }
        } catch (e: Exception) {
            toast(e.message ?: "로그인 화면을 열 수 없습니다")
        }
    }

    /** 로그인 화면이 돌아올 주소로 이동함 → 코드를 토큰으로 바꾸고 계정 추가 */
    fun onWebLoginRedirect(url: String) {
        val login = webLogin ?: return
        webLogin = null
        _state.update { it.copy(webLoginBusy = true) }
        loginJob = viewModelScope.launch {
            try {
                val acc = Accounts.finishWebLogin(Settings.clientId, login, url)
                withContext(Dispatchers.IO) { Accounts.upsert(acc, select = true) }
                toast("${acc.name} 계정을 추가했습니다")
            } catch (e: CancellationException) {
                // 사용자가 취소
            } catch (e: Exception) {
                toast(e.message ?: "로그인 실패")
            } finally {
                _state.update { it.copy(webLoginUrl = null, webLoginBusy = false) }
                refresh()
            }
        }
    }

    fun cancelWebLogin() {
        webLogin = null
        loginJob?.cancel()
        _state.update { it.copy(webLoginUrl = null, webLoginBusy = false) }
    }

    /** 로그인 화면 대신 기기 코드 방식으로 */
    fun switchToCodeLogin() {
        cancelWebLogin()
        startLogin()
    }

    fun addOfflineAccount(name: String): Boolean {
        val acc = try {
            Accounts.offlineAccount(name.trim())
        } catch (e: Exception) {
            toast(e.message ?: "이름을 확인하세요")
            return false
        }
        viewModelScope.launch(Dispatchers.IO) {
            Accounts.upsert(acc, select = true)
            toast("오프라인 계정 ${acc.name} 을(를) 추가했습니다")
            refresh()
        }
        return true
    }

    /* ---------- 오프라인 스킨 ---------- */

    fun importSkin(read: () -> ByteArray) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                Skins.import(read())
                toast("스킨을 바꿨습니다. 오프라인 계정으로 실행하면 적용돼요")
            } catch (e: Exception) {
                toast(e.message ?: "스킨을 넣지 못했습니다")
            }
            refresh()
        }
    }

    fun clearSkin() {
        viewModelScope.launch(Dispatchers.IO) {
            Skins.clear()
            toast("기본 스킨으로 되돌렸습니다")
            refresh()
        }
    }

    fun setSkinSlim(slim: Boolean) {
        Settings.skinSlim = slim
        _state.update { it.copy(skinSlim = slim) }
    }

    fun startLogin() {
        if (loginJob?.isActive == true) return
        loginJob = viewModelScope.launch {
            _state.update { it.copy(loginRunning = true) }
            try {
                val dc = Accounts.startDeviceLogin(Settings.clientId)
                _state.update { it.copy(deviceCode = dc) }
                val acc = Accounts.pollDeviceLogin(Settings.clientId, dc)
                withContext(Dispatchers.IO) { Accounts.upsert(acc, select = true) }
                toast("${acc.name} 계정을 추가했습니다")
            } catch (e: CancellationException) {
                // 사용자가 취소
            } catch (e: Exception) {
                toast(e.message ?: "로그인 실패")
            } finally {
                _state.update { it.copy(deviceCode = null, loginRunning = false) }
                refresh()
            }
        }
    }

    fun cancelLogin() {
        loginJob?.cancel()
    }

    fun selectAccount(uuid: String) {
        viewModelScope.launch(Dispatchers.IO) {
            Accounts.select(uuid)
            refresh()
        }
    }

    fun removeAccount(uuid: String) {
        viewModelScope.launch(Dispatchers.IO) {
            Accounts.remove(uuid)
            refresh()
        }
    }

    /* ---------- 렌더러 파일 ---------- */

    fun importRenderer(copy: (File) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val f = Components.customRendererFile
                f.parentFile?.mkdirs()
                copy(f)
                toast("렌더러 파일을 넣었습니다")
            } catch (e: Exception) {
                toast("렌더러 파일을 넣지 못했습니다: ${e.message}")
            }
            refresh()
        }
    }
}
