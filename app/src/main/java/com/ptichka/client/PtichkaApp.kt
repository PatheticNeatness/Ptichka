package com.ptichka.client

import android.app.Application
import android.webkit.CookieManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class PtichkaApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val original = chain.request()
                val host = original.url.host.lowercase()
                val builder = original.newBuilder()
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Mobile Safari/537.36"
                    )
                    .header("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                if (host.endsWith("twimg.com") || host.endsWith("x.com") || host.endsWith("twitter.com")) {
                    builder.header("Referer", "https://x.com/")
                    val cookies = runCatching {
                        CookieManager.getInstance().getCookie(original.url.toString())
                            ?.takeIf { it.isNotBlank() }
                            ?: CookieManager.getInstance().getCookie("https://x.com")
                    }.getOrNull()
                    if (!cookies.isNullOrBlank()) {
                        builder.header("Cookie", cookies)
                    }
                }
                chain.proceed(builder.build())
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }
}
