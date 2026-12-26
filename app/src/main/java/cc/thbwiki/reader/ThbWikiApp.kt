package cc.thbwiki.reader

import android.app.Application
import cc.thbwiki.reader.analytics.AnalyticsBridge
import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.PersistentCookieJar
import cc.thbwiki.reader.data.editor.ArticleEditorRepository
import cc.thbwiki.reader.data.editor.DataStoreEditorDraftStore
import cc.thbwiki.reader.data.local.AppDatabase
import cc.thbwiki.reader.data.local.ReaderPreferences
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.settings.DataStoreRemoteOptionsSnapshotStore
import cc.thbwiki.reader.data.settings.UserSettingsCoordinator
import cc.thbwiki.reader.data.settings.WikiAccountPreferencesApi
import cc.thbwiki.reader.ui.components.InlineAudioController
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Cache
import okhttp3.OkHttpClient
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
    lateinit var userSettingsCoordinator: UserSettingsCoordinator
        private set
    lateinit var repository: WikiRepository
        private set

    override fun onCreate() {
        super.onCreate()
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
        authRepository = AuthRepository(apiClient = apiClient, cookieJar = cookieJar)
        editorRepository = ArticleEditorRepository(
            apiClient = apiClient,
            authRepository = authRepository,
            draftStore = DataStoreEditorDraftStore(this)
        )
        val db = AppDatabase.build(this)
        val prefs = ReaderPreferences(this)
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
            userSettings = userSettingsCoordinator
        )
        InlineAudioController.init(this)
        runCatching { JLatexMathAndroid.init(this) }
        AnalyticsBridge.setup(this)
        appScope.launch {
            authRepository.restoreSession()
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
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
