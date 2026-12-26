plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "cc.thbwiki.reader"
    compileSdk = 36

    defaultConfig {
        // Single-point wiki primary host (override via `-PwikiPrimaryHost=test.thwiki.cc` if needed).
        val wikiPrimaryHost = (project.findProperty("wikiPrimaryHost") as String?)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "thwiki.cc"

        applicationId = "cc.thbwiki.reader"
        minSdk = 26
        targetSdk = 36
        versionCode = 25
        versionName = "1.9.0"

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

    signingConfigs {
        create("release") {
            val ks = rootProject.file("thbwiki-release.jks")
            if (ks.exists()) {
                storeFile = ks
                storePassword = System.getenv("THBWIKI_KEYSTORE_PASSWORD") ?: "thbwiki2026"
                keyAlias = System.getenv("THBWIKI_KEY_ALIAS") ?: "thbwiki"
                keyPassword = System.getenv("THBWIKI_KEY_PASSWORD") ?: "thbwiki2026"
            }
        }
    }

    buildTypes {
        release {
            val ks = rootProject.file("thbwiki-release.jks")
            signingConfig = if (ks.exists()) {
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
            val ks = rootProject.file("thbwiki-release.jks")
            signingConfig = if (ks.exists()) {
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

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-opt-in=androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.animation.ExperimentalSharedTransitionApi",
            "-opt-in=kotlinx.coroutines.FlowPreview",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi"
        )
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

dependencies {
    // Core Android & Lifecycle
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Jetpack Compose BOM 2025.10.01 + Material 3 Expressive (1.5.0-beta01)
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    testImplementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3:1.5.0-alpha11")
    implementation("androidx.compose.material3.adaptive:adaptive:1.2.0")
    implementation("androidx.compose.material3.adaptive:adaptive-layout:1.2.0")
    implementation("androidx.compose.material3.adaptive:adaptive-navigation:1.2.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.5")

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

    // Image Loading (Coil)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Real-time GPU Backdrop Gaussian Blur (Haze)
    implementation("dev.chrisbanes.haze:haze:1.6.4")

    // Native Wikitext Code Editor (Sora Editor + TextMate, Zero-WebView, LGPL-2.1)
    // Note: 0.23.7 matches Kotlin 2.0.21 + compileSdk 36 (0.24.7 requires compileSdk 37 & Kotlin 2.3 metadata)
    implementation(platform("io.github.rosemoe:editor-bom:0.23.7"))
    implementation("io.github.rosemoe:editor")
    implementation("io.github.rosemoe:language-textmate")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    // Local Persistence (Room + DataStore)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
