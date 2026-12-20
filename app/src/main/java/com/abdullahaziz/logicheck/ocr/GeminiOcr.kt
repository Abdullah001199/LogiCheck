package com.abdullahaziz.logicheck.ocr

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Reads a sheet photo with Google's Gemini API.
 *
 * This is the accuracy path: the photo goes out once, the model returns the rows as JSON, and
 * nothing is stored anywhere except in the app's own database. The key lives on the device only
 * (see [com.abdullahaziz.logicheck.data.SecureKeyStore]); it is never compiled in, logged or sent
 * anywhere except to Google. When there is no key or no network, the caller falls back to the
 * on-device readers, so the app keeps working offline.
 *
 * Google's capacity moves around, so a short list of known-good models is tried in order: a 503
 * moves on to the next model, a 429 waits briefly and retries once. Whatever finally fails, the
 * caller gets the real reason, never a generic message.
 */
object GeminiOcr {

    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models/"

    /** Models that answered correctly when this was built, best first. */
    private val MODELS = listOf("gemini-flash-lite-latest", "gemini-3.6-flash", "gemini-3.5-flash-lite")

    private const val PROMPT = """
You are reading a photograph of a printed inventory sheet. The columns may be in any order and
may be in Arabic or English. Return ONLY a JSON array, with no prose and no markdown fences.
Each element must be an object with exactly these keys:
  "code": the item code, digits only
  "name": the item name, exactly as printed
  "batch": the batch or lot number, exactly as printed including any slash or dash
  "quantity": the quantity, digits only
  "page": the page number, as an integer
Rules:
- Read every data row in the photograph. Skip the header row and any totals row.
- Never guess. If a field cannot be read, use an empty string for it.
- Keep Arabic exactly as printed; do not translate and do not reverse it.
- Do not merge two columns into one value. The code, the name, the batch and the quantity are
  always four separate values.
"""

    data class Outcome(val rows: List<SheetRow>, val detail: String, val ok: Boolean)

    /** Reads one photo. Throws nothing: a failure comes back as an empty outcome with the reason. */
    fun readSheet(apiKey: String, jpeg: ByteArray, pageIndex: Int): Outcome {
        if (apiKey.isBlank()) return Outcome(emptyList(), "gemini:no-key", false)
        val body = imageRequest(jpeg)
        val call = call(apiKey, body)
        if (!call.ok) return Outcome(emptyList(), "gemini:${call.reason}", false)
        val text = extractText(call.body) ?: return Outcome(emptyList(), "gemini:empty-answer", false)
        val rows = parseRows(text, pageIndex)
        return if (rows.isEmpty()) {
            Outcome(emptyList(), "gemini:no-rows (${call.model})", false)
        } else {
            Outcome(rows, "gemini:rows=${rows.size} (${call.model})", true)
        }
    }

