package cc.thbwiki.reader

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import cc.thbwiki.reader.analytics.AnalyticsBridge
import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.MultiAccountVault
import cc.thbwiki.reader.data.auth.PersistentCookieJar
import cc.thbwiki.reader.data.editor.ArticleEditorRepository
import cc.thbwiki.reader.data.editor.DataStoreEditorDraftStore
import cc.thbwiki.reader.data.editor.EditorIntelligenceRepository
import cc.thbwiki.reader.data.editor.EditorWorkflowRepository
import cc.thbwiki.reader.data.editor.FileEditToolsCacheStore
import cc.thbwiki.reader.data.editor.FileFormEditCacheStore
import cc.thbwiki.reader.data.editor.FileParserFunctionDocCacheStore
import cc.thbwiki.reader.data.editor.FileSiteInfoCacheStore
import cc.thbwiki.reader.data.editor.ParserFunctionDocRepository
import cc.thbwiki.reader.data.lua.console.ScribuntoConsoleRepository
import cc.thbwiki.reader.data.editor.ThbFormEditRepository
import cc.thbwiki.reader.data.local.AppDatabase
import cc.thbwiki.reader.data.local.ReaderPreferences
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.repository.FileOfflineMediaPinStore
import cc.thbwiki.reader.data.repository.FileOfflineSnapshotStore
import cc.thbwiki.reader.data.repository.NetworkConnectivityChecker
import cc.thbwiki.reader.data.repository.OfflineArticleRepository
import cc.thbwiki.reader.data.repository.OfflineMediaFetcher
import cc.thbwiki.reader.data.repository.RoomOfflineArticleStore
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.settings.DataStoreRemoteOptionsSnapshotStore
import cc.thbwiki.reader.data.settings.UserSettingsCoordinator
import cc.thbwiki.reader.data.settings.WikiAccountPreferencesApi
import cc.thbwiki.reader.data.template.TemplateBrowserRepository
import cc.thbwiki.reader.ui.components.InlineAudioController
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.noties.jlatexmath.JLatexMathAndroid
import java.io.File
import java.util.concurrent.TimeUnit

class ThbWikiApp : Application(), ImageLoaderFactory {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var cookieJar: PersistentCookieJar
        private set
    lateinit var okHttpClient: OkHttpClient
        private set
    lateinit var authRepository: AuthRepository
        private set
    lateinit var editorRepository: ArticleEditorRepository
        private set
    lateinit var templateBrowserRepository: TemplateBrowserRepository
        private set
    lateinit var editorIntelligenceRepository: EditorIntelligenceRepository
        private set
    lateinit var editorWorkflowRepository: EditorWorkflowRepository
        private set
    lateinit var formEditRepository: ThbFormEditRepository
        private set
    lateinit var parserFunctionDocRepository: ParserFunctionDocRepository
        private set
    lateinit var scribuntoConsoleRepository: ScribuntoConsoleRepository
        private set
    lateinit var userSettingsCoordinator: UserSettingsCoordinator
        private set
    lateinit var repository: WikiRepository
        private set

    override fun onCreate() {
        super.onCreate()
        ThbWikiSiteConfig.init(this)
        cookieJar = PersistentCookieJar(this)
        okHttpClient = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .cache(Cache(File(cacheDir, "thbwiki_http_cache"), 40L * 1024L * 1024L))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val orig = chain.request()
                val reqBuilder = orig.newBuilder()
                if (orig.header("User-Agent") == null) {
                    reqBuilder.header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
                }
                if (ThbWikiSiteConfig.isSiteOrMediaHost(orig.url.host) && orig.header("Referer") == null) {
                    reqBuilder.header("Referer", ThbWikiSiteConfig.REFERER)
                }
                chain.proceed(reqBuilder.build())
            }
            .build()

