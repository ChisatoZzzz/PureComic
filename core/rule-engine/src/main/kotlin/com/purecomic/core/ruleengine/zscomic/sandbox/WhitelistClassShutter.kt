package com.purecomic.core.ruleengine.zscomic.sandbox

import org.mozilla.javascript.ClassShutter

/**
 * Thrown as an [Error] so malicious JavaScript try/catch blocks cannot swallow it.
 */
internal class ScriptSecurityError(
    val blockedClass: String,
) : Error("Blocked class access in Rhino sandbox: $blockedClass")

/**
 * Strict allowlist ClassShutter for ZSComic Rhino scripts.
 * Permits only pure cryptography, minimal value types, and the zscomic bridge.
 */
object WhitelistClassShutter : ClassShutter {

    private val allowedPackageTraversalNodes = setOf(
        "java",
        "java.lang",
        "java.security",
        "java.util",
        "javax",
        "javax.crypto",
        "javax.crypto.spec",
        "com",
        "com.purecomic",
        "com.purecomic.core",
        "com.purecomic.core.ruleengine",
        "com.purecomic.core.ruleengine.zscomic",
        "com.purecomic.core.ruleengine.zscomic.sandbox",
    )

    private val allowedExactClasses = setOf(
        "java.lang.String",
        "java.lang.Byte",
        "java.lang.Integer",
        "java.lang.Long",
        "java.lang.Double",
        "java.lang.Float",
        "java.lang.Boolean",
        "java.lang.Character",
        "java.lang.Short",
        "java.lang.Number",
        "java.lang.Object",
        "java.lang.CharSequence",
        "java.lang.StringBuilder",
        "java.lang.Math",
        "java.security.MessageDigest",
        "java.security.Key",
        "java.security.spec.AlgorithmParameterSpec",
        "java.util.Base64",
        "java.util.Base64\$Decoder",
        "java.util.Base64\$Encoder",
        "[B",
        "[C",
        "[I",
        "[J",
        "[Ljava.lang.String;",
        ZsComicBridge::class.java.name,
    )

    private val blockedPrefixes = listOf(
        "java.io.",
        "java.nio.",
        "java.net.",
        "java.lang.reflect.",
        "java.lang.invoke.",
        "java.lang.Process",
        "java.lang.Runtime",
        "java.lang.System",
        "java.lang.Class",
        "java.lang.Thread",
        "android.",
        "dalvik.",
        "sun.",
        "jdk.",
    )

    override fun visibleToScripts(fullClassName: String): Boolean {
        if (fullClassName in allowedPackageTraversalNodes) return true
        if (fullClassName in allowedExactClasses) return true
        if (fullClassName.startsWith("javax.crypto.")) return true
        if (blockedPrefixes.any { fullClassName.startsWith(it) }) {
            throw ScriptSecurityError(fullClassName)
        }
        // Fail closed for every non-allowlisted class.
        throw ScriptSecurityError(fullClassName)
    }

    internal fun isExplicitlyAllowed(className: String): Boolean =
        className in allowedExactClasses || className.startsWith("javax.crypto.")
}
