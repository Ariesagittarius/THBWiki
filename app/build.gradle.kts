import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "cc.thbwiki.reader"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        // Single-point wiki primary host (override via `-PwikiPrimaryHost=test.thwiki.cc` if needed).
        val wikiPrimaryHost = (project.findProperty("wikiPrimaryHost") as String?)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "thwiki.cc"

        applicationId = "cc.thbwiki.reader"
        minSdk = 26
        targetSdk = 37
        versionCode = 26
        versionName = "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        manifestPlaceholders["wikiPrimaryHost"] = wikiPrimaryHost
        buildConfigField("String", "WIKI_PRIMARY_HOST", "\"$wikiPrimaryHost\"")
        buildConfigField("Boolean", "ANALYTICS_ENABLED", "true")
        buildConfigField("Boolean", "SELF_UPDATE_ENABLED", "true")
        buildConfigField("String", "DISTRIBUTION_CHANNEL", "\"direct\"")
    }

    // Omit Google's proprietary encrypted dependency metadata block for F-Droid & reproducible builds
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    val localProperties = Properties().apply {
        val localPropsFile = rootProject.file("local.properties")
        if (localPropsFile.exists()) {
            localPropsFile.inputStream().use(::load)
        }
    }
    fun resolveSigningSecret(key: String): String? =
        System.getenv(key)?.trim()?.takeIf { it.isNotEmpty() }
            ?: localProperties.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }

    val releaseKeystoreFile = rootProject.file("thbwiki-release.jks")
    val releaseStorePassword = resolveSigningSecret("THBWIKI_KEYSTORE_PASSWORD")
    val releaseKeyAlias = resolveSigningSecret("THBWIKI_KEY_ALIAS")
    val releaseKeyPassword = resolveSigningSecret("THBWIKI_KEY_PASSWORD")
    val hasReleaseSigning = releaseKeystoreFile.exists() &&
        releaseStorePassword != null &&
        releaseKeyAlias != null &&
        releaseKeyPassword != null

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        // Dedicated FOSS / F-Droid release build type (does not alter `release` or `debug` paths)
        create("fossRelease") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                // Leave unsigned when built from clean source by F-Droid buildserver
                null
            }
            buildConfigField("Boolean", "ANALYTICS_ENABLED", "true")
            buildConfigField("Boolean", "SELF_UPDATE_ENABLED", "false")
            buildConfigField("String", "DISTRIBUTION_CHANNEL", "\"foss\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "kotlinx.coroutines.FlowPreview",
            "kotlinx.coroutines.ExperimentalCoroutinesApi"
        )
    }
}

dependencies {
    // Core Android & Lifecycle
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.activity:activity-compose:1.13.1")

    // Jetpack Compose BOM 2026.12.00 (Compose 1.13.1 + Material 3 1.5.0 Stable)
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    testImplementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3.adaptive:adaptive:1.3.0")
    implementation("androidx.compose.material3.adaptive:adaptive-layout:1.3.0")
    implementation("androidx.compose.material3.adaptive:adaptive-navigation:1.3.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.10.2")

    // Coroutines & Serialization
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // PostHog Lightweight Anonymous Event Analytics (MIT open-source, toggleable in Settings)
    implementation("com.posthog:posthog-android:4.3.7")

    // Networking (OkHttp 4)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // HTML -> Typed AST Engine (Jsoup)
    implementation("org.jsoup:jsoup:1.18.3")

    // Native TeX / LaTeX Formula Typesetting Engine (JLaTeXMath, Zero-WebView)
    implementation("ru.noties:jlatexmath-android:0.2.0")

    // Image Loading (Coil + native animated GIF & lightweight SVG vector support, Apache-2.0)
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0")

    // Real-time GPU Backdrop Gaussian Blur (Haze)
    implementation("dev.chrisbanes.haze:haze:1.7.3")

    // Native Wikitext Code Editor (Sora Editor + custom lightweight WikitextSimpleLanguage, Zero-WebView, LGPL-2.1)
    implementation(platform("io.github.rosemoe:editor-bom:0.23.7"))
    implementation("io.github.rosemoe:editor")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    // Local Persistence (Room + DataStore)
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("androidx.datastore:datastore-preferences:1.3.0")

    // Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
