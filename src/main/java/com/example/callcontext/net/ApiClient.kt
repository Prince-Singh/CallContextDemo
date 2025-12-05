package com.example.callcontext.net

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {
	private val logging = HttpLoggingInterceptor().apply {
		level = HttpLoggingInterceptor.Level.BASIC
	}

	private val httpClient: OkHttpClient = OkHttpClient.Builder()
		.addInterceptor(logging)
		.connectTimeout(30, TimeUnit.SECONDS)
		.readTimeout(60, TimeUnit.SECONDS)
		.writeTimeout(60, TimeUnit.SECONDS)
		.build()

	@Volatile
	private var retrofit: Retrofit? = null

	private fun getRetrofit(): Retrofit {
		val current = retrofit
		if (current != null) return current
		val created = Retrofit.Builder()
			.baseUrl(ensureTrailingSlash(BackendConfig.BASE_URL))
			.client(httpClient)
			.addConverterFactory(GsonConverterFactory.create())
			.build()
		retrofit = created
		return created
	}

	private fun ensureTrailingSlash(url: String): String = if (url.endsWith("/")) url else "$url/"

	fun summarizeApi(): SummarizeApi = getRetrofit().create(SummarizeApi::class.java)
}
