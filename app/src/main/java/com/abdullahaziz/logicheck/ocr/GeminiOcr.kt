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
 */
object GeminiOcr {

    private const val ENDPOINT =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"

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
- Do not merge two columns into one value.
"""

    data class Outcome(val rows: List<SheetRow>, val detail: String)

    /** Reads one photo. Throws nothing: a failure comes back as an empty outcome with a reason. */
    fun readSheet(apiKey: String, jpeg: ByteArray, pageIndex: Int): Outcome {
        if (apiKey.isBlank()) return Outcome(emptyList(), "gemini:no-key")
        val body = requestBody(jpeg)
        val response = try {
            post(apiKey, body)
        } catch (t: Throwable) {
            return Outcome(emptyList(), "gemini:network:${t.javaClass.simpleName}")
        }
        val text = extractText(response)
            ?: return Outcome(emptyList(), "gemini:no-text")
        val rows = parseRows(text, pageIndex)
        return if (rows.isEmpty()) Outcome(emptyList(), "gemini:no-rows") else Outcome(rows, "gemini:rows=${rows.size}")
    }

    private fun requestBody(jpeg: ByteArray): String {
        val payload = JSONObject().apply {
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
        }
        return payload.toString()
    }

    private fun post(apiKey: String, body: String): String {
        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30_000
            readTimeout = 90_000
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
            if (code !in 200..299) throw IllegalStateException("http $code")
            return text
        } finally {
            connection.disconnect()
        }
    }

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
