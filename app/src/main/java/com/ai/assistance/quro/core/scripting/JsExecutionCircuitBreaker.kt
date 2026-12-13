package com.ai.assistance.quro.core.scripting

/**
 * Process-wide consecutive-failure fuse for JS code execution.
 * The counter resets after a successful run. On the third consecutive failure,
 * the current attempt is reported as a circuit-break event and the counter resets
 * so the Agent can make one fresh attempt with a different strategy.
 */
internal object JsExecutionCircuitBreaker {
    private const val FAILURE_LIMIT = 3
    private var consecutiveFailures = 0

    @Synchronized
    fun record(success: Boolean): String? {
        if (success) {
            consecutiveFailures = 0
            return null
        }
        consecutiveFailures += 1
        if (consecutiveFailures < FAILURE_LIMIT) return null
        consecutiveFailures = 0
        return "连续 3 次 JS 执行失败/超时，已触发熔断。当前方法无效，请更换思路后再执行。"
    }
}
