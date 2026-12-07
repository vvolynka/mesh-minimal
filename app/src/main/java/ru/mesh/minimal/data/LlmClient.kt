package ru.mesh.minimal.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import ru.mesh.minimal.log.DebugLog
import java.util.concurrent.TimeUnit

/**
 * Необязательный помощник для ЦДЗ: отправляет текст задания в любой
 * OpenAI-совместимый `/chat/completions` и возвращает ответ.
 *
 * Ключ хранится только в DataStore устройства и никогда не пишется в логи.
 */
class LlmClient(
    private val client: OkHttpClient = defaultClient(),
) {

    suspend fun analyze(settings: LlmSettings, title: String, material: String): String =
        withContext(Dispatchers.IO) {
            if (!settings.isConfigured) {
                throw MeshApi.MeshException(
                    400,
                    "llm-not-configured",
                    "Сначала укажите API-ключ в профиле.",
                )
            }
            if (material.isBlank()) {
                throw MeshApi.MeshException(
                    400,
                    "llm-empty",
                    "Не удалось прочитать текст задания на странице.",
                )
            }

            val endpoint = settings.baseUrl.trim().trimEnd('/') + "/chat/completions"
            val body = JSONObject()
                .put("model", settings.model.trim())
                .put("temperature", 0.2)
                .put("max_tokens", 1400)
                .put(
                    "messages",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("role", "system")
                                .put(
                                    "content",
                                    "Ты — терпеливый школьный наставник. Объясняй по-русски, " +
                                        "кратко и по шагам. Не выдавай только готовый ответ: " +
                                        "покажи ход решения и проверь понимание. Если в задании " +
                                        "несколько вопросов, разбери каждый.",
                                ),
                        )
                        .put(
                            JSONObject()
                                .put("role", "user")
                                .put(
                                    "content",
                                    "Задание: $title\n\nТекст со страницы ЦДЗ:\n" +
                                        material.take(MAX_MATERIAL) +
                                        "\n\nПомоги разобраться с этим заданием.",
                                ),
                        ),
                )
                .toString()
                .toRequestBody(JSON)

            val request = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer ${settings.apiKey.trim()}")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .post(body)
                .build()

            DebugLog.i("LLM", "→ запрос к ${endpoint.substringAfter("://").substringBefore('/')}")
            val startedAt = System.currentTimeMillis()
            try {
                client.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    val elapsed = System.currentTimeMillis() - startedAt
                    if (!response.isSuccessful) {
                        DebugLog.w("LLM", "← ${response.code} · ${elapsed}мс")
                        throw MeshApi.MeshException(
                            response.code,
                            "llm-http",
                            when (response.code) {
                                401, 403 -> "API-ключ не принят. Проверьте ключ и адрес сервиса."
                                404 -> "Сервис ИИ не найден. Проверьте базовый URL."
                                429 -> "Слишком много запросов к ИИ. Попробуйте позже."
                                else -> "Сервис ИИ ответил ошибкой ${response.code}."
                            },
                        )
                    }
                    val content = parseContent(text)
                    if (content.isBlank()) {
                        throw MeshApi.MeshException(
                            502,
                            "llm-empty",
                            "Сервис ИИ вернул пустой ответ.",
                        )
                    }
                    DebugLog.i("LLM", "← 200 · ${elapsed}мс · ${content.length} символов")
                    content
                }
            } catch (error: MeshApi.MeshException) {
                throw error
            } catch (error: Exception) {
                DebugLog.e("LLM", "Ошибка запроса к ИИ", error)
                throw MeshApi.MeshException(
                    502,
                    "llm-network",
                    "Не удалось связаться с сервисом ИИ. Проверьте интернет и адрес.",
                )
            }
        }

    private fun parseContent(raw: String): String {
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: runCatching { JSONTokener(raw).nextValue() as? JSONObject }.getOrNull()
            ?: return raw.trim()
        root.optJSONObject("error")?.let { error ->
            val message = error.optString("message")
            if (message.isNotBlank()) {
                throw MeshApi.MeshException(400, "llm-error", "ИИ: $message")
            }
        }
        val choices = root.optJSONArray("choices") ?: return ""
        val first = choices.optJSONObject(0) ?: return ""
        first.optJSONObject("message")?.optString("content")?.let { return it.trim() }
        return first.optString("text").trim()
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private const val MAX_MATERIAL = 16_000

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
