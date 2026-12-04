package com.aura.phone.core.contacts

import android.graphics.Bitmap
import android.graphics.Color
import com.aura.phone.core.model.ContactItem
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Generates compact vCard 3.0 QR payloads (without embedded photo blobs) and high-contrast
 * monochrome QR code Bitmaps using ZXing Core (Apache-2.0).
 */
object ContactQrGenerator {

    fun buildQrVcardPayload(
        contact: ContactItem,
        details: ContactDetailsFull? = null
    ): String {
        val draft = details?.draft
        val display = (details?.displayName ?: contact.displayName).trim()
        val first = draft?.firstName?.trim().orEmpty()
        val surname = draft?.surname?.trim().orEmpty()
        val phones = draft?.phones?.map { it.number.trim() }?.filter { it.isNotEmpty() }
            ?: contact.phones.map { it.number.trim() }.filter { it.isNotEmpty() }
        val emails = draft?.emails?.map { it.address.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val org = draft?.company?.trim().orEmpty()
        val title = draft?.jobTitle?.trim().orEmpty()

        return buildString {
            appendLine("BEGIN:VCARD")
            appendLine("VERSION:3.0")
            if (first.isNotEmpty() || surname.isNotEmpty()) {
                appendLine("N:${escapeVcard(surname)};${escapeVcard(first)};;;")
            }
            if (display.isNotEmpty()) {
                appendLine("FN:${escapeVcard(display)}")
            }
            phones.distinct().forEach { tel ->
                appendLine("TEL;TYPE=CELL:$tel")
            }
            emails.distinct().forEach { email ->
                appendLine("EMAIL:${escapeVcard(email)}")
            }
            if (org.isNotEmpty()) {
                appendLine("ORG:${escapeVcard(org)}")
            }
            if (title.isNotEmpty()) {
                appendLine("TITLE:${escapeVcard(title)}")
            }
            append("END:VCARD")
        }
    }

    fun generateQrBitmap(
        payload: String,
        sizePx: Int = 560,
        foregroundColor: Int = Color.BLACK,
        backgroundColor: Int = Color.WHITE
    ): Bitmap? {
        if (payload.isBlank() || sizePx <= 0) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 2
            )
            val matrix = MultiFormatWriter().encode(
                payload,
                BarcodeFormat.QR_CODE,
                sizePx,
                sizePx,
                hints
            )
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix.get(x, y)) foregroundColor else backgroundColor
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.getOrNull()
    }

    private fun escapeVcard(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace("\n", "\\n")
    }
}
