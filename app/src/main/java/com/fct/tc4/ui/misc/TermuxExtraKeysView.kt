package com.fct.tc4.ui.misc

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import com.termux.view.TerminalView

/**
 * Minimal extra-keys bar compatible with NoxarTerm's TerminalFragment wiring,
 * backed by Termux terminal engine (TerminalView/TerminalViewClient modifiers).
 *
 * Keys are delivered to [TerminalView] via [TerminalView.onKeyDown] (for control keys such as
 * arrows / ESC / TAB / HOME / END, which get translated to ANSI escape sequences) and
 * [TerminalView.inputCodePoint] (for literal text such as "/"). Modifier state (CTRL/ALT/SHIFT/FN)
 * is tracked as toggle buttons and included in the key event meta state. Arrow keys repeat on
 * long press so you don't have to tap-tap-tap in nano/vim.
 */
class TermuxExtraKeysView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    var onToggleIme: (() -> Unit)? = null

    private var terminalView: TerminalView? = null

    private var ctrlActive = false
    private var altActive = false
    private var shiftActive = false
    private var fnActive = false

    private val buttons = mutableListOf<Button>()
    private var ctrlButton: Button? = null
    private var altButton: Button? = null
    private var shiftButton: Button? = null
    private var fnButton: Button? = null

    // Long-press repeat for arrow keys etc.
    private val repeatHandler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null

    init {
        orientation = VERTICAL
        buildDefaultKeys()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopRepeat()
    }

    fun attachTerminalView(terminalView: TerminalView) {
        this.terminalView = terminalView
    }

    fun setTextColor(color: Int) {
        buttons.forEach { it.setTextColor(color) }
        updateModifierStyles()
    }

    fun readControlButton(): Boolean = consume(ctrlButton) { ctrlActive = false }
    fun readAltButton(): Boolean = consume(altButton) { altActive = false }
    fun readShiftButton(): Boolean = consume(shiftButton) { shiftActive = false }
    fun readFnButton(): Boolean = consume(fnButton) { fnActive = false }

    fun peekControl(): Boolean = ctrlActive
    fun peekAlt(): Boolean = altActive
    fun peekShift(): Boolean = shiftActive
    fun peekFn(): Boolean = fnActive

    private fun consume(btn: Button?, clear: () -> Unit): Boolean {
        val v = when (btn) {
            ctrlButton -> ctrlActive
            altButton -> altActive
            shiftButton -> shiftActive
            fnButton -> fnActive
            else -> false
        }
        if (v) {
            clear()
            updateModifierStyles()
        }
        return v
    }

    private fun buildDefaultKeys() {
        removeAllViews()
        buttons.clear()

        val row1 = newRow()
        val row2 = newRow()
        addView(row1)
        addView(row2)

        addKey(row1, "ESC", KeyEvent.KEYCODE_ESCAPE, repetitive = false)
        addKey(row1, "TAB", KeyEvent.KEYCODE_TAB, repetitive = false)
        ctrlButton = addToggle(row1, "CTRL") { ctrlActive = !ctrlActive; updateModifierStyles() }
        altButton = addToggle(row1, "ALT") { altActive = !altActive; updateModifierStyles() }
        addKey(row1, "END", KeyEvent.KEYCODE_MOVE_END, repetitive = false)
        addTextKey(row1, "/")

        addKey(row2, "←", KeyEvent.KEYCODE_DPAD_LEFT, repetitive = true)
        addKey(row2, "↑", KeyEvent.KEYCODE_DPAD_UP, repetitive = true)
        addKey(row2, "↓", KeyEvent.KEYCODE_DPAD_DOWN, repetitive = true)
        addKey(row2, "→", KeyEvent.KEYCODE_DPAD_RIGHT, repetitive = true)
        addKey(row2, "HOME", KeyEvent.KEYCODE_MOVE_HOME, repetitive = false)
        addKey(row2, "IME", null, onClick = { onToggleIme?.invoke() }, repetitive = false)

        updateModifierStyles()
    }

    private fun newRow(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        gravity = Gravity.CENTER_VERTICAL
    }

    /** Control key (ESC, arrows, etc.): press → onKeyDown, release → onKeyUp, long-press repeats. */
    private fun addKey(
        row: LinearLayout,
        label: String,
        keyCode: Int?,
        onClick: (() -> Unit)? = null,
        repetitive: Boolean = false
    ): Button {
        val b = makeButton(label)
        b.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (keyCode != null) keyDown(keyCode)
                    else onClick?.invoke()
                    if (repetitive && keyCode != null) startRepeat(keyCode)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (keyCode != null) keyUp(keyCode)
                    stopRepeat()
                    true
                }
                else -> false
            }
        }
        row.addView(b)
        buttons.add(b)
        return b
    }

    /** Literal text key (e.g. "/"): sends code points via inputCodePoint on tap. */
    private fun addTextKey(row: LinearLayout, text: String): Button {
        val b = makeButton(text)
        b.setOnClickListener {
            sendText(text)
            performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        }
        row.addView(b)
        buttons.add(b)
        return b
    }

    private fun addToggle(row: LinearLayout, label: String, onClick: () -> Unit): Button {
        val b = makeButton(label)
        b.setOnClickListener { onClick() }
        row.addView(b)
        buttons.add(b)
        return b
    }

    private fun addSpacer(row: LinearLayout) {
        val v = View(context)
        v.layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        v.visibility = View.INVISIBLE
        row.addView(v)
    }

    private fun makeButton(label: String): Button = Button(context, null, android.R.attr.buttonStyleSmall).apply {
        text = label
        isAllCaps = false
        minWidth = dp(40)
        minimumWidth = dp(40)
        minHeight = dp(38)
        minimumHeight = dp(38)
        textSize = 13f
        setPadding(dp(10), dp(8), dp(10), dp(8))
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(3)
            topMargin = dp(1)
            bottomMargin = dp(1)
        }
    }

    private fun keyDown(keyCode: Int) {
        val tv = terminalView ?: return
        val metaState = buildMetaState()
        val now = SystemClock.uptimeMillis()
        val event = KeyEvent(
            now, now, KeyEvent.ACTION_DOWN, keyCode,
            0, metaState,
            0, 0,
            KeyEvent.FLAG_VIRTUAL_HARD_KEY or KeyEvent.FLAG_FROM_SYSTEM,
            InputDevice.SOURCE_KEYBOARD
        )
        if (!tv.onKeyDown(keyCode, event)) {
            // Fallback: if onKeyDown didn't handle it, try sending as text
            val ch = event.getUnicodeChar(metaState)
            if (ch != 0) {
                tv.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_VIRTUAL_KEYBOARD, ch, ctrlActive, altActive)
            }
        }
    }

    private fun keyUp(keyCode: Int) {
        val tv = terminalView ?: return
        val metaState = buildMetaState()
        val now = SystemClock.uptimeMillis()
        val event = KeyEvent(
            now, now, KeyEvent.ACTION_UP, keyCode,
            0, metaState,
            0, 0,
            KeyEvent.FLAG_VIRTUAL_HARD_KEY or KeyEvent.FLAG_FROM_SYSTEM,
            InputDevice.SOURCE_KEYBOARD
        )
        tv.onKeyUp(keyCode, event)
    }

    private fun sendText(text: String) {
        val tv = terminalView ?: return
        text.codePoints().forEach { codePoint ->
            tv.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_VIRTUAL_KEYBOARD, codePoint, ctrlActive, altActive)
        }
    }

    private fun buildMetaState(): Int {
        var state = 0
        if (ctrlActive) state = state or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (altActive) state = state or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        if (shiftActive) state = state or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        if (fnActive) state = state or KeyEvent.META_FUNCTION_ON
        return state
    }

    private fun startRepeat(keyCode: Int) {
        stopRepeat()
        val runnable = object : Runnable {
            override fun run() {
                keyDown(keyCode)
                repeatHandler.postDelayed(this, 80)
            }
        }
        repeatRunnable = runnable
        repeatHandler.postDelayed(runnable, 400)
    }

    private fun stopRepeat() {
        repeatRunnable?.let { repeatHandler.removeCallbacks(it) }
        repeatRunnable = null
    }

    private fun updateModifierStyles() {
        fun style(btn: Button?, active: Boolean) {
            btn ?: return
            btn.alpha = if (active) 1.0f else 0.75f
            btn.isSelected = active
        }
        style(ctrlButton, ctrlActive)
        style(altButton, altActive)
        style(shiftButton, shiftActive)
        style(fnButton, fnActive)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