    /** Cheap round trip used by the "test the key" button in Settings. */
    fun testKey(apiKey: String): Outcome {
        if (apiKey.isBlank()) return Outcome(emptyList(), "لا يوجد مفتاح", false)
        val body = JSONObject().put(
            "contents",
            JSONArray().put(
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", "Reply with the single word OK."))
                )
            )
        ).toString()
        val call = call(apiKey, body)
        return if (call.ok) {
            val answer = extractText(call.body)?.trim().orEmpty()
            Outcome(emptyList(), "متصل - ${call.model} أجاب: ${answer.take(40)}", true)
        } else {
            Outcome(emptyList(), call.reason, false)
        }
    }

    private data class Call(val ok: Boolean, val body: String, val reason: String, val model: String)

    private fun call(apiKey: String, body: String): Call {
        var lastReason = "unknown"
        for (model in MODELS) {
            var attempt = 0
            while (attempt < 2) {
                attempt++
                val result = try {
                    post(apiKey, model, body)
                } catch (t: Throwable) {
                    Call(false, "", "network:${t.javaClass.simpleName}:${t.message.orEmpty().take(80)}", model)
                }
                if (result.ok) return result
                lastReason = result.reason
                when {
                    result.reason.startsWith("http 429") && attempt < 2 -> {
                        try {
                            Thread.sleep(1_500)
                        } catch (_: InterruptedException) {
                            return result
                        }
                    }
                    result.reason.startsWith("http 503") || result.reason.startsWith("http 404") -> break
                    else -> return result
                }
            }
        }
        return Call(false, "", lastReason, MODELS.last())
    }

    private fun post(apiKey: String, model: String, body: String): Call {
        val connection = (URL(BASE + model + ":generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { input ->
                val out = ByteArrayOutputStream()
                input.copyTo(out)
                out.toString("UTF-8")
            }.orEmpty()
            return if (code in 200..299) {
                Call(true, text, "", model)
            } else {
                Call(false, text, "http $code: " + errorMessage(text).take(160), model)
            }
        } finally {
            connection.disconnect()
        }
    }

    /** The API explains itself in the body; pass that through instead of inventing a message. */
    private fun errorMessage(body: String): String = try {
        val error = JSONObject(body).optJSONObject("error")
        val status = error?.optString("status").orEmpty()
        val message = error?.optString("message").orEmpty()
        listOf(status, message).filter { it.isNotBlank() }.joinToString(" - ").ifBlank { body.take(120) }
    } catch (_: Throwable) {
        body.take(120)
    }

    private fun imageRequest(jpeg: ByteArray): String = JSONObject().apply {
        put(
            "contents",
            JSONArray().put(
                JSONObject().put(
                    "parts",
                    JSONArray()
                        .put(JSONObject().put("text", PROMPT.trimIndent()))
                        .put(
                            JSONObject().put(
                                "inline_data",
                                JSONObject()
                                    .put("mime_type", "image/jpeg")
                                    .put("data", android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP))
                            )
                        )
                )
            )
        )
        put("generationConfig", JSONObject().put("temperature", 0).put("responseMimeType", "application/json"))
    }.toString()

    /** Pulls the model's text out of the API envelope, or null when the response is not usable. */
    private fun extractText(response: String): String? {
        return try {
            val root = JSONObject(response)
            val candidates = root.optJSONArray("candidates") ?: return null
            val builder = StringBuilder()
            for (i in 0 until candidates.length()) {
                val parts = candidates.optJSONObject(i)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts") ?: continue
                for (p in 0 until parts.length()) {
                    parts.optJSONObject(p)?.optString("text")?.let { builder.append(it) }
                }
            }
            builder.toString().ifBlank { null }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Validates before anything reaches the list: only a well formed array of objects with the
     * expected keys becomes rows, and one bad element is skipped rather than aborting the read.
     */
    fun parseRows(text: String, pageIndex: Int): List<SheetRow> {
        val start = text.indexOf('[')
        val end = text.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val array = try {
            JSONArray(text.substring(start, end + 1))
        } catch (_: Throwable) {
            return emptyList()
        }
        val rows = mutableListOf<SheetRow>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val code = obj.optString("code").trim()
            val name = obj.optString("name").trim()
            val batch = obj.optString("batch").trim()
            val quantity = obj.optString("quantity").trim()
            val digits = quantity.filter { it.isDigit() }
            if (code.isBlank() && name.isBlank() && digits.isBlank()) continue
            val warnings = mutableListOf<String>()
            if (code.filter { it.isDigit() }.length < 4) warnings.add("الكود غير واضح")
            if (batch.isBlank()) warnings.add("التشغيلة غير واضحة")
            if (digits.isBlank()) warnings.add("راجع الكمية")
            rows.add(
                SheetRow(
                    code = code.filter { it.isDigit() },
                    description = name,
                    batch = batch,
                    qtyText = digits,
                    needsReview = warnings.isNotEmpty(),
                    warning = warnings.takeIf { it.isNotEmpty() }?.joinToString(" • "),
                    codeDoubtful = code.filter { it.isDigit() }.length < 4,
                    batchDoubtful = batch.isBlank(),
                    qtyDoubtful = digits.isBlank()
                )
            )
        }
        return rows
    }
}
