package cc.thbwiki.reader.analytics

import android.content.Context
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
}
