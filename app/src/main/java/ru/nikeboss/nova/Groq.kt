package ru.nikeboss.nova

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Groq {
    var model = "openai/gpt-oss-20b"
    private val fallbacks = listOf("openai/gpt-oss-120b", "qwen/qwen3.8-27b")

    private const val SYSTEM = """Ты — Нова, голосовой ассистент в телефоне Android.
Отвечай СТРОГО одним JSON-объектом, без markdown и без текста вокруг.
Варианты:
{"action":"open","target":"calculator"} — открыть приложение
{"action":"panel","target":"bluetooth"} — открыть переключатель (bluetooth, nfc, wifi)
{"action":"say","text":"короткий ответ по-русски"} — ответить или поболтать
Доступные приложения: calculator, telegram, settings, chrome, youtube, camera.
Если просят открыть то, чего нет в списке — верни say с извинением."""

    fun ask(key: String, user: String): JSONObject {
        var last: Exception? = null
        for (m in listOf(model) + fallbacks) {
            try { return askOnce(key, user, m) } catch (e: Exception) { last = e }
        }
        throw last ?: Exception("Нет ответа от Groq")
    }

    private fun askOnce(key: String, user: String, m: String): JSONObject {
        val body = JSONObject()
            .put("model", m)
            .put("temperature", 0)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", SYSTEM))
                .put(JSONObject().put("role", "user").put("content", user)))
        val c = URL("https://api.groq.com/openai/v1/chat/completions").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.setRequestProperty("Authorization", "Bearer $key")
        c.setRequestProperty("Content-Type", "application/json")
        c.connectTimeout = 15000
        c.readTimeout = 45000
        c.doOutput = true
        c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val ok = c.responseCode in 200..299
        val raw = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (!ok) throw Exception(m + " → " + c.responseCode + ": " + raw.take(150))
        val content = JSONObject(raw).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").optString("content").trim()
        if (!content.contains("{")) throw Exception("$m вернул пустой ответ")
        return JSONObject("{" + content.substringAfter("{").substringBeforeLast("}") + "}")
    }
}
