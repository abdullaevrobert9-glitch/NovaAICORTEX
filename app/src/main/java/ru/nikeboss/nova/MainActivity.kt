package ru.nikeboss.nova

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var log: TextView
    private lateinit var keyBox: EditText
    private lateinit var modelBox: EditText
    private lateinit var micBtn: Button
    private lateinit var tts: TextToSpeech
    private val prefs by lazy { getSharedPreferences("nova", MODE_PRIVATE) }
    private val ui = Handler(Looper.getMainLooper())
    private val autoStop = Runnable { if (Voice.recording) stopAndSend() }
    private val audio by lazy { File(cacheDir, "voice.m4a") }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        tts = TextToSpeech(this) { tts.setLanguage(Locale("ru")) }
        Groq.model = prefs.getString("model", Groq.model) ?: Groq.model

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        log = TextView(this).apply { text = "Нова на связи ✦"; textSize = 18f }
        keyBox = EditText(this).apply { hint = "Groq API ключ (gsk_…)"; setText(prefs.getString("key", "") ?: "") }
        modelBox = EditText(this).apply { hint = "модель"; setText(Groq.model) }
        val saveBtn = Button(this).apply { text = "Сохранить ключ" }
        val islandBtn = Button(this).apply { text = "Островок: вкл / выкл" }
        micBtn = Button(this).apply { text = "🎤 Говори" }
        listOf(log, keyBox, modelBox, saveBtn, islandBtn, micBtn).forEach { root.addView(it) }
        setContentView(root)

        val need = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }.toTypedArray()
        if (need.isNotEmpty()) requestPermissions(need, 2)

        saveBtn.setOnClickListener {
            val m = modelBox.text.toString().trim()
            prefs.edit().putString("key", keyBox.text.toString().trim()).putString("model", m).apply()
            if (m.isNotEmpty()) Groq.model = m
            toast("Сохранила")
        }
        islandBtn.setOnClickListener { toggleIsland() }
        micBtn.setOnClickListener { micTap() }
    }

    private fun micTap() {
        if (Voice.recording) { stopAndSend(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3); return
        }
        try {
            Voice.start(audio)
            micBtn.text = "⏹ Стоп и отправить"
            log.text = "Слушаю…"
            IslandService.setState("слушаю…")
            ui.postDelayed(autoStop, 15000)
        } catch (e: Exception) { toast("Микрофон недоступен") }
    }

    private fun stopAndSend() {
        ui.removeCallbacks(autoStop)
        micBtn.text = "🎤 Говори"
        if (!Voice.stop()) { toast("Слишком коротко — скажи фразу целиком"); IslandService.setState("Нова"); return }
        log.text = "Распознаю…"
        IslandService.setState("думаю…")
        val key = prefs.getString("key", "") ?: ""
        if (key.isEmpty()) { toast("Сначала вставь ключ"); return }
        Thread {
            try {
                val said = Voice.transcribe(key, audio)
                runOnUiThread { log.text = "Ты сказал: $said; process(said) }
            } catch (e: Exception) {
                runOnUiThread { toast(e.message ?: "Ошибка сети"); IslandService.setState("Нова") }
            }
        }.start()
    }

    private fun process(said: String) {
        IslandService.setState("думаю…")
        val key = prefs.getString("key", "") ?: ""
        if (key.isEmpty()) { local(said.lowercase().replace('ё', 'е')); return }
        Thread {
            try {
                val answer = Groq.ask(key, said)
                runOnUiThread { exec(answer) }
            } catch (e: Exception) {
                runOnUiThread { toast(e.message ?: "Ошибка сети"); local(said.lowercase()) }
            }
        }.start()
    }

    private fun exec(j: org.json.JSONObject) {
        when (j.optString("action")) {
            "open" -> openApp(j.optString("target"))
            "panel" -> startActivity(Intent(when (j.optString("target")) {
                "nfc" -> "android.settings.NFC_SETTINGS"
                "wifi" -> Settings.ACTION_WIFI_SETTINGS
                else -> Settings.ACTION_BLUETOOTH_SETTINGS
            }))
            else -> say(j.optString("text", "Не поняла"))
        }
    }

    private fun openApp(target: String) {
        if (target == "camera") { startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); return }
        val list = when (target) {
            "calculator" -> listOf("com.android.calculator2", "com.sec.android.app.popupcalculator",
                "com.google.android.calculator", "com.miui.calculator")
            "telegram" -> listOf("org.telegram.messenger", "org.telegram.messenger.web")
            "settings" -> listOf("com.android.settings")
            "chrome" -> listOf("com.android.chrome")
            "youtube" -> listOf("com.google.android.youtube")
            else -> listOf(target)
        }
        for (p in list) {
            val i = packageManager.getLaunchIntentForPackage(p)
            if (i != null) { IslandService.setState("открываю"); startActivity(i); return }
        }
        say("Не нашла приложение")
    }

    private fun local(t: String) {
        when {
            "калькулятор" in t -> openApp("calculator")
            "телеграм" in t -> openApp("telegram")
            "настройки" in t -> openApp("settings")
            "блютуз" in t || "bluetooth" in t -> startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            "nfc" in t || "нфс" in t -> startActivity(Intent("android.settings.NFC_SETTINGS"))
            else -> say("Не поняла команду")
        }
    }

    private fun toggleIsland() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val i = Intent(this, IslandService::class.java)
        if (IslandService.running) stopService(i) else startForegroundService(i)
    }

    private fun say(s: String) {
        log.text = s
        IslandService.setState(s.take(24))
        tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "nova")
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        ui.removeCallbacks(autoStop)
        if (Voice.recording) Voice.stop()
        tts.shutdown()
        super.onDestroy()
    }
}
