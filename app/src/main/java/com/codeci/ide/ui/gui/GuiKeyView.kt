package com.codeci.ide.ui.gui

import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager

/**
 * Phase 107.1 / 107.3 — the display's IME surface.
 *
 * The same Termux-style trick as the terminal's `TerminalKeyView`: a real
 * Android View that reports `onCheckIsTextEditor` and hands the keyboard an
 * input connection, because Compose's text fields are the only other thing
 * the IME will attach to — and the display has no text field. Everything the
 * keyboard does goes through [GuiImePolicy] first, so composing text never
 * reaches the remote application and a committed word arrives once, as
 * keysyms ([KeysymMapping]).
 *
 * 1 dp tall and invisible; the user never sees it, only the keyboard it
 * raises. The keyboard shows when the user taps the keyboard button (manual,
 * [GuiKeyboardPolicy]) — RFB cannot say whether a remote Entry has focus.
 */
class GuiKeyView(context: Context) : View(context) {

    /** Receives every key action the policy produced, in order. */
    @Volatile
    var onKeys: (List<RfbKeyAction>) -> Unit = {}

    /** True while we still owe the user a showSoftInput (IME retry loop). */
    private var pendingIme = false

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val actions = GuiImePolicy.onKeyEvent(keyCode, event.unicodeChar)
        if (actions.isNotEmpty()) {
            onKeys(actions)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_ACTION_NONE
        outAttrs.initialSelStart = -1
        outAttrs.initialSelEnd = -1
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val actions = GuiImePolicy.onCommitText(text)
                if (actions.isNotEmpty()) onKeys(actions)
                return true
            }

            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                // Composition is in flux — the policy sends nothing (GuiImePolicy).
                return true
            }

            override fun finishComposingText(): Boolean = true

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val actions = GuiImePolicy.onKeyEvent(event.keyCode, event.unicodeChar)
                    if (actions.isNotEmpty()) onKeys(actions)
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                val actions = GuiImePolicy.onDeleteSurroundingText(beforeLength)
                if (actions.isNotEmpty()) onKeys(actions)
                return true
            }

            override fun performEditorAction(actionCode: Int): Boolean {
                onKeys(KeysymMapping.forSpecialKey(Keysyms.RETURN))
                return true
            }
        }
    }

    fun showIme() {
        requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            ?: return
        pendingIme = true
        imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
        postDelayed(::retryShowIme, IME_RETRY_MS)
    }

    fun hideIme() {
        pendingIme = false
        removeCallbacks(::retryShowIme)
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(windowToken, 0)
    }

    private fun retryShowIme() {
        if (!pendingIme || !isAttachedToWindow) return
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        if (!imm.isActive(this)) {
            if (hasWindowFocus()) imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
        } else {
            pendingIme = false
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus && pendingIme) retryShowIme()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(::retryShowIme)
    }

    companion object {
        private const val IME_RETRY_MS = 150L
    }
}
