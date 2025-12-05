package com.example.callcontext.ui

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import com.example.callcontext.databinding.ActivityMainBinding
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var viewModel: MainViewModel

    private var selectedAudioUri: Uri? = null
    private var cachedAudioPath: String? = null

    private val openDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            selectedAudioUri = uri
            val displayName = queryDisplayName(contentResolver, uri) ?: uri.lastPathSegment ?: "audio"
            binding.tvSelectedFile.text = getString(com.example.callcontext.R.string.selected_file, displayName)
            cachedAudioPath = copyUriToCache(uri)
        } else {
            Toast.makeText(this, "No file selected", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        viewModel = ViewModelProvider(this, ViewModelProvider.AndroidViewModelFactory.getInstance(application))[MainViewModel::class.java]

        binding.btnSelectAudio.setOnClickListener {
            openDocument.launch(arrayOf("audio/*", "audio/wav", "audio/x-wav", "audio/mpeg"))
        }

        binding.btnTranscribe.setOnClickListener {
            val path = cachedAudioPath
            if (path.isNullOrEmpty()) {
                Toast.makeText(this, "Please select an audio file first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            viewModel.transcribeAndSummarize(path)
        }

        viewModel.isLoading.observe(this) { loading ->
            binding.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        }
        viewModel.transcript.observe(this) { t ->
            binding.tvTranscript.text = t
        }
        viewModel.summary.observe(this) { s ->
            binding.tvSummary.text = s
        }
        viewModel.error.observe(this) { e ->
            binding.tvError.visibility = if (e.isNullOrEmpty()) View.GONE else View.VISIBLE
            binding.tvError.text = e ?: ""
            e?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
        }
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIndex >= 0) {
                return cursor.getString(nameIndex)
            }
        }
        return null
    }

    private fun copyUriToCache(uri: Uri): String? {
        return try {
            val cacheFile = File.createTempFile("audio_sel_", ".bin", cacheDir)
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(cacheFile).use { output ->
                    val buf = ByteArray(8 * 1024)
                    while (true) {
                        val r = input.read(buf)
                        if (r == -1) break
                        output.write(buf, 0, r)
                    }
                    output.flush()
                }
            }
            cacheFile.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Failed to cache audio: ${e.message}", Toast.LENGTH_SHORT).show()
            null
        }
    }
}
