package one.only.player.core.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager

/**
 * 当前导航条目是否已被上层页面覆盖（不在返回栈栈顶）。
 *
 * 被覆盖的页面仍然保留组合（离场转场、状态复用需要），所以页面里的可聚焦节点默认还能被
 * 焦点搜索命中——在电视上表现为：在栈顶页面按遥控器方向键，焦点跳到被覆盖页面里那个
 * 看不见的节点上，屏幕上当前高亮凭空消失，再按也回不来。
 */
val LocalIsNavEntryCovered = staticCompositionLocalOf { false }

/**
 * 被覆盖页面的焦点屏蔽层。
 *
 * 把被覆盖页面的 `LocalInputModeManager` 切成 [InputMode.Touch]：Compose 里
 * `clickable` / `combinedClickable` / `selectable` 这类节点用的是
 * `Focusability.SystemDefined`，判定条件是 `inputMode != Touch`，于是整个被覆盖页面里的
 * 可点击节点在焦点搜索里全部失效，几何搜索只会落在当前可见页面上。
 *
 * 之所以不直接改各页面：返回栈里任意一页都可能被覆盖（根页被文件夹页盖住、文件夹页被
 * 子文件夹页盖住、设置根页被设置详情页盖住），在导航宿主一处统一处理才不会漏。
 *
 * `Modifier.focusable()`（`Focusability.Always`）不受输入模式影响，这类节点（如根壳层
 * 内容容器）需要自己读 [LocalIsNavEntryCovered] 关闭。
 */
@Composable
internal fun NavEntryFocusShield(
    isCovered: Boolean,
    content: @Composable () -> Unit,
) {
    val hostInputModeManager = LocalInputModeManager.current
    val shield = remember(hostInputModeManager) { CoveredEntryInputModeManager(hostInputModeManager) }
    SideEffect { shield.isCovered = isCovered }
    CompositionLocalProvider(
        LocalInputModeManager provides shield,
        LocalIsNavEntryCovered provides isCovered,
        content = content,
    )
}

private class CoveredEntryInputModeManager(
    private val delegate: InputModeManager,
) : InputModeManager {
    // 快照状态：inputMode 在焦点搜索时被读取，切换覆盖状态后要能触发失效与重新评估。
    var isCovered by mutableStateOf(false)

    override val inputMode: InputMode
        get() = if (isCovered) InputMode.Touch else delegate.inputMode

    override fun requestInputMode(inputMode: InputMode): Boolean = delegate.requestInputMode(inputMode)
}
