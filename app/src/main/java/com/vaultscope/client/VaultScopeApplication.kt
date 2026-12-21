package com.vaultscope.client

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.SessionStore

class VaultScopeApplication : Application(), SingletonImageLoader.Factory {
    companion object {
        /** For string resources outside composition, see `core/Strings.kt`. */
        lateinit var instance: VaultScopeApplication
            private set
    }

    lateinit var sessionStore: SessionStore
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        sessionStore = SessionStore(this)
    }

    /** Images (ticket attachments) load through the API client, which adds the session token for API URLs only. */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val client = Api.http.newBuilder()
            .addInterceptor { chain ->
                val request = chain.request()
                val token = Api.token
                if (token != null && Api.isApiUrl(request.url)) {
                    chain.proceed(request.newBuilder().header("Authorization", "Bearer $token").build())
                } else {
                    chain.proceed(request)
                }
            }
            .build()
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
            .build()
    }
}
