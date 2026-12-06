package net.damoon.launcher.game

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import net.damoon.launcher.core.LaunchSpec
import net.damoon.launcher.core.Paths
import net.damoon.launcher.core.Settings
import java.io.File

/**
 * 게임 화면 (별도 :game 프로세스)
 * 런처가 써 둔 launch.json 을 읽어 자바 가상 머신을 띄우고, 화면과 입력을 네이티브 엔진에 연결합니다.
 * 게임이 끝나면(System.exit) 이 프로세스가 통째로 종료되고 런처 화면으로 돌아갑니다.
 */
class GameActivity : Activity(), SurfaceHolder.Callback {

    private lateinit var spec: LaunchSpec
    private lateinit var surfaceView: SurfaceView
    private lateinit var controls: ControlsView
    private val handler = Handler(Looper.getMainLooper())
    private var started = false
    private var renderW = 0
    private var renderH = 0
    private var lastClipboard: String? = null
    private var mouseCaptured = false
    private var usingMouse = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        spec = try {
            LaunchSpec.read(Paths.launchSpecFile)
        } catch (e: Exception) {
            Log.e(TAG, "실행 정보를 읽을 수 없습니다", e)
            finish()
            return
        }

        // 네이티브 엔진 준비: 로그 → 환경 변수 → 라이브러리 → 렌더러
        NativeBridge.redirectLog(Paths.gameLogFile.absolutePath)
        println("[Damoon] ${spec.title} (${spec.mcVersion}) 실행 준비")
        for ((k, v) in spec.env) NativeBridge.setenv(k, v)
        NativeBridge.updateLibraryPath(spec.linkerPath)
        NativeBridge.preload(spec.preload.toTypedArray())?.let { println("[Damoon] 미리 불러오기 실패:\n$it") }
        NativeBridge.setRenderer(spec.rendererLib, spec.glesMajor)
        NativeBridge.setRefreshRate(currentRefreshRate())

        surfaceView = SurfaceView(this)
        controls = ControlsView(
            this,
            opacity = Settings.controlsOpacity,
            buttonScale = Settings.buttonScale,
            sensitivity = Settings.sensitivity,
            onKeyboardRequest = ::showKeyboard,
            readGuiScale = ::readGuiScale,
        )
        val root = FrameLayout(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(controls, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)

        // 렌더 해상도: 화면 크기 × 설정 비율 (낮을수록 빠름). SurfaceView 가 화면 크기로 늘려 보여 줌
        val (sw, sh) = screenSizeLandscape()
        renderW = ((sw * spec.renderScale).toInt() / 2) * 2
        renderH = ((sh * spec.renderScale).toInt() / 2) * 2
        surfaceView.holder.setFixedSize(renderW, renderH)
        surfaceView.holder.addCallback(this)

        // 마우스(실제 장치) 입력
        surfaceView.setOnGenericMotionListener { _, e -> onMouseEvent(e) }
        controls.setOnGenericMotionListener { _, e -> onMouseEvent(e) }
        controls.setOnCapturedPointerListener { _, e -> onCapturedPointer(e) }

        hideSystemBars()
        handler.post(tick)
    }

    private fun currentRefreshRate(): Int {
        val d = if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        return d?.refreshRate?.toInt() ?: 60
    }

