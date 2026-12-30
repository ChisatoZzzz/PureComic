# ==============================================================================
# PureComic ProGuard / R8 Rules (Phase 5 hardened)
# ==============================================================================

# Preserve line numbers and source file names for LocalCrashLogger stacktraces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve annotations, generics, and inner class metadata for serialization & reflection.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# ------------------------------------------------------------------------------
# 1. ZSComic Bridge (called dynamically by JS inside Rhino sandbox)
# ------------------------------------------------------------------------------
-keep class com.purecomic.core.ruleengine.zscomic.sandbox.ZsComicBridge {
    public *;
}

# ------------------------------------------------------------------------------
# 2. Mozilla Rhino JavaScript Engine
# ------------------------------------------------------------------------------
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn org.mozilla.classfile.**
-dontwarn javax.xml.**
-dontwarn org.w3c.**
-dontwarn org.xml.**
-dontwarn java.awt.**
-dontwarn javax.swing.**

# ------------------------------------------------------------------------------
# 3. kotlinx.serialization DTOs (Rule DTOs, Backup DTOs, Cookies, Local/Download Meta)
# ------------------------------------------------------------------------------
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.purecomic.core.ruleengine.zscomic.dto.**$$serializer { *; }
-keep class com.purecomic.core.ruleengine.zscomic.dto.** {
    *;
}
-keep,includedescriptorclasses class com.purecomic.core.data.backup.**$$serializer { *; }
-keep class com.purecomic.core.data.backup.** {
    *;
}
-keep,includedescriptorclasses class com.purecomic.core.network.cookie.PersistedCookie* { *; }
-keep,includedescriptorclasses class com.purecomic.reader.download.ChapterDownloadMeta* { *; }
-keep,includedescriptorclasses class com.purecomic.reader.local.LocalChapterMeta* { *; }
-keep,includedescriptorclasses class com.purecomic.reader.local.LocalComicMeta* { *; }

-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class **$$serializer {
    *;
}

# ------------------------------------------------------------------------------
# 4. Room Database & Entities
# ------------------------------------------------------------------------------
-keep class com.purecomic.core.data.db.PureComicDatabase* { *; }
-keep class com.purecomic.core.data.db.entity.** { *; }

# ------------------------------------------------------------------------------
# 5. NanoHTTPD, Jsoup, Jayway JsonPath, ZXing
# ------------------------------------------------------------------------------
-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**

-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**

-keep class com.jayway.jsonpath.** { *; }
-keep class net.minidev.** { *; }
-dontwarn com.jayway.jsonpath.**
-dontwarn net.minidev.**
-dontwarn org.objectweb.asm.**

-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# ------------------------------------------------------------------------------
# 6. Optional transitive warnings (OkHttp / SLF4J / unused JSON backends)
# ------------------------------------------------------------------------------
-dontwarn org.slf4j.**
-dontwarn com.google.gson.**
-dontwarn com.fasterxml.jackson.**
-dontwarn org.apache.commons.**
-dontwarn org.codehaus.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn kotlin.reflect.**
