package com.timife.paddleocr.ocr

import android.graphics.Point

data class OcrResult(
    val text: String,
    val confidence: Float,
    val polygon: List<Point>,
    val orientationDegrees: Int
)
