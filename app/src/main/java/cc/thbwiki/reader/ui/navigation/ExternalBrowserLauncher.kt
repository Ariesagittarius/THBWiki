package cc.thbwiki.reader.ui.navigation

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import cc.thbwiki.reader.data.network.BilibiliVideoMetadataFetcher
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig

/**
 * Safe external-browser launcher that prevents THBWiki-Android from intercepting its own
 * `ACTION_VIEW` intents for `thwiki.cc` URLs (which otherwise loops back into the app and
 * triggers `pagecannotexist` on `特殊:` / `Special:` system pages).
 *
 * Resolution strategy:
 * 1. Query activities handling generic `https://` + `CATEGORY_BROWSABLE` (merged with target URI
 *    handlers) via [PackageManager.queryIntentActivities], explicitly excluding [Context.getPackageName].
 * 2. Prefer the user's system default external browser when resolved and distinct from this app.
 * 3. If no single default browser exists and multiple external browsers are visible, present a
 *    chooser constructed strictly from explicit external browser intents (zero self-app entries).
 * 4. On Android 11+ devices where package visibility filters [PackageManager.queryIntentActivities]
 *    results, fall back to [Intent.createChooser] with [Intent.EXTRA_EXCLUDE_COMPONENTS] stripping
 *    every activity owned by this app so the system resolver always routes externally.
 */
object ExternalBrowserLauncher {

    private val GENERIC_BROWSER_PROBE_URI: Uri = Uri.parse("https://example.com/")

