package com.ddopmago

import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** 系统输入法「ꅇꂷꇬ」：在手机的其他软件里也能用本软件的凉山彝文键盘（含拼音/首字母/撇号隔字符输入法引擎） */
class YiImeService : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val reg = LifecycleRegistry(this)
    private val vms = ViewModelStore()
    private val ssc = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = reg
    override val viewModelStore: ViewModelStore get() = vms
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry
    private var before by mutableStateOf("")

    override fun onCreate() {
        super.onCreate()
        ssc.performRestore(null)
        reg.currentState = Lifecycle.State.CREATED
        val app = applicationContext
        Repo.load(app)
        Fonts.init(app)
        Lib.load(app)
        I18n.init(app)
        ClipHistory.init(app)
        Thread { YiIme.ensure(app) }.start()
    }

    override fun onCreateInputView(): View {
        window.window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeViewModelStoreOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        val v = ComposeView(this)
        reg.currentState = Lifecycle.State.RESUMED
        v.setContent {
            MaterialTheme {
                AppKeyboard(
                    K_YI, before, { commit(it) }, { del() }, { requestHideSelf(0) },
                    { commit(Clip.paste(this@YiImeService)) }, { enter() }, ctl
                )
            }
        }
        return v
    }

    // ---- 文本编辑：移动输入点、选择文本 ----
    private var selecting = false
    private var anchor = 0
    private var caret = 0

    /** 取得 (选区开始, 选区结束, 文本总长度) */
    private fun state(): Triple<Int, Int, Int> {
        val c = currentInputConnection ?: return Triple(0, 0, 0)
        val e = c.getExtractedText(ExtractedTextRequest(), 0)
        if (e != null && e.text != null) return Triple(e.selectionStart, e.selectionEnd, e.text.length)
        val b = c.getTextBeforeCursor(100000, 0)?.length ?: 0
        val a = c.getTextAfterCursor(100000, 0)?.length ?: 0
        return Triple(b, b, b + a)
    }

    private fun textAround(): CharSequence = currentInputConnection?.getExtractedText(ExtractedTextRequest(), 0)?.text ?: ""

    private val ctl = ImeControl(
        move = { m ->
            val c = currentInputConnection
            if (c != null) {
                if (m == -3 || m == 3) sendDownUpKeyEvents(if (m < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN)
                else {
                    val (s, e, len) = state()
                    val cur = if (selecting) caret else s
                    val t = textAround()
                    val np = when (m) {
                        -2 -> 0
                        2 -> len
                        -1 -> (cur - (if (cur >= 2 && Character.isLowSurrogate(t[cur - 1])) 2 else 1)).coerceAtLeast(0)
                        else -> (cur + (if (cur < len - 1 && Character.isHighSurrogate(t[cur])) 2 else 1)).coerceAtMost(len)
                    }
                    if (selecting) { caret = np; c.setSelection(minOf(anchor, np), maxOf(anchor, np)) } else c.setSelection(np, np)
                }
                refresh()
            }
        },
        toggleSelect = { selecting = !selecting; if (selecting) { val (s, _, _) = state(); anchor = s; caret = s }; selecting },
        selectAll = { val (_, _, len) = state(); currentInputConnection?.setSelection(0, len); selecting = false },
        copy = {
            val sel = currentInputConnection?.getSelectedText(0)?.toString()
            val txt = if (!sel.isNullOrEmpty()) sel else textAround().toString()
            if (txt.isNotEmpty()) Clip.copy(this, txt)
        },
        delete = {
            val (s, e, _) = state()
            if (s != e) currentInputConnection?.commitText("", 1) else currentInputConnection?.deleteSurroundingTextInCodePoints(1, 0)
            selecting = false; refresh()
        },
        clear = { val (_, _, len) = state(); currentInputConnection?.setSelection(0, len); currentInputConnection?.commitText("", 1); selecting = false; refresh() }
    )

    private fun refresh() { before = currentInputConnection?.getTextBeforeCursor(60, 0)?.toString() ?: "" }
    private fun commit(s: String) { currentInputConnection?.commitText(s, 1); refresh() }
    private fun del() { currentInputConnection?.deleteSurroundingTextInCodePoints(1, 0); refresh() }
    private fun enter() {
        val ei = currentInputEditorInfo
        val act = (ei?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        if (act != EditorInfo.IME_ACTION_NONE && act != EditorInfo.IME_ACTION_UNSPECIFIED && (ei.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0)
            currentInputConnection?.performEditorAction(act)
        else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        refresh()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) { super.onStartInputView(info, restarting); refresh() }
    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        refresh()
    }

    override fun onDestroy() { YiIme.save(); reg.currentState = Lifecycle.State.DESTROYED; vms.clear(); super.onDestroy() }
}
