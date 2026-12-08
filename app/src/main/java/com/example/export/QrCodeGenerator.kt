package com.example.export

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter

object QrCodeGenerator {
    /**
     * Both symbols encode the same immutable local citizen UUID.
     * No personal details are exposed in a printed, publicly scannable symbol.
     */
    fun generate(internalIdOnly: String, sizePx: Int = 360): Bitmap =
        render(internalIdOnly, BarcodeFormat.QR_CODE, sizePx, sizePx)

    fun generateBarcode(internalIdOnly: String, widthPx: Int = 900, heightPx: Int = 150): Bitmap =
        render(internalIdOnly, BarcodeFormat.CODE_128, widthPx, heightPx)

    private fun render(value: String, format: BarcodeFormat, width: Int, height: Int): Bitmap {
        require(value.isNotBlank()) { "Citizen identifier must not be blank" }
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 1
        )
        val matrix = MultiFormatWriter().encode(value, format, width, height, hints)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (x in 0 until width) {
            for (y in 0 until height) {
                bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bmp
    }
}
