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
