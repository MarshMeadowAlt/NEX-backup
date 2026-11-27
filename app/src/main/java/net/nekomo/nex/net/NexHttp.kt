package net.nekomo.nex.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface FetchResult {
    val latencyMs: Long

    data class Ok(val code: Int, val body: ByteArray, val fromCache: Boolean, override val latencyMs: Long, val finalUrl: String) : FetchResult
    data class HttpError(val code: Int, val message: String, override val latencyMs: Long) : FetchResult
    data class NetworkError(val message: String, override val latencyMs: Long) : FetchResult
    data class TooLarge(val limit: Long, override val latencyMs: Long) : FetchResult
}

fun FetchResult.describe(): String = when (this) {
    is FetchResult.Ok -> "HTTP $code" + if (fromCache) " (cached)" else ""
    is FetchResult.HttpError -> "HTTP $code $message".trim()
    is FetchResult.NetworkError -> message
    is FetchResult.TooLarge -> "Response is larger than ${limit / 1024} KB"
}

/** Shared HTTP client. One instance per process; metadata responses are cached on disk to save data on slow links. */
object NexHttp {
    const val MAX_INDEX_BYTES = 16L * 1024 * 1024
    const val MAX_APK_BYTES = 200L * 1024 * 1024

    @Volatile private var client: OkHttpClient? = null
    @Volatile var timeoutSeconds: Long = 30
        set(value) {
            val v = value.coerceIn(5, 120)
            if (v == field) return
            synchronized(this) {
                field = v
                client = null
            }
        }

    /** Mirrors Settings → Security. Applies to every request, including URLs taken from manifests. */
    @Volatile var allowHttp: Boolean = false

    private fun blocked(url: String) = !allowHttp && url.trim().startsWith("http://", ignoreCase = true)
    private const val HTTP_BLOCKED = "Insecure http:// URL blocked (allow it in Settings → Security)"

    var userAgent: String = "NEX"

    private lateinit var cacheDir: File

    /** One Cache per process: replacement clients (after a timeout change) share it, so it's never closed under active calls. */
    private val cache: Cache? by lazy { if (::cacheDir.isInitialized) Cache(cacheDir, 20L * 1024 * 1024) else null }

    fun init(context: Context, userAgent: String) {
        cacheDir = File(context.cacheDir, "http")
        this.userAgent = userAgent
    }

    fun client(): OkHttpClient = client ?: synchronized(this) {
        client ?: OkHttpClient.Builder()
            .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .callTimeout(timeoutSeconds * 4, TimeUnit.SECONDS)
            .followRedirects(true)
            .apply { cache?.let { cache(it) } }
            .addNetworkInterceptor { chain ->
                // Runs for every hop, so a redirect to http:// is refused before the cleartext request is sent.
                if (blocked(chain.request().url.toString())) throw IOException(HTTP_BLOCKED)
                chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
            }
            .build().also { client = it }
    }

    fun clearCache() {
        runCatching { client().cache?.evictAll() }
    }

    fun cacheSizeBytes(): Long = runCatching { client().cache?.size() ?: 0L }.getOrDefault(0L)

