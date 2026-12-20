package com.vaultscope.client.core

import okhttp3.Interceptor

/** Release builds talk to the real API only. */
val demoInterceptor: Interceptor? = null
