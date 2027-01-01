package top.yukonga.authix.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import top.yukonga.miuix.kmp.utils.overScrollVertical

internal val coveredPage = Modifier.focusProperties { onEnter = { cancelFocusChange() } }
    .focusGroup().clearAndSetSemantics { }

/** Keep keyboard focus and accessibility traversal inside the popup through its exit. */
internal class ModalFocus {
    val trigger = FocusRequester()
    val first = FocusRequester()
    val last = FocusRequester()
    var visible by mutableStateOf(false)
        private set
    var active by mutableStateOf(false)
        private set

    fun open() {
        active = true
        visible = true
    }

    fun dismiss() {
        visible = false
    }

    private var restoreTrigger by mutableStateOf(false)

    fun finishExit(returnFocus: Boolean) {
        active = false
        restoreTrigger = returnFocus
    }

    @Composable
    fun background(): Modifier {
        val mode = LocalInputModeManager.current.inputMode
        // Restore only once the underlying page can accept focus again, and only in keyboard navigation.
        if (restoreTrigger) {
            LaunchedEffect(Unit) {
                if (mode == InputMode.Keyboard) trigger.requestFocus()
                restoreTrigger = false
            }
        }
        return if (active) coveredPage else Modifier
    }

    @Composable
    fun Panel(
        modifier: Modifier = Modifier,
        scroll: ScrollState = rememberScrollState(),
        onOffsetChanged: ((Float) -> Unit)? = null,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val mode = LocalInputModeManager.current.inputMode
        val manager = LocalFocusManager.current
        LaunchedEffect(visible, mode) {
            if (visible && mode == InputMode.Keyboard) first.requestFocus()
        }
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = !visible,
            onBackCompleted = ::dismiss,
        )
        Column(
            modifier.onPreviewKeyEvent {
                when {
                    !visible -> true

                    it.key == Key.Tab -> {
                        if (it.type == KeyEventType.KeyDown) {
                            manager.moveFocus(if (it.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
                        }
                        true
                    }

                    it.key == Key.Escape -> {
                        if (it.type == KeyEventType.KeyUp) dismiss()
                        true
                    }

                    else -> false
                }
            }.focusProperties {
                onExit = {
                    val target = when (requestedFocusDirection) {
                        FocusDirection.Next -> first
                        FocusDirection.Previous -> last
                        else -> null
                    }
                    if (target?.requestFocus() != true) cancelFocusChange()
                }
            }.focusGroup().overScrollVertical(onOffsetChanged = onOffsetChanged)
                .verticalScroll(scroll, overscrollEffect = null),
            content = content,
        )
    }
}
