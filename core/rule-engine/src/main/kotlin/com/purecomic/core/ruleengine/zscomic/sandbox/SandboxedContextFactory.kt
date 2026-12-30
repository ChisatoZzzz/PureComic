package com.purecomic.core.ruleengine.zscomic.sandbox

import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory

/**
 * Thrown as an [Error] so malicious JavaScript try/catch blocks cannot swallow timeouts.
 */
internal class ScriptTimeoutError(
    val timeoutMs: Long,
) : Error("Rhino script exceeded timeout of ${timeoutMs}ms")

internal class SandboxedContext(
    factory: ContextFactory,
    val timeoutMs: Long,
    val deadlineNanos: Long,
) : Context(factory)

internal class SandboxedContextFactory(
    private val defaultTimeoutMs: Long = 5_000L,
) : ContextFactory() {

    private val pendingTimeoutMs = ThreadLocal<Long?>()
    private val pendingDeadlineNanos = ThreadLocal<Long?>()

    fun <T> runWithTimeout(timeoutMs: Long, deadlineNanos: Long, block: (SandboxedContext) -> T): T {
        val prevTimeout = pendingTimeoutMs.get()
        val prevDeadline = pendingDeadlineNanos.get()
        pendingTimeoutMs.set(timeoutMs)
        pendingDeadlineNanos.set(deadlineNanos)
        try {
            val cx = enterContext() as SandboxedContext
            return try {
                block(cx)
            } finally {
                Context.exit()
            }
        } finally {
            pendingTimeoutMs.set(prevTimeout)
            pendingDeadlineNanos.set(prevDeadline)
        }
    }

    override fun makeContext(): Context {
        val timeout = pendingTimeoutMs.get() ?: defaultTimeoutMs
        val deadline = pendingDeadlineNanos.get() ?: (System.nanoTime() + timeout * 1_000_000L)
        return SandboxedContext(this, timeout, deadline).apply {
            optimizationLevel = -1
            languageVersion = Context.VERSION_ES6
            instructionObserverThreshold = INSTRUCTION_CHECK_INTERVAL
            setClassShutter(WhitelistClassShutter)
        }
    }

    override fun observeInstructionCount(cx: Context, instructionCount: Int) {
        val sandboxed = cx as? SandboxedContext ?: return
        if (System.nanoTime() > sandboxed.deadlineNanos) {
            throw ScriptTimeoutError(sandboxed.timeoutMs)
        }
    }

    override fun hasFeature(cx: Context, featureIndex: Int): Boolean = when (featureIndex) {
        Context.FEATURE_ENABLE_JAVA_MAP_ACCESS -> true
        Context.FEATURE_ENHANCED_JAVA_ACCESS -> false
        else -> super.hasFeature(cx, featureIndex)
    }

    private companion object {
        const val INSTRUCTION_CHECK_INTERVAL = 10_000
    }
}
