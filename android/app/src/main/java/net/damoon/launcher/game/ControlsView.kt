package net.damoon.launcher.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * 게임 화면 위에 그리는 터치 조작
 *
 * 시점 조작 모드(마우스 잠김):
 *   - 왼쪽 아래 조이스틱: 이동 (끝까지 밀면 달리기)
 *   - 빈 곳 드래그: 시점 회전 / 짧게 탭: 공격 / 길게 누르기: 부수기
 *   - 핫바 탭: 슬롯 선택
 *   - 버튼: 점프, 웅크리기, 사용, 공격, 인벤토리, 채팅, 버리기, 시점 전환, 목록, 메뉴, 키보드
 * 메뉴 모드(마우스 풀림):
 *   - 손가락 위치 = 마우스 위치, 탭 = 왼쪽 클릭, 길게 누르기 = 오른쪽 클릭, 두 손가락 = 스크롤
 */
@SuppressLint("ViewConstructor")
class ControlsView(
    context: Context,
    private val opacity: Float,
    private val buttonScale: Float,
    private val sensitivity: Float,
    private val onKeyboardRequest: () -> Unit,
    private val readGuiScale: () -> Int,
) : View(context) {

    private enum class Show { GAME, MENU, ALWAYS }

    private class Btn(
        val label: String,
        val anchorRight: Boolean,
        val anchorBottom: Boolean,
        val x: Float,          // 기준 가장자리에서 떨어진 거리(dp)
        val y: Float,
        val size: Float,       // 지름(dp)
        val show: Show,
        val press: () -> Unit,
        val release: () -> Unit,
        val toggle: Boolean = false,
    ) {
        val rect = RectF()
        var down = false
        var toggled = false
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density * buttonScale

    var grabbed = false
        set(value) {
            if (field != value) {
                field = value
                releaseAll()
                guiScale = readGuiScale()
                invalidate()
            }
        }

    var loading = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private var renderW = 1
    private var renderH = 1
    private var guiScale = 0

    fun setRenderSize(w: Int, h: Int) {
        renderW = maxOf(1, w)
        renderH = maxOf(1, h)
        guiScale = readGuiScale()
    }

    private fun toRenderX(x: Float) = x * renderW / maxOf(1, width)
    private fun toRenderY(y: Float) = y * renderH / maxOf(1, height)

    /* ---------- 버튼 정의 ---------- */

    private fun key(k: Int) = { NativeBridge.sendKey(k, k, Glfw.PRESS, 0) } to { NativeBridge.sendKey(k, k, Glfw.RELEASE, 0) }
    private fun mouse(b: Int) = { NativeBridge.sendMouseButton(b, Glfw.PRESS, 0) } to { NativeBridge.sendMouseButton(b, Glfw.RELEASE, 0) }

    private val buttons: List<Btn> = buildList {
        fun btn(label: String, right: Boolean, bottom: Boolean, x: Float, y: Float, size: Float, show: Show, action: Pair<() -> Unit, () -> Unit>, toggle: Boolean = false) {
            add(Btn(label, right, bottom, x, y, size, show, action.first, action.second, toggle))
        }

        // 오른쪽 아래: 행동
        btn("점프", true, true, 28f, 36f, 78f, Show.GAME, key(Glfw.KEY_SPACE))
        btn("웅크", true, true, 118f, 22f, 60f, Show.GAME, key(Glfw.KEY_LEFT_SHIFT), toggle = true)
        btn("사용", true, true, 112f, 96f, 62f, Show.GAME, mouse(Glfw.MOUSE_RIGHT))
        btn("공격", true, true, 30f, 128f, 66f, Show.GAME, mouse(Glfw.MOUSE_LEFT))
        // 위쪽: 메뉴류
        btn("메뉴", true, false, 10f, 10f, 46f, Show.ALWAYS, key(Glfw.KEY_ESCAPE))
        btn("⌨", true, false, 62f, 10f, 46f, Show.ALWAYS, { onKeyboardRequest() } to {})
        btn("가방", true, false, 114f, 10f, 46f, Show.GAME, key(Glfw.KEY_E))
        btn("채팅", true, false, 166f, 10f, 46f, Show.GAME, { Glfw.tapKey(Glfw.KEY_T); onKeyboardRequest() } to {})
        btn("목록", true, false, 218f, 10f, 46f, Show.GAME, key(Glfw.KEY_TAB))
        btn("시점", false, false, 10f, 10f, 46f, Show.GAME, key(Glfw.KEY_F5))
        btn("버림", false, false, 62f, 10f, 46f, Show.GAME, key(Glfw.KEY_Q))
        btn("F3", false, false, 114f, 10f, 46f, Show.GAME, key(Glfw.KEY_F3))
    }

    private fun visible(b: Btn) = when (b.show) {
        Show.ALWAYS -> true
        Show.GAME -> grabbed
        Show.MENU -> !grabbed
    }

    private fun layoutButtons() {
        for (b in buttons) {
            val s = dp(b.size)
            val left = if (b.anchorRight) width - dp(b.x) - s else dp(b.x)
            val top = if (b.anchorBottom) height - dp(b.y) - s else dp(b.y)
            b.rect.set(left, top, left + s, top + s)
        }
        joyCx = dp(120f)
        joyCy = height - dp(120f)
        joyR = dp(70f)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        layoutButtons()
    }

    /* ---------- 조이스틱 ---------- */

    private var joyCx = 0f
    private var joyCy = 0f
    private var joyR = 1f
    private var joyPointer = -1
    private var joyDx = 0f
    private var joyDy = 0f
    private val joyKeys = mutableMapOf(Glfw.KEY_W to false, Glfw.KEY_A to false, Glfw.KEY_S to false, Glfw.KEY_D to false, Glfw.KEY_LEFT_CONTROL to false)

    private fun setJoyKey(k: Int, on: Boolean) {
        if (joyKeys[k] == on) return
        joyKeys[k] = on
        NativeBridge.sendKey(k, k, if (on) Glfw.PRESS else Glfw.RELEASE, 0)
    }

    private fun updateJoystick(x: Float, y: Float) {
        var dx = (x - joyCx) / joyR
        var dy = (y - joyCy) / joyR
        val len = hypot(dx, dy)
        if (len > 1f) {
            dx /= len
            dy /= len
        }
        joyDx = dx
        joyDy = dy
        val t = 0.35f
        setJoyKey(Glfw.KEY_W, dy < -t)
        setJoyKey(Glfw.KEY_S, dy > t)
        setJoyKey(Glfw.KEY_A, dx < -t)
        setJoyKey(Glfw.KEY_D, dx > t)
        setJoyKey(Glfw.KEY_LEFT_CONTROL, len > 0.95f && dy < -0.7f)
        invalidate()
    }

    private fun resetJoystick() {
        joyPointer = -1
        joyDx = 0f
        joyDy = 0f
        joyKeys.keys.toList().forEach { setJoyKey(it, false) }
        invalidate()
    }

    /* ---------- 터치 추적 ---------- */

    private enum class Role { BUTTON, JOYSTICK, CAMERA, HOTBAR, MENU_POINTER }

    private class Track(val role: Role, val startX: Float, val startY: Float, val startTime: Long) {
        var lastX = startX
        var lastY = startY
        var moved = false
        var longPressed = false
        var button: Btn? = null
    }

    private val tracks = HashMap<Int, Track>()
    private val handler = Handler(Looper.getMainLooper())
    private val slop get() = 10f * density
    private var scrollAnchorY = 0f

    private fun hotbarSlot(x: Float, y: Float): Int {
        val rx = toRenderX(x)
        val ry = toRenderY(y)
        val s = effectiveGuiScale()
        val w = 182 * s
        val h = 22 * s
        val left = renderW / 2f - w / 2f
        if (ry < renderH - h || rx < left || rx > left + w) return -1
        return ((rx - left) / (20f * s)).toInt().coerceIn(0, 8)
    }

    /** 마인크래프트의 GUI 배율 계산과 같은 방식 (0 = 자동) */
    private fun effectiveGuiScale(): Int {
        var i = 1
        while (i != guiScale && i < renderW && i < renderH && renderW / (i + 1) >= 320 && renderH / (i + 1) >= 240) i++
        return i
    }

    private fun startLongPress(id: Int, t: Track) {
        handler.postDelayed({
            val cur = tracks[id]
            if (cur === t && !t.moved) {
                t.longPressed = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                if (t.role == Role.CAMERA) NativeBridge.sendMouseButton(Glfw.MOUSE_LEFT, Glfw.PRESS, 0)
                if (t.role == Role.MENU_POINTER) {
                    // 메뉴에서 길게 누르기 = 오른쪽 클릭 (이미 누른 왼쪽은 놓고)
                    NativeBridge.sendMouseButton(Glfw.MOUSE_LEFT, Glfw.RELEASE, 0)
                    NativeBridge.sendMouseButton(Glfw.MOUSE_RIGHT, Glfw.PRESS, 0)
                    NativeBridge.sendMouseButton(Glfw.MOUSE_RIGHT, Glfw.RELEASE, 0)
                }
            }
        }, 380)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (loading) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                pointerDown(e.getPointerId(i), e.getX(i), e.getY(i), e)
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) pointerMove(e.getPointerId(i), e.getX(i), e.getY(i), e)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                pointerUp(e.getPointerId(i), cancelled = false)
            }
            MotionEvent.ACTION_CANCEL -> {
                tracks.keys.toList().forEach { pointerUp(it, cancelled = true) }
            }
        }
        return true
    }

    private fun pointerDown(id: Int, x: Float, y: Float, e: MotionEvent) {
        val now = SystemClock.uptimeMillis()
        // 1) 버튼
        buttons.firstOrNull { visible(it) && it.rect.contains(x, y) }?.let { b ->
            val t = Track(Role.BUTTON, x, y, now).also { it.button = b }
            tracks[id] = t
            if (b.toggle) {
                b.toggled = !b.toggled
                if (b.toggled) b.press() else b.release()
            } else {
                b.down = true
                b.press()
            }
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            invalidate()
            return
        }
        if (grabbed) {
            // 2) 조이스틱 (왼쪽 아래 영역)
            if (joyPointer < 0 && hypot(x - joyCx, y - joyCy) < joyR * 1.6f && x < width / 2f) {
                joyPointer = id
                tracks[id] = Track(Role.JOYSTICK, x, y, now)
                updateJoystick(x, y)
                return
            }
            // 3) 핫바
            val slot = hotbarSlot(x, y)
            if (slot >= 0) {
                tracks[id] = Track(Role.HOTBAR, x, y, now)
                Glfw.tapKey(Glfw.KEY_1 + slot)
                return
            }
            // 4) 시점
            val t = Track(Role.CAMERA, x, y, now)
            tracks[id] = t
            startLongPress(id, t)
        } else {
            val menuPointers = tracks.values.count { it.role == Role.MENU_POINTER }
            val t = Track(Role.MENU_POINTER, x, y, now)
            tracks[id] = t
            if (menuPointers == 0) {
                NativeBridge.sendCursorPos(toRenderX(x), toRenderY(y))
                NativeBridge.sendMouseButton(Glfw.MOUSE_LEFT, Glfw.PRESS, 0)
                startLongPress(id, t)
            } else {
                // 두 번째 손가락: 스크롤 시작 (첫 번째 클릭은 취소하지 않고 놓아 줌)
                NativeBridge.sendMouseButton(Glfw.MOUSE_LEFT, Glfw.RELEASE, 0)
                scrollAnchorY = y
            }
        }
    }

    private fun pointerMove(id: Int, x: Float, y: Float, e: MotionEvent) {
        val t = tracks[id] ?: return
        if (!t.moved && hypot(x - t.startX, y - t.startY) > slop) t.moved = true
        when (t.role) {
            Role.JOYSTICK -> updateJoystick(x, y)
            Role.CAMERA -> {
                val k = sensitivity * renderW / maxOf(1, width) * 1.4f
                NativeBridge.sendCursorDelta((x - t.lastX) * k, (y - t.lastY) * k)
            }
            Role.MENU_POINTER -> {
                if (tracks.values.count { it.role == Role.MENU_POINTER } >= 2) {
                    val step = 40f * density
                    val d = y - scrollAnchorY
                    if (abs(d) > step) {
                        NativeBridge.sendScroll(0f, if (d > 0) 1f else -1f)
                        scrollAnchorY = y
                    }
                } else {
                    NativeBridge.sendCursorPos(toRenderX(x), toRenderY(y))
                }
            }
            else -> {}
        }
        t.lastX = x
        t.lastY = y
    }

    private fun pointerUp(id: Int, cancelled: Boolean) {
        val t = tracks.remove(id) ?: return
        when (t.role) {
            Role.BUTTON -> {
                val b = t.button!!
                if (!b.toggle && b.down) {
                    b.down = false
                    b.release()
                }
                invalidate()
            }
            Role.JOYSTICK -> resetJoystick()
            Role.CAMERA -> {
                if (t.longPressed) {
                    NativeBridge.sendMouseButton(Glfw.MOUSE_LEFT, Glfw.RELEASE, 0)
                } else if (!t.moved && !cancelled && SystemClock.uptimeMillis() - t.startTime < 300) {
                    NativeBridge.sendMouseButton(Glfw.MOUSE_LEFT, Glfw.PRESS, 0)
                    NativeBridge.sendMouseButton(Glfw.MOUSE_LEFT, Glfw.RELEASE, 0)
                }
            }
            Role.MENU_POINTER -> {
                if (!t.longPressed && tracks.values.none { it.role == Role.MENU_POINTER }) {
                    NativeBridge.sendMouseButton(Glfw.MOUSE_LEFT, Glfw.RELEASE, 0)
                }
            }
            Role.HOTBAR -> {}
        }
    }

    /** 모드가 바뀔 때 눌려 있던 것을 모두 놓음 */
    private fun releaseAll() {
        for ((_, t) in tracks) {
            when (t.role) {
                Role.BUTTON -> t.button?.let { if (!it.toggle && it.down) { it.down = false; it.release() } }
                Role.CAMERA -> if (t.longPressed) NativeBridge.sendMouseButton(Glfw.MOUSE_LEFT, Glfw.RELEASE, 0)
                Role.MENU_POINTER -> NativeBridge.sendMouseButton(Glfw.MOUSE_LEFT, Glfw.RELEASE, 0)
                else -> {}
            }
        }
        tracks.clear()
        resetJoystick()
    }

    /* ---------- 그리기 ---------- */

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f * density }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }

    override fun onDraw(canvas: Canvas) {
        if (loading) {
            text.textSize = 18f * density
            text.alpha = 255
            canvas.drawText("게임을 불러오는 중…", width / 2f, height / 2f, text)
            text.textSize = 13f * density
            text.alpha = 180
            canvas.drawText("처음 실행은 1분 이상 걸릴 수 있어요", width / 2f, height / 2f + 28f * density, text)
            return
        }
        val a = (opacity * 255).toInt()
        for (b in buttons) {
            if (!visible(b)) continue
            val active = b.down || b.toggled
            fill.color = if (active) Color.argb(a, 120, 110, 255) else Color.argb((a * 0.6f).toInt(), 20, 20, 30)
            stroke.color = Color.argb(a, 255, 255, 255)
            val r = min(b.rect.width(), b.rect.height()) / 2f
            canvas.drawRoundRect(b.rect, r * 0.45f, r * 0.45f, fill)
            canvas.drawRoundRect(b.rect, r * 0.45f, r * 0.45f, stroke)
            text.textSize = b.rect.height() * 0.28f
            text.alpha = a
            canvas.drawText(b.label, b.rect.centerX(), b.rect.centerY() + text.textSize * 0.35f, text)
        }
        if (grabbed) {
            // 조이스틱
            fill.color = Color.argb((a * 0.35f).toInt(), 20, 20, 30)
            stroke.color = Color.argb(a, 255, 255, 255)
            canvas.drawCircle(joyCx, joyCy, joyR, fill)
            canvas.drawCircle(joyCx, joyCy, joyR, stroke)
            fill.color = Color.argb(a, 200, 200, 255)
            canvas.drawCircle(joyCx + joyDx * joyR * 0.6f, joyCy + joyDy * joyR * 0.6f, joyR * 0.38f, fill)
        }
    }

    /* ---------- 소프트 키보드 (채팅·명령어 입력) ---------- */

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_SEND
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
                sendText(text)
                return true
            }

            override fun setComposingText(text: CharSequence, newCursorPosition: Int) = true

            override fun finishComposingText() = true

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                repeat(maxOf(1, beforeLength)) { Glfw.tapKey(Glfw.KEY_BACKSPACE) }
                return true
            }

            override fun performEditorAction(actionCode: Int): Boolean {
                Glfw.tapKey(Glfw.KEY_ENTER)
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                val k = Glfw.fromAndroid(event.keyCode)
                if (k >= 0) {
                    val action = if (event.action == KeyEvent.ACTION_DOWN) Glfw.PRESS else Glfw.RELEASE
                    NativeBridge.sendKey(k, k, action, Glfw.mods(event.metaState))
                    if (event.action == KeyEvent.ACTION_DOWN && event.unicodeChar > 0 && k != Glfw.KEY_ENTER && k != Glfw.KEY_BACKSPACE) {
                        NativeBridge.sendChar(event.unicodeChar, 0)
                    }
                }
                return true
            }
        }
    }

    private fun sendText(text: CharSequence) {
        val s = text.toString()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (cp == '\n'.code) Glfw.tapKey(Glfw.KEY_ENTER) else NativeBridge.sendChar(cp, 0)
            i += Character.charCount(cp)
        }
    }
}
