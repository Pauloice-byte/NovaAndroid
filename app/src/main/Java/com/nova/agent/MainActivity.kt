package com.nova.agent

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.provider.Settings
import android.net.Uri
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var model: LocalModel
    private lateinit var chat: TextView
    private lateinit var status: TextView
    private lateinit var prompt: EditText
    private lateinit var scroll: ScrollView
    private var modelReady = false
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        model = LocalModel(this)
        chat = findViewById(R.id.chat); status = findViewById(R.id.status)
        prompt = findViewById(R.id.prompt); scroll = findViewById(R.id.scroll)
        tts = TextToSpeech(this, this)
        findViewById<Button>(R.id.modelButton).setOnClickListener { downloadModel() }
        findViewById<Button>(R.id.send).setOnClickListener { send() }
        findViewById<ImageButton>(R.id.mic).setOnClickListener { listen() }
        findViewById<Button>(R.id.accessButton).setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 12)
        }
        if (model.isDownloaded()) loadModel() else status.text = "Ready · Download the local model once to enable offline AI"
    }

    private fun append(who: String, text: String) {
        chat.append("\n\n$who\n$text")
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun downloadModel() {
        val button = findViewById<Button>(R.id.modelButton)
        button.isEnabled = false; button.text = "DOWNLOADING…"
        status.text = "Downloading a public open-weight model. Wi-Fi recommended."
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { model.download { p -> runOnUiThread { button.text = "DOWNLOADING $p%" } } }
                append("NOVA", "Model downloaded. Loading it into memory…")
                loadModel()
            } catch (e: Exception) {
                status.text = "Download failed"
                append("NOVA", "Could not download the model: ${e.message}. Check your connection and try again.")
                button.isEnabled = true; button.text = "RETRY MODEL DOWNLOAD"
            }
        }
    }

    private fun loadModel() {
        status.text = "Loading local AI model…"
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { model.load() }.getOrDefault(false) }
            modelReady = ok
            status.text = if (ok) "Local AI ready · On-device inference · No API key" else "Model could not be loaded · Check available memory and model file"
            findViewById<Button>(R.id.modelButton).apply { isEnabled = true; text = if (ok) "LOCAL MODEL READY" else "RETRY MODEL DOWNLOAD" }
            if (ok) append("NOVA", "I'm online locally. Your prompts are processed on this phone, not sent to an AI API.")
        }
    }

    private fun send() {
        val text = prompt.text.toString().trim()
        if (text.isEmpty()) return
        prompt.setText(""); append("YOU", text)
        lifecycleScope.launch {
            val action = handleCommand(text)
            if (action != null) { append("NOVA", action); speak(action); return@launch }
            if (!modelReady) {
                val msg = "I can perform basic local commands now, but conversational AI needs the local model. Tap DOWNLOAD LOCAL AI MODEL first."
                append("NOVA", msg); speak(msg); return@launch
            }
            status.text = "Thinking locally…"
            val answer = withContext(Dispatchers.IO) {
                runCatching { model.answer("<|im_start|>system\nYou are Nova, a practical Android assistant. Be concise, honest, and never claim to have performed an action unless it happened. If a request needs permissions you do not have, explain that.\n<|im_end|>\n<|im_start|>user\n$text\n<|im_end|>\n<|im_start|>assistant\n") }.getOrElse { "Local inference failed: ${it.message}" }
            }
            status.text = "Local AI ready · No API"
            append("NOVA", answer); speak(answer)
        }
    }

    private suspend fun handleCommand(text: String): String? {
        val t = text.lowercase(Locale.ROOT)
        if (t.startsWith("remind me")) {
            val seconds = when { "10 minutes" in t -> 600L; "30 minutes" in t -> 1800L; "1 hour" in t -> 3600L; "tomorrow" in t -> 86400L; else -> null }
            if (seconds == null) return "I can currently schedule reminders for 10 minutes, 30 minutes, 1 hour or tomorrow. Example: Remind me in 30 minutes to check the reports."
            val req = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(seconds, TimeUnit.SECONDS).setInputData(workDataOf("message" to text.removePrefix("Remind me "))).build()
            WorkManager.getInstance(this).enqueue(req)
            return "Reminder scheduled. Android may delay background notifications due to battery optimisation."
        }
        if (t.startsWith("open ")) {
            val target = t.removePrefix("open ").trim()
            val apps = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
            val match = apps.firstOrNull { packageManager.getApplicationLabel(it).toString().lowercase(Locale.ROOT).contains(target) }
            if (match != null) {
                val launch = packageManager.getLaunchIntentForPackage(match.packageName)
                if (launch != null) { startActivity(launch); return "Opening ${packageManager.getApplicationLabel(match)}." }
            }
            if (target.contains("settings")) { startActivity(Intent(Settings.ACTION_SETTINGS)); return "Opening Settings." }
            if (target.contains("chrome") || target.contains("browser")) { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))); return "Opening the browser." }
            return "I couldn't find an installed app matching '$target'. Try its visible app name."
        }
        if (t == "go home" || t == "home screen") { NovaAccessibilityService.instance?.performHome(); return "Going to the home screen, if Accessibility access is enabled." }
        if (t == "go back") { NovaAccessibilityService.instance?.performBack(); return "Going back, if Accessibility access is enabled." }
        if (t.contains("read screen") || t.contains("what is on my screen")) {
            val visible = NovaScreenState.latestText
            return if (visible.isBlank()) "I can't read the current screen yet. Enable Nova's Accessibility Service, then try again." else "Visible screen text:\n${visible.take(5000)}"
        }
        return null
    }

    private fun listen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 10); return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Nova")
        }
        runCatching { startActivityForResult(intent, 11) }.onFailure { append("NOVA", "No compatible speech recognition service is installed.") }
    }

    @Deprecated("Activity result compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 11 && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) { prompt.setText(spoken); send() }
        }
    }

    private fun speak(text: String) { tts?.speak(text.take(3000), TextToSpeech.QUEUE_FLUSH, null, "nova-response") }
    override fun onInit(statusCode: Int) { if (statusCode == TextToSpeech.SUCCESS) tts?.language = Locale.US }
    override fun onDestroy() { tts?.stop(); tts?.shutdown(); if (modelReady) model.close(); super.onDestroy() }
}
