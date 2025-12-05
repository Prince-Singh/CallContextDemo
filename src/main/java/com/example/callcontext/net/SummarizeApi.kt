package com.example.callcontext.net

import retrofit2.http.Body
import retrofit2.http.POST

data class SummarizeRequest(
	val transcript: String,
	val language: String = "en",
	val max_summary_sentences: Int = 4
)

data class SummarizeResponse(
	val summary: String,
	val key_points: List<String>,
	val action_items: List<String>
)

interface SummarizeApi {
	@POST("/summarize")
	suspend fun summarize(@Body req: SummarizeRequest): SummarizeResponse
}
