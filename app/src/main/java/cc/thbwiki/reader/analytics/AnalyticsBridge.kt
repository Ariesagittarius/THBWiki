package cc.thbwiki.reader.analytics

import android.content.Context
import android.os.Build
import cc.thbwiki.reader.BuildConfig
import com.posthog.PostHog
import com.posthog.android.PostHogAndroid
import com.posthog.android.PostHogAndroidConfig

/**
 * Lightweight anonymous event analytics backed by MIT-licensed PostHog Android SDK.
 * Enabled by default to help optimize reading experience and UI quality,
 * and can be toggled off at any time in Settings.
 */
object AnalyticsBridge {
    const val isAvailable: Boolean = true

    fun setup(context: Context) {
        if (!BuildConfig.ANALYTICS_ENABLED) return
        runCatching {
            val postHogConfig = PostHogAndroidConfig(
                projectToken = "phc_sNsgPzqwND3mnSamaJP76AxDhYc78hW5ZXpchcY9Csde",
                host = "https://us.i.posthog.com"
            ).apply {
                sessionReplay = false
                captureApplicationLifecycleEvents = true
                captureScreenViews = false
                captureDeepLinks = true
            }
            PostHogAndroid.setup(context, postHogConfig)
        }
    }

    fun setOptIn(enabled: Boolean) {
        if (!BuildConfig.ANALYTICS_ENABLED) return
        runCatching {
            if (enabled) {
                if (PostHog.isOptOut()) PostHog.optIn()
            } else {
                if (!PostHog.isOptOut()) PostHog.optOut()
            }
        }
    }

    fun screen(name: String, properties: Map<String, Any>? = null) {
        if (!BuildConfig.ANALYTICS_ENABLED) return
        runCatching {
            val enriched = buildMap<String, Any> {
                if (!properties.isNullOrEmpty()) putAll(properties)
                put("distribution_channel", BuildConfig.DISTRIBUTION_CHANNEL)
            }
            PostHog.screen(name, enriched)
        }
    }

    /**
     * Sends an explicit user-submitted feedback message directly to PostHog (`user_feedback`).
     * Respects passive analytics opt-out state by restoring it immediately after flushing.
     */
    fun sendFeedback(
        message: String,
        category: String = "建议"
    ): Boolean {
        val clean = message.trim()
        if (!BuildConfig.ANALYTICS_ENABLED || clean.isBlank()) return false
        return runCatching {
            val wasOptOut = PostHog.isOptOut()
            if (wasOptOut) PostHog.optIn()
            PostHog.capture(
                event = "user_feedback",
                properties = mapOf(
                    "message" to clean.take(1000),
                    "category" to category,
                    "app_version" to BuildConfig.VERSION_NAME,
                    "version_code" to BuildConfig.VERSION_CODE,
                    "distribution_channel" to BuildConfig.DISTRIBUTION_CHANNEL,
                    "android_sdk" to Build.VERSION.SDK_INT,
                    "device_model" to "${Build.MANUFACTURER} ${Build.MODEL}"
                )
            )
            PostHog.flush()
            if (wasOptOut) PostHog.optOut()
            true
        }.getOrDefault(false)
    }
}