    private val SYSTEM_RESOLVER_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.intentresolver",
        "com.google.android.intentresolver"
    )

    fun openAppUriOrWebFallback(
        context: Context,
        appUri: String?,
        webUrl: String
    ): Boolean {
        val trimmedAppUri = appUri?.trim().orEmpty()
        if (trimmedAppUri.isNotBlank()) {
            val parsedAppUri = runCatching { Uri.parse(trimmedAppUri) }.getOrNull()
            if (parsedAppUri != null) {
                val appIntent = Intent(Intent.ACTION_VIEW, parsedAppUri).apply {
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                if (tryStartActivity(context, appIntent)) {
                    return true
                }
            }
        }
        return openInExternalBrowser(
            context = context,
            url = webUrl,
            forceBrowser = false
        )
    }

    fun openInExternalBrowser(
        context: Context,
        url: String,
        forceBrowser: Boolean = false
    ): Boolean {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return false
        val targetUri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = targetUri.scheme?.lowercase().orEmpty()
        if (scheme == "mailto") {
            val mailIntent = Intent(Intent.ACTION_SENDTO, targetUri).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (tryStartActivity(context, mailIntent)) return true
            val viewFallback = Intent(Intent.ACTION_VIEW, targetUri).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            return tryStartActivity(context, viewFallback)
        }
        if (scheme != "http" && scheme != "https") return false

        // For non-THBWiki third-party URLs (YouTube, Bilibili, Niconico, Pixiv, etc.), prefer
        // launching an installed native client via Android App Links / deep link before falling
        // back to the external browser. THBWiki hosts always bypass native dispatch to avoid
        // self-looping back into THBWiki-Android.
        val isWikiHost = ThbWikiSiteConfig.isWikiHost(targetUri.host)
        if (!forceBrowser && !isWikiHost) {
            if (tryOpenInNativeApp(context, targetUri, trimmed)) {
                return true
            }
        }

        val pm = context.packageManager
        val selfPackage = context.packageName

        // 1. Discover external browsers via generic https:// + CATEGORY_BROWSABLE query
        val genericProbeIntent = Intent(Intent.ACTION_VIEW, GENERIC_BROWSER_PROBE_URI).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val targetViewIntent = Intent(Intent.ACTION_VIEW, targetUri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }

        val browserCandidates = collectExternalBrowsers(
            pm = pm,
            probeIntents = listOf(genericProbeIntent, targetViewIntent),
            selfPackage = selfPackage
        )

        // 2. Prefer system default external browser (if set and not this app / not resolver stub)
        val defaultResolve = resolveDefaultActivityCompat(pm, genericProbeIntent)
        val defaultPkg = defaultResolve?.activityInfo?.packageName
        if (!defaultPkg.isNullOrBlank() &&
            defaultPkg != selfPackage &&
            defaultPkg !in SYSTEM_RESOLVER_PACKAGES &&
            defaultResolve.activityInfo?.exported != false
        ) {
            val defaultIntent = buildTargetedBrowserIntent(
                context = context,
                targetUri = targetUri,
                packageName = defaultPkg,
                className = defaultResolve.activityInfo?.name
            )
            if (tryStartActivity(context, defaultIntent)) return true

            val pkgOnlyIntent = buildTargetedBrowserIntent(
                context = context,
                targetUri = targetUri,
                packageName = defaultPkg,
                className = null
            )
            if (tryStartActivity(context, pkgOnlyIntent)) return true
        }

        // 3. Single or multiple visible external browsers (strictly excluding selfPackage)
        if (browserCandidates.size == 1) {
            val only = browserCandidates.first()
            val explicit = buildTargetedBrowserIntent(
                context = context,
                targetUri = targetUri,
                packageName = only.packageName,
                className = only.activityName
            )
            if (tryStartActivity(context, explicit)) return true
            val pkgFallback = buildTargetedBrowserIntent(
                context = context,
                targetUri = targetUri,
                packageName = only.packageName,
                className = null
            )
            if (tryStartActivity(context, pkgFallback)) return true
        } else if (browserCandidates.size > 1) {
            val explicitIntents = browserCandidates.map { candidate ->
                buildTargetedBrowserIntent(
                    context = context,
                    targetUri = targetUri,
                    packageName = candidate.packageName,
                    className = candidate.activityName
                )
            }
            val chooser = Intent.createChooser(explicitIntents.first(), "选择外部浏览器打开").apply {
                if (explicitIntents.size > 1) {
                    putExtra(
                        Intent.EXTRA_INITIAL_INTENTS,
                        explicitIntents.drop(1).toTypedArray()
                    )
                }
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (tryStartActivity(context, chooser)) return true
        }

        // 4. Fallback when Android 11+ package visibility hides installed browsers from
        // queryIntentActivities: delegate to the privileged system chooser while explicitly
        // excluding every activity owned by this app via EXTRA_EXCLUDE_COMPONENTS.
        val selfComponents = collectSelfActivityComponents(pm, selfPackage)
        val excludedChooser = Intent.createChooser(targetViewIntent, "在外部浏览器打开").apply {
            if (selfComponents.isNotEmpty()) {
                putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, selfComponents.toTypedArray())
            }
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return tryStartActivity(context, excludedChooser)
    }

    private data class BrowserCandidate(
        val packageName: String,
        val activityName: String?
    )

    private fun collectExternalBrowsers(
        pm: PackageManager,
        probeIntents: List<Intent>,
        selfPackage: String
    ): List<BrowserCandidate> {
        val seenPackages = LinkedHashSet<String>()
        val results = ArrayList<BrowserCandidate>()

        for (probe in probeIntents) {
            val resolved = queryActivitiesCompat(pm, probe)
            for (info in resolved) {
                val ai = info.activityInfo ?: continue
                val pkg = ai.packageName?.trim().orEmpty()
                if (pkg.isBlank()) continue
                if (pkg == selfPackage) continue
                if (pkg in SYSTEM_RESOLVER_PACKAGES) continue
                if (!ai.exported) continue
                if (seenPackages.add(pkg)) {
                    results.add(BrowserCandidate(packageName = pkg, activityName = ai.name))
                }
            }
        }
        return results
    }

    private fun buildTargetedBrowserIntent(
        context: Context,
        targetUri: Uri,
        packageName: String,
        className: String?
    ): Intent = Intent(Intent.ACTION_VIEW, targetUri).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        setPackage(packageName)
        if (!className.isNullOrBlank()) {
            setClassName(packageName, className)
        }
        if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun collectSelfActivityComponents(
        pm: PackageManager,
        selfPackage: String
    ): List<ComponentName> {
        val components = LinkedHashSet<ComponentName>()
        runCatching {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    selfPackage,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(selfPackage, PackageManager.GET_ACTIVITIES)
            }
            pkgInfo.activities?.forEach { ai ->
                if (!ai.name.isNullOrBlank()) {
                    components.add(ComponentName(selfPackage, ai.name))
                }
            }
        }
        components.add(ComponentName(selfPackage, "cc.thbwiki.reader.MainActivity"))
        return components.toList()
    }

    private fun queryActivitiesCompat(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }
        }.getOrDefault(emptyList())

    private fun resolveDefaultActivityCompat(pm: PackageManager, intent: Intent): ResolveInfo? =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull()

    private fun tryOpenInNativeApp(context: Context, targetUri: Uri, rawUrl: String): Boolean {
        // 1. Android 11+ (API 30+): FLAG_ACTIVITY_REQUIRE_NON_BROWSER launches an installed
        // native app handler (e.g. YouTube, Bilibili, Pixiv, Steam) directly without ever
        // falling back to a browser or popping an unwanted chooser.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val nativeOnlyIntent = Intent(Intent.ACTION_VIEW, targetUri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (tryStartActivity(context, nativeOnlyIntent)) return true
        }

        // 2. Bilibili deep-link fallback for devices/ROMs where bilibili.com App Links are not
        // auto-verified: opens the installed Bilibili client directly on the video page.
        val host = targetUri.host?.lowercase().orEmpty()
        if (host == "bilibili.com" || host.endsWith(".bilibili.com")) {
            val (_, videoId) = BilibiliVideoMetadataFetcher.extractVideoId(rawUrl) ?: return false
            val biliSchemeUri = Uri.parse("bilibili://video/$videoId")
            val biliIntent = Intent(Intent.ACTION_VIEW, biliSchemeUri).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (tryStartActivity(context, biliIntent)) return true
        }

        return false
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean =
        runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
}
