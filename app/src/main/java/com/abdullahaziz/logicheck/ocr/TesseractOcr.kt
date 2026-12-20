package com.abdullahaziz.logicheck.ocr

import android.content.Context
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/**
 * Owns the single on-device Tesseract instance (the library is not thread-safe) and
 * makes sure the Arabic + English trained data shipped in the APK is unpacked where
 * Tesseract can read it. Everything here works with no network.
 */
object TesseractOcr {

    const val LANGUAGES = "ara+eng"
    private const val ASSET_DIR = "tessdata"

    sealed class EngineResult {
        data class Ready(val api: TessBaseAPI) : EngineResult()
        data class Failed(val reason: String) : EngineResult()
    }

    private var api: TessBaseAPI? = null
    private var failure: String? = null

    @Synchronized
    fun engine(context: Context): EngineResult {
        api?.let { return EngineResult.Ready(it) }
        failure?.let { return EngineResult.Failed(it) }

        val dataPath = File(context.filesDir, "tesseract")
        val tessdata = File(dataPath, ASSET_DIR)
        return try {
            if (!tessdata.exists()) tessdata.mkdirs()
            copyIfMissing(context, tessdata, "ara.traineddata")
            copyIfMissing(context, tessdata, "eng.traineddata")

            val created = TessBaseAPI()
            if (!created.init(dataPath.absolutePath, LANGUAGES)) {
                created.recycle()
                failure = "تعذر تشغيل محرك القراءة (tessdata غير صالح)"
                return EngineResult.Failed(failure!!)
            }
            created.setVariable("user_defined_dpi", "300")
            created.setVariable("preserve_interword_spaces", "1")
            created.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
            api = created
            EngineResult.Ready(created)
        } catch (t: Throwable) {
            failure = "تعذر تشغيل محرك القراءة: ${t.message ?: t.javaClass.simpleName}"
            EngineResult.Failed(failure!!)
        }
    }

    /** One-line report used by the scan screen so a screenshot says what actually broke. */
    fun diagnostics(context: Context): String {
        val tessdata = File(File(context.filesDir, "tesseract"), ASSET_DIR)
        val ara = File(tessdata, "ara.traineddata")
        val eng = File(tessdata, "eng.traineddata")
        val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "?"
        val state = when {
            api != null -> "ready"
            failure != null -> "failed"
            else -> "not-started"
        }
        return buildString {
            append("engine=").append(state)
            failure?.let { append(" (").append(it).append(")") }
            append(" | ara=").append(if (ara.exists()) "${ara.length() / 1024}KB" else "missing")
            append(" | eng=").append(if (eng.exists()) "${eng.length() / 1024}KB" else "missing")
            append(" | abi=").append(abi)
        }
    }

    @Synchronized
    fun release() {
        runCatching { api?.recycle() }
        api = null
    }

    private fun copyIfMissing(context: Context, targetDir: File, name: String) {
        val target = File(targetDir, name)
        if (target.exists() && target.length() > 0) return
        context.assets.open("$ASSET_DIR/$name").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }
}
