package ru.nikeboss.nova

import android.media.MediaRecorder
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object Voice {
    private var rec: MediaRecorder? = null
    var recording = false
        private set

    @Suppress("DEPRECATION")
    fun start(out: File) {
        rec = MediaRecorder().apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioChannels(1)
            setAudioSamplingRate(16000)
            setAudioEncodingBitRate(64000)
            setOutputFile(out.absolutePath)
            prepare()
            start()
        }
        recording = true
    }

    fun stop(): Boolean {
        val ok = try { rec?.stop(); true } catch (e: Exception) { false }
        try { rec?.release() } catch (e: Exception) {}
        rec = null
        recording = false
        return ok
    }

    fun transcribe(key: String, audio: File): String {
        val b = "----Nova" + System.currentTimeMillis()
        val c = URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.setRequestProperty("Authorization", "Bearer $key")
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$b")
        c.connectTimeout = 20000
        c.readTimeout = 60000
        c.doOutput = true
        c.setChunkedStreamingMode(8192)
        DataOutputStream(c.outputStream).use { out ->
            fun field(name: String, value: String) {
                out.writeBytes("--$b\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                out.write(value.toByteArray(Charsets.UTF_8))
                out.writeBytes("\r\n")
            }
            field("model", "whisper-large-v3-turbo")
            field("language", "ru")
            field("response_format", "json")
            field("temperature", "0")
            out.writeBytes("--$b\r\n")
            out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"voice.m4a\"\r\n")
            out.writeBytes("Content-Type: audio/mp4\r\n\r\n")
            audio.inputStream().use { it.copyTo(out) }
            out.writeBytes("\r\n--$b--\r\n")
        }
        val ok = c.responseCode in 200..299
        val raw = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (!ok) throw Exception("Whisper " + c.responseCode + ": " + raw.take(160))
        val text = JSONObject(raw).optString("text").trim()
        if (text.isEmpty()) throw Exception("Whisper не разобрал речь")
        return text
    }
}
