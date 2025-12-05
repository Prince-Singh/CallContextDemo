package com.example.callcontext.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.example.callcontext.data.WhisperRepository
import com.example.callcontext.data.BackendSummarizerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {

	private val whisperRepository = WhisperRepository(app)
	private val backendRepo = BackendSummarizerRepository()

	private val _isLoading = MutableLiveData(false)
	val isLoading: LiveData<Boolean> = _isLoading

	private val _transcript = MutableLiveData("")
	val transcript: LiveData<String> = _transcript

	private val _summary = MutableLiveData("")
	val summary: LiveData<String> = _summary

	private val _keyPoints = MutableLiveData<List<String>>(emptyList())
	val keyPoints: LiveData<List<String>> = _keyPoints

	private val _actionItems = MutableLiveData<List<String>>(emptyList())
	val actionItems: LiveData<List<String>> = _actionItems

	private val _error = MutableLiveData<String?>(null)
	val error: LiveData<String?> = _error

	fun transcribeAndSummarize(audioPath: String) {
		_error.postValue(null)
		_isLoading.postValue(true)
		viewModelScope.launch(Dispatchers.IO) {
			val result = whisperRepository.transcribeAudioFile(audioPath)
			if (result.startsWith("ERROR:")) {
				_error.postValue(result)
				_transcript.postValue("")
				_summary.postValue("")
				_keyPoints.postValue(emptyList())
				_actionItems.postValue(emptyList())
				_isLoading.postValue(false)
				return@launch
			}
			_transcript.postValue(result)

			// Call backend for LLM summarization
			when (val resp = backendRepo.summarize(result, language = "en", maxSentences = 4)) {
				is Result.Success -> {
					val data = resp.getOrNull()
					_summary.postValue(data?.summary ?: "")
					_keyPoints.postValue(data?.key_points ?: emptyList())
					_actionItems.postValue(data?.action_items ?: emptyList())
				}
				is Result.Failure -> {
					_error.postValue("Backend summarize failed: ${resp.exceptionOrNull()?.message}")
				}
			}
			_isLoading.postValue(false)
		}
	}
}
