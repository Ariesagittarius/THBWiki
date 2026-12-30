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
-keep,includedescriptorclasses class cc.thbwiki.reader.data.network.**$$serializer { *; }
-keepclassmembers class cc.thbwiki.reader.data.network.** {
    *** Companion;
}
-keepclasseswithmembers class cc.thbwiki.reader.data.network.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class cc.thbwiki.reader.data.settings.**$$serializer { *; }
-keepclassmembers class cc.thbwiki.reader.data.settings.** {
    *** Companion;
}
-keepclasseswithmembers class cc.thbwiki.reader.data.settings.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class cc.thbwiki.reader.data.repository.**$$serializer { *; }
-keepclassmembers class cc.thbwiki.reader.data.repository.** {
    *** Companion;
}
-keepclasseswithmembers class cc.thbwiki.reader.data.repository.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class cc.thbwiki.reader.ui.navigation.**$$serializer { *; }
-keepclassmembers class cc.thbwiki.reader.ui.navigation.** {
    *** Companion;
}
-keepclasseswithmembers class cc.thbwiki.reader.ui.navigation.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class cc.thbwiki.reader.ui.viewmodel.**$$serializer { *; }
-keepclassmembers class cc.thbwiki.reader.ui.viewmodel.** {
    *** Companion;
}
-keepclasseswithmembers class cc.thbwiki.reader.ui.viewmodel.** {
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

# Sora Editor (lightweight native WikitextSimpleLanguage, no TextMate/TM4E/Joni)
-dontwarn io.github.rosemoe.sora.**
-keep class io.github.rosemoe.sora.** { *; }
