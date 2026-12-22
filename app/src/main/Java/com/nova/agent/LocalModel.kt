package com.nova.agent

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class LocalModel(private val context: Context) {
    companion object {
        const val MODEL_URL = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf"
        const val MODEL_NAME = "qwen2.5-0.5b-instruct-q4_k_m.gguf"
        init { System.loadLibrary("nova_llama") }
    }
    private external fun nativeLoad(path: String): Boolean
    private external fun nativeGenerate(prompt: String, maxTokens: Int): String
    private external fun nativeRelease()
    val modelFile get() = File(context.filesDir, MODEL_NAME)
    fun isDownloaded() = modelFile.exists() && modelFile.length() > 100_000_000L
    fun download(onProgress: (Int) -> Unit) {
        val part = File(context.filesDir, "$MODEL_NAME.part")
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000; readTimeout = 60_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "NovaAndroid/1.0")
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) error("Model download failed: HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong
            connection.inputStream.use { input -> FileOutputStream(part).use { output ->
                val buffer = ByteArray(1024 * 1024); var done = 0L
                while (true) { val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n); done += n; if (total > 0) onProgress(((done * 100) / total).toInt()) }
                output.fd.sync()
            } }
            if (part.length() < 100_000_000L) error("Downloaded file is unexpectedly small; check the model URL.")
            if (modelFile.exists()) modelFile.delete()
            if (!part.renameTo(modelFile)) error("Could not save the model file.")
            onProgress(100)
        } finally { connection.disconnect() }
    }
    fun load(): Boolean = isDownloaded() && nativeLoad(modelFile.absolutePath)
    fun answer(prompt: String): String = nativeGenerate(prompt, 256)
    fun close() = nativeRelease()
}
