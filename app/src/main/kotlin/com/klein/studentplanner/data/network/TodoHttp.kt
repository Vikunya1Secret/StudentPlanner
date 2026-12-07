package com.klein.studentplanner.data.network

import com.google.gson.Gson
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

internal class AuthInterceptor(
    private val baseUrl: HttpUrl,
    private val token: () -> String?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val target = request.url
        if (target.scheme != baseUrl.scheme || target.host != baseUrl.host || target.port != baseUrl.port ||
            !target.encodedPath.startsWith(baseUrl.encodedPath)
        ) {
            throw IOException("Request outside TodoBackend")
        }
        val credential = try {
            token()
        } catch (_: SecurityException) {
            throw IOException("Backend credential unavailable")
        }
        val value = credential?.trim()?.takeIf { it.isNotEmpty() && it.all { char -> char in '!'..'~' } }
            ?: throw IOException("Backend credential unavailable")
        return chain.proceed(request.newBuilder().header("Authorization", "Bearer $value").build())
    }
}

internal fun todoHttpClient(baseUrl: HttpUrl, token: () -> String?): OkHttpClient = OkHttpClient.Builder()
    .addInterceptor(AuthInterceptor(baseUrl, token))
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .callTimeout(15, TimeUnit.SECONDS)
    .build()

internal fun todoApi(baseUrl: HttpUrl, client: OkHttpClient, gson: Gson): TodoApi = Retrofit.Builder()
    .baseUrl(baseUrl)
    .client(client)
    .addConverterFactory(GsonConverterFactory.create(gson))
    .build()
    .create(TodoApi::class.java)
