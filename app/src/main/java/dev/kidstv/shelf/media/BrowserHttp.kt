package dev.kidstv.shelf.media

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.util.concurrent.TimeUnit

/**
 * HTTP client that looks like a desktop browser download.
 * Many file hosts reject unknown clients, so we send the same headers Chrome sends.
 * This cannot pass captchas, logins, or DRM.
 */
object BrowserHttp {

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun createClient(): OkHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .cookieJar(MemoryCookieJar())
        .addInterceptor(BrowserHeadersInterceptor())
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private class BrowserHeadersInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val url = request.url
            val builder = request.newBuilder()
            fun setIfMissing(name: String, value: String) {
                if (request.header(name) == null) builder.header(name, value)
            }
            setIfMissing("User-Agent", USER_AGENT)
            setIfMissing("Accept", "*/*")
            setIfMissing("Accept-Language", "en-US,en;q=0.9")
            setIfMissing("Referer", "${url.scheme}://${url.host}/")
            setIfMissing("Sec-Fetch-Dest", "video")
            setIfMissing("Sec-Fetch-Mode", "no-cors")
            setIfMissing("Sec-Fetch-Site", "same-origin")
            return chain.proceed(builder.build())
        }
    }

    /** Keeps cookies for this app run. Some hosts set a cookie on the first request and check it on redirects. */
    private class MemoryCookieJar : CookieJar {
        private val store = mutableMapOf<String, MutableList<Cookie>>()

        @Synchronized
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val list = store.getOrPut(url.host) { mutableListOf() }
            cookies.forEach { c -> list.removeAll { it.name == c.name && it.path == c.path } }
            list += cookies
        }

        @Synchronized
        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            return store.values.flatten().filter { it.expiresAt > now && it.matches(url) }
        }
    }
}