    suspend fun get(
        url: String,
        maxBytes: Long = MAX_INDEX_BYTES,
        headers: Map<String, String> = emptyMap(),
        preferCache: Boolean = false,
    ): FetchResult = withContext(Dispatchers.IO) {
        val start = System.nanoTime()
        fun elapsed() = (System.nanoTime() - start) / 1_000_000
        if (blocked(url)) return@withContext FetchResult.NetworkError(HTTP_BLOCKED, elapsed())
        if (headers.isNotEmpty() && !url.trim().startsWith("https://", ignoreCase = true))
            return@withContext FetchResult.NetworkError("Credentials are only sent over https://", elapsed())
        try {
            fun build(u: String, h: Map<String, String>) = Request.Builder().url(u).apply {
                h.forEach { (k, v) -> header(k, v) }
                if (preferCache) cacheControl(CacheControl.Builder().maxStale(7, TimeUnit.DAYS).build())
            }.build()
            // With credentials, follow redirects by hand so headers never reach another host or a cleartext URL.
            val base = client()
            val http = if (headers.isEmpty()) base else base.newBuilder().followRedirects(false).followSslRedirects(false).build()
            var req = build(url, headers)
            var res = http.newCall(req).execute()
            var hops = 0
            while (headers.isNotEmpty() && res.isRedirect && hops++ < 5) {
                val next = res.header("Location")?.let { req.url.resolve(it) } ?: break
                res.close()
                if (blocked(next.toString())) return@withContext FetchResult.NetworkError(HTTP_BLOCKED, elapsed())
                // Credentials follow only redirects within the same https origin and under the original path's directory.
                val dir = url.toHttpUrlOrNull()?.encodedPath?.substringBeforeLast('/')?.plus("/") ?: "/"
                val keep = next.isHttps && next.host == req.url.host && next.port == req.url.port && next.encodedPath.startsWith(dir)
                req = build(next.toString(), if (keep && req.headers.size > 0) headers else emptyMap())
                res = http.newCall(req).execute()
            }
            if (!allowHttp && !res.request.url.isHttps) { res.close(); return@withContext FetchResult.NetworkError(HTTP_BLOCKED, elapsed()) }
            res.use { res ->
                if (!res.isSuccessful) return@withContext FetchResult.HttpError(res.code, res.message, elapsed())
                val body = res.body ?: return@withContext FetchResult.Ok(res.code, ByteArray(0), false, elapsed(), res.request.url.toString())
                val declared = body.contentLength()
                if (declared > maxBytes) return@withContext FetchResult.TooLarge(maxBytes, elapsed())
                val bytes = body.byteStream().use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > maxBytes) return@withContext FetchResult.TooLarge(maxBytes, elapsed())
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                FetchResult.Ok(res.code, bytes, res.networkResponse == null && res.cacheResponse != null, elapsed(), res.request.url.toString())
            }
        } catch (e: IllegalArgumentException) {
            FetchResult.NetworkError("Invalid URL: ${e.message}", elapsed())
        } catch (e: IOException) {
            FetchResult.NetworkError(e.message ?: e.javaClass.simpleName, elapsed())
        }
    }

    /** Streams a download to [target], enforcing [maxBytes]. Returns null on success or an error message. */
    suspend fun download(url: String, target: File, maxBytes: Long = MAX_APK_BYTES, onProgress: (Long, Long) -> Unit = { _, _ -> }): String? =
        withContext(Dispatchers.IO) {
            if (blocked(url)) return@withContext HTTP_BLOCKED
            try {
                client().newCall(Request.Builder().url(url).cacheControl(CacheControl.FORCE_NETWORK).build()).execute().use { res ->
                    if (!allowHttp && !res.request.url.isHttps) return@withContext HTTP_BLOCKED
                    if (!res.isSuccessful) return@withContext "HTTP ${res.code} ${res.message}".trim()
                    val body = res.body ?: return@withContext "Empty response"
                    val len = body.contentLength()
                    if (len > maxBytes) return@withContext "File is too large"
                    target.parentFile?.mkdirs()
                    body.byteStream().use { input ->
                        target.outputStream().use { out ->
                            val buf = ByteArray(32 * 1024)
                            var total = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > maxBytes) {
                                    out.close()
                                    target.delete()
                                    return@withContext "File is too large"
                                }
                                out.write(buf, 0, n)
                                onProgress(total, len)
                            }
                        }
                    }
                    null
                }
            } catch (e: IOException) {
                target.delete()
                e.message ?: e.javaClass.simpleName
            } catch (e: IllegalArgumentException) {
                "Invalid URL"
            }
        }

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        return if (Build.VERSION.SDK_INT >= 23) {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else {
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.isConnected == true
        }
    }

    fun isMetered(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false
}
