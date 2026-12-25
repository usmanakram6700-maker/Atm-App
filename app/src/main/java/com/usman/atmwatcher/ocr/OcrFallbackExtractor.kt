package com.usman.atmwatcher.ocr

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import android.view.Display
import androidx.annotation.RequiresApi
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.usman.atmwatcher.model.ExtractedNode
import com.usman.atmwatcher.model.NodeBounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.Executor
import kotlin.coroutines.resume

/**
 * Local, 100% on-device screenshot + ML Kit Text Recognition fallback.
 *
 * Used when:
 *  1. An ATM Details screen needs pixel color sampling for the 4 Device Health boxes, OR
 *  2. The target app renders as an opaque surface with no accessible text nodes.
 *
 * Screenshots stay strictly in RAM and are recycled immediately after processing.
 */
object OcrFallbackExtractor {

    private const val TAG = "OcrFallbackExtractor"

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * Captures a software [Bitmap] of the default display via [AccessibilityService.takeScreenshot]
     * on Android 11+ (API 30+). Returns `null` on older API levels or if capture fails.
     */
    suspend fun captureScreenshot(service: AccessibilityService): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Log.w(TAG, "takeScreenshot requires Android 11+ (API 30)")
            return null
        }
        return captureScreenshotApi30(service)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun captureScreenshotApi30(service: AccessibilityService): Bitmap? =
        suspendCancellableCoroutine { cont ->
            val executor = Executor { runnable -> runnable.run() }
            try {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    executor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            val hwBuffer = screenshot.hardwareBuffer
                            val colorSpace = screenshot.colorSpace
                            try {
                                val hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                                val softBitmap = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap?.recycle()
                                if (cont.isActive) cont.resume(softBitmap)
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to convert screenshot buffer to Bitmap", e)
                                if (cont.isActive) cont.resume(null)
                            } finally {
                                hwBuffer.close()
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            Log.w(TAG, "takeScreenshot failed with errorCode=$errorCode")
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "takeScreenshot threw exception", e)
                if (cont.isActive) cont.resume(null)
            }
        }

    /**
     * Runs on-device ML Kit OCR on [bitmap] and converts recognized text lines into
     * [ExtractedNode]s so [com.usman.atmwatcher.parser.ScreenParser] can parse them uniformly.
     */
    suspend fun extractNodesFromBitmap(bitmap: Bitmap): List<ExtractedNode> =
        withContext(Dispatchers.Default) {
            try {
                val inputImage = InputImage.fromBitmap(bitmap, 0)
                val visionText = recognizer.process(inputImage).await()
                val nodes = mutableListOf<ExtractedNode>()

                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        val rect = line.boundingBox
                        val bounds = if (rect != null) {
                            NodeBounds(rect.left, rect.top, rect.right, rect.bottom)
                        } else {
                            NodeBounds(0, 0, 0, 0)
                        }
                        val text = line.text.trim()
                        if (text.isNotEmpty()) {
                            nodes.add(ExtractedNode(text = text, bounds = bounds))
                        }
                    }
                }
                nodes
            } catch (e: Exception) {
                Log.e(TAG, "ML Kit OCR failed", e)
                emptyList()
            }
        }
}
