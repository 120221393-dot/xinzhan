package com.jm.sillydroid.feature.settings.ui.extensions

import androidx.appcompat.app.AppCompatActivity
import com.jm.sillydroid.core.model.extensions.ExtensionRuntimeProgress
import com.jm.sillydroid.feature.settings.R

/**
 * 负责扩展安装/删除/重装过程中的进度状态聚合与渲染。
 *
 * 从 `BootstrapSettingsExtensionsCoordinator` 中抽离，使得：
 * 1. 进度文案/百分比映射逻辑可独立演进；
 * 2. 主协调器只关心“何时通知进度”，无需关心“如何展示”。
 */
internal class ExtensionProgressController(
    private val activity: AppCompatActivity,
    private val progressHost: ExtensionInstallProgressHost
) {

    data class State(
        val actionLabel: String,
        val stageLabel: String,
        val percent: Int?,
        val indeterminate: Boolean
    )

    data class BatchDescriptor(
        val currentIndex: Int,
        val totalCount: Int,
        val itemLabel: String
    )

    private var current: State? = null

    // 进度投递的失效令牌：publish 从 IO 线程用 runOnUiThread 异步投递渲染，
    // 安装结束时主线程可能先 clear() 关掉进度窗并弹出结果窗，排队中的投递随后才执行，
    // 把不可取消的进度窗重新 show 出来盖住结果窗，界面就卡死了。
    // 用 generation 标记每轮进度会话，clear 后过期的投递直接丢弃。
    private val generationGate = ExtensionProgressGenerationGate()

    fun publishRuntimeProgress(actionLabel: String, runtimeProgress: ExtensionRuntimeProgress) {
        val generation = generationGate.capture() ?: return
        val nextState = mapProgressState(actionLabel, runtimeProgress)
        activity.runOnUiThread {
            if (!generationGate.isCurrent(generation)) {
                return@runOnUiThread
            }
            current = nextState
            render()
        }
    }

    fun publishBatchRuntimeProgress(
        actionLabel: String,
        descriptor: BatchDescriptor,
        runtimeProgress: ExtensionRuntimeProgress
    ) {
        val mapped = mapProgressState(actionLabel, runtimeProgress)
        publishBatchProgress(
            actionLabel = actionLabel,
            descriptor = descriptor,
            stageLabel = mapped.stageLabel,
            itemPercent = mapped.percent,
            indeterminate = mapped.indeterminate
        )
    }

    fun publishBatchProgress(
        actionLabel: String,
        descriptor: BatchDescriptor,
        stageLabel: String,
        itemPercent: Int?,
        indeterminate: Boolean
    ) {
        val generation = generationGate.capture() ?: return
        val overallPercent = itemPercent?.let { percent ->
            val safePercent = percent.coerceIn(0, 100)
            ((((descriptor.currentIndex - 1).toDouble() + (safePercent / 100.0)) / descriptor.totalCount.toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 100)
        }
        val nextState = State(
            actionLabel = actionLabel,
            stageLabel = activity.getString(
                R.string.bootstrap_settings_extensions_batch_item_stage,
                descriptor.currentIndex,
                descriptor.totalCount,
                descriptor.itemLabel,
                stageLabel
            ),
            percent = overallPercent,
            indeterminate = indeterminate || overallPercent == null
        )
        activity.runOnUiThread {
            if (!generationGate.isCurrent(generation)) {
                return@runOnUiThread
            }
            current = nextState
            render()
        }
    }

    fun setProgressState(actionLabel: String, stageLabel: String, percent: Int?, indeterminate: Boolean) {
        generationGate.begin()
        current = State(
            actionLabel = actionLabel,
            stageLabel = stageLabel,
            percent = percent,
            indeterminate = indeterminate
        )
        render()
    }

    fun clear() {
        // 先让本轮所有排队中的进度投递失效，再关进度窗；
        // 否则迟到的投递会把进度窗重新弹出来盖住随后展示的结果弹窗。
        generationGate.end()
        current = null
        render()
    }

    /** 在外部刷新（如 busy 状态变化引发列表重绘）后强制重发进度视图。 */
    fun refresh() {
        render()
    }

    private fun mapProgressState(actionLabel: String, runtimeProgress: ExtensionRuntimeProgress): State {
        val stageLabel = when {
            !runtimeProgress.message.isNullOrBlank() -> runtimeProgress.message.orEmpty()
            runtimeProgress.step == "backup" -> activity.getString(R.string.bootstrap_settings_extensions_progress_stage_backup)
            runtimeProgress.step == "validate" -> activity.getString(R.string.bootstrap_settings_extensions_progress_stage_validating)
            runtimeProgress.step == "completed" -> activity.getString(R.string.bootstrap_settings_extensions_progress_stage_completed)
            runtimeProgress.step == "npm" -> activity.getString(R.string.bootstrap_settings_extensions_progress_stage_updating)
            runtimeProgress.phase?.contains("receiving objects", ignoreCase = true) == true -> activity.getString(R.string.bootstrap_settings_extensions_progress_stage_receiving)
            runtimeProgress.phase?.contains("resolving deltas", ignoreCase = true) == true -> activity.getString(R.string.bootstrap_settings_extensions_progress_stage_resolving)
            runtimeProgress.phase?.contains("updating workdir", ignoreCase = true) == true -> activity.getString(R.string.bootstrap_settings_extensions_progress_stage_updating)
            else -> activity.getString(R.string.bootstrap_settings_extensions_progress_stage_prepare)
        }

        val percent = when {
            runtimeProgress.step == "completed" -> 100
            runtimeProgress.step == "npm" -> scaleProgress(runtimeProgress.loaded, runtimeProgress.total, 0, 99)
            runtimeProgress.phase?.contains("receiving objects", ignoreCase = true) == true -> scaleProgress(runtimeProgress.loaded, runtimeProgress.total, 6, 82)
            runtimeProgress.phase?.contains("resolving deltas", ignoreCase = true) == true -> scaleProgress(runtimeProgress.loaded, runtimeProgress.total, 82, 94)
            runtimeProgress.phase?.contains("updating workdir", ignoreCase = true) == true -> scaleProgress(runtimeProgress.loaded, runtimeProgress.total, 94, 99)
            else -> null
        }

        return State(
            actionLabel = actionLabel,
            stageLabel = stageLabel,
            percent = percent,
            indeterminate = runtimeProgress.indeterminate || percent == null
        )
    }

    private fun render() {
        val snapshot = current
        if (snapshot == null) {
            progressHost.hide()
            return
        }

        val message = if (!snapshot.indeterminate && snapshot.percent != null) {
            activity.getString(
                R.string.bootstrap_settings_extensions_progress_label,
                snapshot.actionLabel,
                snapshot.stageLabel,
                snapshot.percent
            )
        } else {
            activity.getString(
                R.string.bootstrap_settings_extensions_progress_indeterminate,
                snapshot.actionLabel,
                snapshot.stageLabel
            )
        }

        progressHost.show(
            message = message,
            percent = snapshot.percent,
            indeterminate = snapshot.indeterminate
        )
    }
}

/**
 * 进度会话的 generation 令牌，抽出来便于脱离 Android Activity 做单元测试。
 *
 * 规则：
 * - [begin] 开启一轮会话；同一轮内重复 begin 不换令牌（预览流程中途会再次 setProgressState，
 *   不能把本轮已排队的合法投递误杀）；
 * - [capture] 在投递时领取当前令牌，无活跃会话时返回 null（迟到的进度回调直接丢弃）；
 * - [end] 结束会话，之后所有旧令牌都失效，排队中的投递执行时会被丢弃。
 *
 * begin/end 只在主线程调用，capture/isCurrent 可能在 IO 线程调用，故活跃令牌用 @Volatile 发布。
 */
internal class ExtensionProgressGenerationGate {

    @Volatile
    private var activeGeneration: Long? = null

    private var nextGeneration = 0L

    fun begin(): Long {
        activeGeneration?.let { return it }
        val generation = ++nextGeneration
        activeGeneration = generation
        return generation
    }

    fun end() {
        activeGeneration = null
    }

    fun capture(): Long? = activeGeneration

    fun isCurrent(generation: Long): Boolean = activeGeneration == generation
}

internal fun scaleProgress(loaded: Int?, total: Int?, minPercent: Int, maxPercent: Int): Int? {
    val safeLoaded = loaded ?: return null
    val safeTotal = total ?: return null
    if (safeTotal <= 0) {
        return null
    }

    val boundedRatio = safeLoaded.coerceIn(0, safeTotal).toDouble() / safeTotal.toDouble()
    return (minPercent + ((maxPercent - minPercent) * boundedRatio).toInt()).coerceIn(minPercent, maxPercent)
}
