package com.tickethub.data.remote

import okhttp3.Interceptor

/** Release builds do not log HTTP traffic. */
internal fun debugInterceptors(): List<Interceptor> = emptyList()
