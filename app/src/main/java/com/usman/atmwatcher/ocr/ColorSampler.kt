package com.usman.atmwatcher.ocr

import android.graphics.Bitmap
import android.graphics.Color
import com.usman.atmwatcher.model.DeviceHealthKeys
import com.usman.atmwatcher.model.NodeBounds

/**
 * Samples background pixels of the 4 Device Health Summary boxes from an in-memory
 * local screenshot [Bitmap] to classify each box as healthy (green = true) or fault (red = false).
 *
 * The bitmap is never saved to disk or transmitted anywhere.
 */
object ColorSampler {

    /**
     * Samples each known box in [boxBounds]. If [boxBounds] is empty (e.g. opaque surface
     * where labels could not be localized), falls back to relative screen coordinates
     * matching the standard 2x2 Device Health Summary grid.
     */
    fun sampleDeviceHealth(
        bitmap: Bitmap,
        boxBounds: Map<String, NodeBounds>
    ): Map<String, Boolean> {
        val result = mutableMapOf<String, Boolean>()
        val effectiveBounds = if (boxBounds.isNotEmpty()) {
            boxBounds
        } else {
            defaultRelativeHealthBounds(bitmap.width, bitmap.height)
        }

        for ((deviceName, bounds) in effectiveBounds) {
            val isHealthy = sampleRegionGreenVsRed(bitmap, bounds)
            if (isHealthy != null) {
                result[deviceName] = isHealthy
            }
        }
        return result
    }

    /**
     * Samples pixels along the interior border/padding of [bounds] (avoiding text pixels in the
     * center) and classifies them using HSV hue & saturation.
     *
     * Returns:
     *  - `true` if green pixels dominate (Healthy)
     *  - `false` if red pixels dominate (Fault)
     *  - `null` if neither green nor red is clearly detected
     */
    fun sampleRegionGreenVsRed(bitmap: Bitmap, bounds: NodeBounds): Boolean? {
        if (bounds.isEmpty || bitmap.width <= 0 || bitmap.height <= 0) return null

        // Expand slightly around text bounds so we capture the card's colored background
        val padX = (bounds.width * 0.15f).toInt().coerceAtLeast(8)
        val padY = (bounds.height * 0.25f).toInt().coerceAtLeast(8)

        val left = (bounds.left - padX).coerceIn(0, bitmap.width - 1)
        val right = (bounds.right + padX).coerceIn(left + 1, bitmap.width)
        val top = (bounds.top - padY).coerceIn(0, bitmap.height - 1)
        val bottom = (bounds.bottom + padY).coerceIn(top + 1, bitmap.height)

        val width = right - left
        val height = bottom - top
        if (width < 4 || height < 4) return null

        var greenVotes = 0
        var redVotes = 0
        val hsv = FloatArray(3)

        val steps = 12
        val stepX = (width / steps).coerceAtLeast(1)
        val stepY = (height / steps).coerceAtLeast(1)

        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val pixel = bitmap.getPixel(x, y)
                Color.colorToHSV(pixel, hsv)
                val hue = hsv[0]        // 0..360
                val saturation = hsv[1] // 0..1
                val value = hsv[2]      // 0..1

                // Ignore white/gray/black text or neutral card backgrounds
                if (saturation >= 0.25f && value >= 0.20f) {
                    when {
                        hue in 70f..170f -> greenVotes++
                        hue <= 22f || hue >= 338f -> redVotes++
                    }
                }
                x += stepX
            }
            y += stepY
        }

        val totalVotes = greenVotes + redVotes
        if (totalVotes < 5) return null
        return greenVotes >= redVotes
    }

    /**
     * Fallback relative coordinates for the 2x2 DEVICE HEALTH SUMMARY grid in the UBL
     * ATM Details screen (calibrated from actual device screenshots: ~56%-71% screen height).
     */
    private fun defaultRelativeHealthBounds(w: Int, h: Int): Map<String, NodeBounds> {
        val col1Left = (w * 0.06f).toInt()
        val col1Right = (w * 0.47f).toInt()
        val col2Left = (w * 0.53f).toInt()
        val col2Right = (w * 0.94f).toInt()

        val row1Top = (h * 0.56f).toInt()
        val row1Bottom = (h * 0.62f).toInt()
        val row2Top = (h * 0.65f).toInt()
        val row2Bottom = (h * 0.71f).toInt()

        return mapOf(
            DeviceHealthKeys.CASH_DISPENSER to NodeBounds(col1Left, row1Top, col1Right, row1Bottom),
            DeviceHealthKeys.ENCRYPTOR to NodeBounds(col2Left, row1Top, col2Right, row1Bottom),
            DeviceHealthKeys.JOURNAL_PRINTER to NodeBounds(col1Left, row2Top, col1Right, row2Bottom),
            DeviceHealthKeys.RECEIPT_PRINTER to NodeBounds(col2Left, row2Top, col2Right, row2Bottom)
        )
    }
}