    private fun screenSizeLandscape(): Pair<Int, Int> {
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
            val b = windowManager.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val m = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(m)
            m.widthPixels to m.heightPixels
        }
        return if (w >= h) w to h else h to w
    }

    /** options.txt 의 guiScale (핫바 위치 계산용, 0 = 자동) */
    private fun readGuiScale(): Int = runCatching {
        File(spec.workDir, "options.txt").readLines().firstOrNull { it.startsWith("guiScale:") }
            ?.substringAfter(':')?.trim()?.toInt() ?: 0
    }.getOrDefault(0)

    /* ---------- 화면 ---------- */

    override fun surfaceCreated(holder: SurfaceHolder) {}

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        NativeBridge.setSurface(holder.surface, width, height)
        controls.setRenderSize(width, height)
        if (!started) {
            started = true
            startGame()
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        NativeBridge.setSurface(null, 0, 0)
    }

    private fun startGame() {
        println("[Damoon] 렌더 해상도 ${renderW}x$renderH, 렌더러 ${spec.rendererLib ?: "시스템 GLES"}")
        val ok = NativeBridge.startGame(
            spec.javaHome,
            spec.jvmArgs.toTypedArray(),
            spec.mainClass,
            spec.gameArgs.toTypedArray(),
            spec.workDir,
            Paths.exitCodeFile.absolutePath,
        )
        if (!ok) {
            println("[Damoon] 게임 스레드를 시작하지 못했습니다")
            finish()
        }
    }

    /* ---------- 주기적 동기화: 마우스 잠김 상태, 클립보드 ---------- */

    private val tick = object : Runnable {
        override fun run() {
            controls.loading = !NativeBridge.isGameWindowReady()
            val grabbed = NativeBridge.isCursorGrabbed()
            controls.grabbed = grabbed
            updatePointerCapture(grabbed)
            NativeBridge.takeCopiedText()?.let { copied ->
                lastClipboard = copied
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Minecraft", copied))
            }
            handler.postDelayed(this, 50)
        }
    }

    private fun syncClipboardIn() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text != null && text != lastClipboard) NativeBridge.setClipboardText(text)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            syncClipboardIn()
        }
    }

    override fun onResume() {
        super.onResume()
        NativeBridge.sendFocus(true)
    }

    override fun onPause() {
        NativeBridge.sendFocus(false)
        super.onPause()
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        }
    }

    private fun showKeyboard() {
        controls.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(controls, InputMethodManager.SHOW_IMPLICIT)
    }

    /* ---------- 실제 키보드 ---------- */

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // 볼륨 키는 시스템에 맡김
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) return super.dispatchKeyEvent(event)
        // 마우스 오른쪽 버튼이 '뒤로 가기'로 들어오는 기기 대응
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.source and InputDevice.SOURCE_MOUSE == InputDevice.SOURCE_MOUSE) {
            NativeBridge.sendMouseButton(Glfw.MOUSE_RIGHT, if (event.action == KeyEvent.ACTION_DOWN) Glfw.PRESS else Glfw.RELEASE, 0)
            return true
        }
        val key = Glfw.fromAndroid(event.keyCode)
        if (key < 0) return super.dispatchKeyEvent(event)
        val mods = Glfw.mods(event.metaState)
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                NativeBridge.sendKey(key, key, if (event.repeatCount > 0) Glfw.REPEAT else Glfw.PRESS, mods)
                val ch = event.getUnicodeChar(event.metaState)
                if (ch > 0 && key != Glfw.KEY_ENTER && key != Glfw.KEY_BACKSPACE && key != Glfw.KEY_TAB && key != Glfw.KEY_ESCAPE) {
                    NativeBridge.sendChar(ch, mods)
                }
            }
            KeyEvent.ACTION_UP -> NativeBridge.sendKey(key, key, Glfw.RELEASE, mods)
        }
        return true
    }

    /* ---------- 실제 마우스 ---------- */

    private var lastButtons = 0

    private fun handleButtons(state: Int) {
        val pairs = listOf(MotionEvent.BUTTON_PRIMARY to Glfw.MOUSE_LEFT, MotionEvent.BUTTON_SECONDARY to Glfw.MOUSE_RIGHT, MotionEvent.BUTTON_TERTIARY to Glfw.MOUSE_MIDDLE)
        for ((mask, b) in pairs) {
            val was = lastButtons and mask != 0
            val now = state and mask != 0
            if (was != now) NativeBridge.sendMouseButton(b, if (now) Glfw.PRESS else Glfw.RELEASE, 0)
        }
        lastButtons = state
    }

    private fun onMouseEvent(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_MOUSE != InputDevice.SOURCE_MOUSE) return false
        usingMouse = true
        when (e.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_MOVE -> {
                val x = e.x * renderW / maxOf(1, surfaceView.width)
                val y = e.y * renderH / maxOf(1, surfaceView.height)
                NativeBridge.sendCursorPos(x, y)
            }
            MotionEvent.ACTION_SCROLL -> NativeBridge.sendScroll(e.getAxisValue(MotionEvent.AXIS_HSCROLL), e.getAxisValue(MotionEvent.AXIS_VSCROLL))
            MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.ACTION_BUTTON_RELEASE -> handleButtons(e.buttonState)
        }
        return true
    }

    private fun onCapturedPointer(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_HOVER_MOVE -> {
                var dx = 0f
                var dy = 0f
                for (h in 0 until e.historySize) {
                    dx += e.getHistoricalX(h)
                    dy += e.getHistoricalY(h)
                }
                NativeBridge.sendCursorDelta(dx + e.x, dy + e.y)
                handleButtons(e.buttonState)
            }
            MotionEvent.ACTION_SCROLL -> NativeBridge.sendScroll(e.getAxisValue(MotionEvent.AXIS_HSCROLL), e.getAxisValue(MotionEvent.AXIS_VSCROLL))
            else -> handleButtons(e.buttonState)
        }
        return true
    }

    /** 게임이 마우스를 잠그면 실제 마우스도 붙잡아 상대 이동으로 받음 */
    private fun updatePointerCapture(grabbed: Boolean) {
        if (!usingMouse) return
        if (grabbed && !mouseCaptured && controls.hasWindowFocus()) {
            controls.requestFocus()
            controls.requestPointerCapture()
            mouseCaptured = true
        } else if (!grabbed && mouseCaptured) {
            controls.releasePointerCapture()
            mouseCaptured = false
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "DamoonGame"
    }
}
