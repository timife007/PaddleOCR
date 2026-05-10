package com.timife.paddleocr.ocr

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.File

class OcrEngine(private val context: Context) : AutoCloseable {

    private var native: OCRPredictorNative? = null
    private val labels = mutableListOf<String>()

    @Volatile private var initialized = false

    fun init(
        modelAssetDir: String = DEFAULT_MODEL_DIR,
        labelAssetPath: String = DEFAULT_LABEL_PATH,
        cpuThreadNum: Int = 4,
        cpuPowerMode: String = "LITE_POWER_HIGH",
        useOpencl: Int = 0
    ): Boolean {
        if (initialized) return true

        val modelDir = copyAssetDirToCache(modelAssetDir)
        if (!File(modelDir, "det_db.nb").exists()) {
            Log.e(TAG, "Model files missing in $modelDir")
            return false
        }

        loadLabels(labelAssetPath)

        val config = OCRPredictorNative.Config().apply {
            this.useOpencl = useOpencl
            this.cpuThreadNum = cpuThreadNum
            this.cpuPower = cpuPowerMode
            this.detModelFilename = File(modelDir, "det_db.nb").absolutePath
            this.recModelFilename = File(modelDir, "rec_crnn.nb").absolutePath
            this.clsModelFilename = File(modelDir, "cls.nb").absolutePath
        }
        native = OCRPredictorNative(config)

        warmUp()
        initialized = true
        Log.i(TAG, "OcrEngine initialized")
        return true
    }

    fun recognize(
        bitmap: Bitmap,
        detLongSize: Int = 960,
        runDet: Boolean = true,
        runCls: Boolean = true,
        runRec: Boolean = true
    ): List<OcrResult> {
        val predictor = native ?: error("OcrEngine.init() was not called")

        val raw = predictor.runImage(
            bitmap,
            detLongSize,
            if (runDet) 1 else 0,
            if (runCls) 1 else 0,
            if (runRec) 1 else 0
        )
        return raw.map { it.toOcrResult() }
    }

    override fun close() {
        native?.destroy()
        native = null
        labels.clear()
        initialized = false
    }

    private fun OcrResultModel.toOcrResult(): OcrResult {
        val text = wordIndex.joinToString(separator = "") { idx ->
            if (idx in labels.indices) labels[idx] else "?"
        }
        val orientation = if (clsIdx.toInt() == 1) 180 else 0
        return OcrResult(
            text = text,
            confidence = confidence,
            polygon = points.toList(),
            orientationDegrees = orientation
        )
    }

    private fun warmUp() {
        val w = 64
        val h = 64
        val warmBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            native?.runImage(warmBitmap, 320, 1, 0, 0)
        } catch (t: Throwable) {
            Log.w(TAG, "Warmup threw (non-fatal)", t)
        } finally {
            warmBitmap.recycle()
        }
    }

    private fun loadLabels(assetPath: String) {
        labels.clear()
        labels += "blank"
        context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { labels += it }
        }
        labels += " "
    }

    private fun copyAssetDirToCache(assetDir: String): String {
        val outDir = File(context.cacheDir, assetDir)
        if (outDir.exists() && (outDir.listFiles()?.isNotEmpty() == true)) {
            return outDir.absolutePath
        }
        outDir.mkdirs()
        copyAssetDirRecursive(assetDir, outDir)
        return outDir.absolutePath
    }

    private fun copyAssetDirRecursive(srcAssetDir: String, dstDir: File) {
        val children = context.assets.list(srcAssetDir) ?: return
        for (name in children) {
            val srcPath = "$srcAssetDir/$name"
            val nestedChildren = context.assets.list(srcPath)
            if (nestedChildren != null && nestedChildren.isNotEmpty()) {
                val nested = File(dstDir, name).apply { mkdirs() }
                copyAssetDirRecursive(srcPath, nested)
            } else {
                context.assets.open(srcPath).use { input ->
                    File(dstDir, name).outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "OcrEngine"
        const val DEFAULT_MODEL_DIR = "models/en_PP-OCRv2"
        const val DEFAULT_LABEL_PATH = "labels/pupil_handwriting_dict.txt"
    }
}
