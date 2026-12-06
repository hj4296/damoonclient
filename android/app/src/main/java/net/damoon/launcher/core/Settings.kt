package net.damoon.launcher.core

import android.app.ActivityManager
import android.content.Context

/** 앱 설정 (SharedPreferences) */
object Settings {
    private val prefs get() = Paths.context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var clientId: String
        get() = prefs.getString("clientId", "") ?: ""
        set(v) = prefs.edit().putString("clientId", v.trim()).apply()

    /** 렌더링 해상도 비율 (0.3 ~ 1.0). 낮출수록 빠름 */
    var renderScale: Float
        get() = prefs.getFloat("renderScale", 0.7f)
        set(v) = prefs.edit().putFloat("renderScale", v.coerceIn(0.3f, 1f)).apply()

    /** 시점 회전 감도 */
    var sensitivity: Float
        get() = prefs.getFloat("sensitivity", 1.0f)
        set(v) = prefs.edit().putFloat("sensitivity", v.coerceIn(0.2f, 3f)).apply()

    /** 화면 버튼 투명도 */
    var controlsOpacity: Float
        get() = prefs.getFloat("controlsOpacity", 0.55f)
        set(v) = prefs.edit().putFloat("controlsOpacity", v.coerceIn(0.1f, 1f)).apply()

    /** 화면 버튼 크기 배율 */
    var buttonScale: Float
        get() = prefs.getFloat("buttonScale", 1.0f)
        set(v) = prefs.edit().putFloat("buttonScale", v.coerceIn(0.6f, 1.6f)).apply()

    var defaultRenderer: Renderer
        get() = Renderer.of(prefs.getString("renderer", "auto"))
        set(v) = prefs.edit().putString("renderer", v.id).apply()

    /** 오프라인 스킨의 팔 모양: true = 얇은 팔(알렉스형), false = 보통 팔(스티브형) */
    var skinSlim: Boolean
        get() = prefs.getBoolean("skinSlim", false)
        set(v) = prefs.edit().putBoolean("skinSlim", v).apply()

    var showSnapshots: Boolean
        get() = prefs.getBoolean("showSnapshots", false)
        set(v) = prefs.edit().putBoolean("showSnapshots", v).apply()

    /** 기기 메모리(RAM)의 1/3 정도, 1~4GB 사이에서 권장값 */
    fun recommendedMemoryMb(): Int {
        val am = Paths.context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val totalMb = (info.totalMem / 1024 / 1024).toInt()
        val want = (totalMb / 3) / 256 * 256
        return want.coerceIn(1024, 4096)
    }

    fun deviceMemoryMb(): Int {
        val am = Paths.context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return (info.totalMem / 1024 / 1024).toInt()
    }
}