        val apiClient = ThbWikiApiClient(okHttpClient)
        authRepository = AuthRepository(
            apiClient = apiClient,
            cookieJar = cookieJar,
            accountVault = MultiAccountVault(this)
        )
        editorRepository = ArticleEditorRepository(
            apiClient = apiClient,
            authRepository = authRepository,
            draftStore = DataStoreEditorDraftStore(this)
        )
        templateBrowserRepository = TemplateBrowserRepository(apiClient = apiClient)
        editorIntelligenceRepository = EditorIntelligenceRepository(
            apiClient = apiClient,
            siteInfoCacheStore = FileSiteInfoCacheStore(File(cacheDir, "thbwiki_editor_siteinfo_v1.json")),
            staticFallbackProvider = { templateBrowserRepository.fetchLightweightStaticSchema(it) }
        )
        editorWorkflowRepository = EditorWorkflowRepository(
            apiClient = apiClient,
            authRepository = authRepository,
            editToolsCacheStore = FileEditToolsCacheStore(File(cacheDir, "thbwiki_editor_edittools_v1.json"))
        )
        formEditRepository = ThbFormEditRepository(
            apiClient = apiClient,
            cacheStore = FileFormEditCacheStore(File(cacheDir, "thbwiki_form_edit_v1.json"))
        )
        parserFunctionDocRepository = ParserFunctionDocRepository(
            apiClient = apiClient,
            cacheStore = FileParserFunctionDocCacheStore(File(cacheDir, "thbwiki_parser_function_docs_v1.json"))
        )
        scribuntoConsoleRepository = ScribuntoConsoleRepository(
            apiClient = apiClient,
            authRepository = authRepository,
            storageFile = File(filesDir, "thbwiki_lua_unit_tests_v1.json")
        )
        val db = AppDatabase.build(this)
        val prefs = ReaderPreferences(this)
        val snapshotStore = FileOfflineSnapshotStore(File(filesDir, "offline_snapshots"))
        val mediaPinStore = FileOfflineMediaPinStore(File(filesDir, "offline_media"))
        val mediaFetcher = OfflineMediaFetcher { imageUrl ->
            withContext(Dispatchers.IO) {
                // Tier 1: reuse Coil disk cache if already downloaded
                val coilBytes = runCatching {
                    Coil.imageLoader(this@ThbWikiApp).diskCache?.openSnapshot(imageUrl)?.use { snap ->
                        snap.data.toFile().readBytes()
                    }
                }.getOrNull()
                if (coilBytes != null && coilBytes.isNotEmpty()) {
                    return@withContext coilBytes
                }
                // Tier 2: fetch directly with size guard
                runCatching {
                    val req = Request.Builder().url(imageUrl).get().build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val len = resp.body?.contentLength() ?: -1L
                        if (len > FileOfflineMediaPinStore.MAX_SINGLE_MEDIA_BYTES) return@use null
                        resp.body?.bytes()
                    }
                }.getOrNull()
            }
        }
        val connectivityChecker = NetworkConnectivityChecker {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@NetworkConnectivityChecker true
            val active = cm.activeNetwork ?: return@NetworkConnectivityChecker false
            val caps = cm.getNetworkCapabilities(active) ?: return@NetworkConnectivityChecker false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        val offlineArticleRepository = OfflineArticleRepository(
            store = RoomOfflineArticleStore(db.offlineArticleDao()),
            snapshotStore = snapshotStore,
            mediaPinStore = mediaPinStore,
            api = apiClient,
            mediaFetcher = mediaFetcher
        )
        userSettingsCoordinator = UserSettingsCoordinator(
            gateway = WikiAccountPreferencesApi(apiClient = apiClient, authRepository = authRepository),
            authSessionState = authRepository.sessionState,
            localPreferences = prefs,
            snapshotStore = DataStoreRemoteOptionsSnapshotStore(this),
            scope = appScope
        )
        repository = WikiRepository(
            api = apiClient,
            dao = db.wikiDao(),
            preferences = prefs,
            auth = authRepository,
            editor = editorRepository,
            templateBrowser = templateBrowserRepository,
            editorIntelligence = editorIntelligenceRepository,
            editorWorkflow = editorWorkflowRepository,
            formEdit = formEditRepository,
            parserFunctionDocs = parserFunctionDocRepository,
            scribuntoConsole = scribuntoConsoleRepository,
            userSettings = userSettingsCoordinator,
            offlineArticles = offlineArticleRepository,
            connectivityChecker = connectivityChecker
        )
        InlineAudioController.init(this)
        runCatching { JLatexMathAndroid.init(this) }
        AnalyticsBridge.setup(this)
        appScope.launch {
            authRepository.restoreSession()
        }
        appScope.launch {
            runCatching { offlineArticleRepository.runGarbageCollection() }
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .components {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(SvgDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "thbwiki_image_cache"))
                    .maxSizeBytes(120L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
