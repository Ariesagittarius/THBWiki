# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class cc.thbwiki.reader.data.model.**$$serializer { *; }
-keepclassmembers class cc.thbwiki.reader.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class cc.thbwiki.reader.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class cc.thbwiki.reader.data.auth.**$$serializer { *; }
-keepclassmembers class cc.thbwiki.reader.data.auth.** {
    *** Companion;
}
-keepclasseswithmembers class cc.thbwiki.reader.data.auth.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class cc.thbwiki.reader.data.editor.**$$serializer { *; }
-keepclassmembers class cc.thbwiki.reader.data.editor.** {
    *** Companion;
}
-keepclasseswithmembers class cc.thbwiki.reader.data.editor.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class cc.thbwiki.reader.ui.navigation.**$$serializer { *; }
-keepclassmembers class cc.thbwiki.reader.ui.navigation.** {
    *** Companion;
}
-keepclasseswithmembers class cc.thbwiki.reader.ui.navigation.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Jsoup
-dontwarn org.jsoup.**
-keep class org.jsoup.nodes.** { *; }

# JLaTeXMath (Native LaTeX engine uses reflection & XML/font assets)
-dontwarn ru.noties.jlatexmath.**
-dontwarn org.scilab.forge.jlatexmath.**
-keep class ru.noties.jlatexmath.** { *; }
-keep class org.scilab.forge.jlatexmath.** { *; }

# Sora Editor + TextMate / TM4E / Joni / Jcodings / Gson / SnakeYAML Engine
# Note: language-textmate:0.23.7 bundles an empty consumer proguard.txt.
# 1) R8 enum unboxing breaks org.joni.ast.QuantifierNode.<clinit>() into `throw null`
#    (ExceptionInInitializerError on Sora's LooperThread, killing the app immediately).
# 2) org.jcodings.Encoding.load() dynamically calls Class.forName("org.jcodings.specific.*Encoding").
-dontwarn io.github.rosemoe.sora.**
-dontwarn org.eclipse.tm4e.**
-dontwarn org.eclipse.jdt.**
-dontwarn org.joni.**
-dontwarn org.jcodings.**
-dontwarn org.snakeyaml.**
-dontwarn com.google.gson.**

-keep class io.github.rosemoe.sora.** { *; }
-keep class org.eclipse.tm4e.** { *; }
-keep class org.joni.** { *; }
-keep class org.joni.ast.QuantifierNode { *; }
-keep class org.joni.ast.QuantifierNode$* { *; }
-keep class org.jcodings.** { *; }
-keep class org.snakeyaml.engine.** { *; }
-keep class com.google.gson.** { *; }
