package com.purecomic.core.ruleengine.zscomic.sandbox

import com.purecomic.core.domain.error.RuleParseException
import com.purecomic.core.domain.error.ScriptSecurityException
import com.purecomic.core.domain.error.ScriptTimeoutException
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context
import org.mozilla.javascript.NativeArray
import org.mozilla.javascript.NativeJavaPackage
import org.mozilla.javascript.NativeObject
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined
import org.mozilla.javascript.WrappedException

class RhinoSandbox(
    val defaultTimeoutMs: Long = DEFAULT_TIMEOUT_MS,
) {
    private val contextFactory = SandboxedContextFactory(defaultTimeoutMs)

    fun eval(
        script: String,
        variables: Map<String, Any?> = emptyMap(),
        zsData: Map<String, Any?> = emptyMap(),
        timeoutMs: Long = defaultTimeoutMs,
    ): String {
        val trimmed = script.trim()
        if (trimmed.isEmpty()) return ""
        val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L
        return executeInSandbox(timeoutMs, deadlineNanos) { cx, scope ->
            populateScope(cx, scope, variables, zsData, deadlineNanos)
            val executable = if (RETURN_KEYWORD_REGEX.containsMatchIn(trimmed)) {
                "(function(){\n$trimmed\n})()"
            } else {
                trimmed
            }
            val result = cx.evaluateString(scope, executable, "zsjs", 1, null)
            convertResultToString(result)
        }
    }

    internal fun evalAndExtractVar(
        script: String,
        varName: String,
        timeoutMs: Long = defaultTimeoutMs,
        deadlineNanos: Long = System.nanoTime() + timeoutMs * 1_000_000L,
    ): String {
        val trimmed = script.trim()
        if (trimmed.isEmpty() || varName.isBlank()) return ""
        return executeInSandbox(timeoutMs, deadlineNanos) { cx, scope ->
            populateScope(cx, scope, emptyMap(), emptyMap(), deadlineNanos)
            cx.evaluateString(scope, trimmed, "evalDecrypt", 1, null)
            val value = scope.get(varName, scope)
            convertResultToString(value)
        }
    }

    private fun <T> executeInSandbox(
        timeoutMs: Long,
        deadlineNanos: Long,
        block: (Context, Scriptable) -> T,
    ): T {
        return try {
            contextFactory.runWithTimeout(timeoutMs, deadlineNanos) { cx ->
                val scope = cx.initStandardObjects()
                exposeControlledJavaNamespaces(scope)
                removeUnsafeGlobals(scope)
                block(cx, scope)
            }
        } catch (t: Throwable) {
            unwrapSecurityOrTimeout(t, timeoutMs)?.let { throw it }
            throw RuleParseException(
                sourceId = "rhino",
                field = "zsjs",
                message = "Rhino script execution failed: ${t.message}",
                cause = t,
            )
        }
    }

    private fun populateScope(
        cx: Context,
        scope: Scriptable,
        variables: Map<String, Any?>,
        zsData: Map<String, Any?>,
        deadlineNanos: Long,
    ) {
        val bridge = ZsComicBridge(this, deadlineNanos)
        ScriptableObject.putProperty(scope, "zscomic", Context.javaToJS(bridge, scope))
        ScriptableObject.putProperty(scope, "print", NOOP_PRINT_FUNCTION)

        val dataObj = NativeObject()
        zsData.forEach { (key, value) ->
            ScriptableObject.putProperty(dataObj, key, toJsValue(value, scope))
        }
        ScriptableObject.putProperty(scope, "zsdata", dataObj)

        variables.forEach { (key, value) ->
            ScriptableObject.putProperty(scope, key, toJsValue(value, scope))
        }
    }

    private fun toJsValue(value: Any?, scope: Scriptable): Any = when (value) {
        null -> ""
        is Map<*, *> -> NativeObject().apply {
            value.forEach { (k, v) ->
                if (k != null) {
                    ScriptableObject.putProperty(this, k.toString(), toJsValue(v, scope))
                }
            }
        }
        else -> Context.javaToJS(value, scope)
    }

    private fun exposeControlledJavaNamespaces(scope: Scriptable) {
        // Explicitly mount `java` and `javax` via NativeJavaPackage while removing `Packages`.
        // Every sub-package and class lookup goes straight through WhitelistClassShutter.
        val classLoader = RhinoSandbox::class.java.classLoader
        val objectProto = ScriptableObject.getObjectPrototype(scope)
        listOf("java", "javax").forEach { rootPkg ->
            val pkg = NativeJavaPackage(rootPkg, classLoader).apply {
                parentScope = scope
                prototype = objectProto
            }
            ScriptableObject.putProperty(scope, rootPkg, pkg)
        }
    }

    private fun removeUnsafeGlobals(scope: Scriptable) {
        UNSAFE_GLOBALS.forEach { name ->
            ScriptableObject.deleteProperty(scope, name)
        }
    }

    private fun convertResultToString(value: Any?): String = when {
        value == null || value === Undefined.instance || value === Scriptable.NOT_FOUND -> ""
        value is NativeArray -> (0 until value.length.toInt())
            .map { index -> convertResultToString(value.get(index, value)) }
            .joinToString(",")
        else -> Context.toString(value)
    }

    private fun unwrapSecurityOrTimeout(throwable: Throwable, timeoutMs: Long): Exception? {
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && depth < 12) {
            when (current) {
                is ScriptSecurityError -> return ScriptSecurityException(current.blockedClass)
                is ScriptTimeoutError -> return ScriptTimeoutException(timeoutMs)
                is ScriptSecurityException -> return current
                is ScriptTimeoutException -> return current
            }
            current = when (current) {
                is WrappedException -> current.wrappedException ?: current.cause
                else -> current.cause
            }
            depth++
        }
        return null
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 5_000L
        private val RETURN_KEYWORD_REGEX = Regex("\\breturn\\b")
        private val NOOP_PRINT_FUNCTION = object : BaseFunction() {
            override fun call(
                cx: Context?,
                scope: Scriptable?,
                thisObj: Scriptable?,
                args: Array<out Any?>?,
            ): Any = Undefined.instance
        }
        private val UNSAFE_GLOBALS = listOf(
            "Packages",
            "importClass",
            "importPackage",
            "getClass",
            "JavaAdapter",
            "JavaImporter",
        )
    }
}
