package net.damoon.launcher.game

import android.view.Surface

/** libdamoon.so (네이티브 실행 엔진) 연결 */
object NativeBridge {
    init {
        System.loadLibrary("damoon")
    }

    @JvmStatic external fun redirectLog(path: String): Boolean
    @JvmStatic external fun setenv(name: String, value: String)
    /** 실패한 라이브러리 목록(없으면 null) */
    @JvmStatic external fun preload(paths: Array<String>): String?
    @JvmStatic external fun updateLibraryPath(path: String)
    @JvmStatic external fun setRenderer(lib: String?, glesMajor: Int)
    @JvmStatic external fun setSurface(surface: Surface?, width: Int, height: Int)
    @JvmStatic external fun setRefreshRate(rate: Int)

    @JvmStatic external fun sendKey(key: Int, scancode: Int, action: Int, mods: Int)
    @JvmStatic external fun sendChar(codepoint: Int, mods: Int)
    @JvmStatic external fun sendMouseButton(button: Int, action: Int, mods: Int)
    @JvmStatic external fun sendCursorPos(x: Float, y: Float)
    @JvmStatic external fun sendCursorDelta(dx: Float, dy: Float)
    @JvmStatic external fun sendScroll(dx: Float, dy: Float)
    @JvmStatic external fun sendFocus(focused: Boolean)
    @JvmStatic external fun requestClose()

    @JvmStatic external fun isCursorGrabbed(): Boolean
    @JvmStatic external fun isGameWindowReady(): Boolean
    @JvmStatic external fun setClipboardText(text: String?)
    @JvmStatic external fun takeCopiedText(): String?

    @JvmStatic external fun startGame(
        javaHome: String,
        jvmArgs: Array<String>,
        mainClass: String,
        gameArgs: Array<String>,
        workDir: String,
        exitFile: String,
    ): Boolean
}
