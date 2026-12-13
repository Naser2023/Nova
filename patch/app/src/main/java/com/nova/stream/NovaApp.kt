package com.nova.stream

import android.app.Application
import com.nova.stream.data.AddonClient
import com.nova.stream.data.Repository
import com.nova.stream.data.Store
import com.nova.stream.data.TorrentEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class AppContainer(app: Application) {
    private val http: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(app.cacheDir, "http"), 64L * 1024 * 1024))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            try {
                chain.proceed(chain.request())
            } catch (e: IOException) {
                chain.proceed(
                    chain.request().newBuilder()
                        .cacheControl(CacheControl.Builder().onlyIfCached().maxStale(7, TimeUnit.DAYS).build())
                        .build()
                )
            }
        }
        .addNetworkInterceptor { chain ->
            val resp = chain.proceed(chain.request())
            val path = chain.request().url.encodedPath
            val cacheable = path.contains("/catalog/") || path.contains("/meta/") || path.endsWith("manifest.json")
            if (resp.isSuccessful && cacheable) {
                resp.newBuilder().removeHeader("Pragma").header("Cache-Control", "public, max-age=900").build()
            } else resp
        }
        .build()

    /** Process-wide scope for work that must outlive a screen (e.g. saving watch progress). */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val client = AddonClient(http)
    val store = Store(app, client.json)
    val torrent = TorrentEngine(app)
    val repo = Repository(client, store, torrent)
}

class NovaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
