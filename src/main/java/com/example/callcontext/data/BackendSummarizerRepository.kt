package com.example.callcontext.data

import com.example.callcontext.net.ApiClient
import com.example.callcontext.net.SummarizeRequest
import com.example.callcontext.net.SummarizeResponse

class BackendSummarizerRepository {
	suspend fun summarize(transcript: String, language: String = "en", maxSentences: Int = 4): Result<SummarizeResponse> {
		return try {
			val api = ApiClient.summarizeApi()
			val resp = api.summarize(SummarizeRequest(transcript, language, maxSentences))
			Result.success(resp)
		} catch (e: Exception) {
			Result.failure(e)
		}
	}
}
