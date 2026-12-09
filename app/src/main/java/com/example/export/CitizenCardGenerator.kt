package com.example.export

import android.content.Context
import android.graphics.Bitmap
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.TextUtils
import com.example.data.local.AppSettingsEntity
import com.example.data.local.PersonEntity
import com.example.data.local.CitizenCardEntity
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Official citizen card template. Coordinates follow the supplied 3:2 reference artwork:
 * navy/gold header, emblem at top-right, portrait left, citizen fields center,
 * QR at right, official seal lower-left and Code-128 barcode lower-right.
 */
object CitizenCardGenerator {
    private const val W = 1536
    private const val H = 1024
    private val navy = Color.rgb(5, 39, 91)
    private val deepNavy = Color.rgb(3, 27, 68)
    private val gold = Color.rgb(242, 190, 28)
    private val pale = Color.rgb(246, 248, 253)
    private val dateFormat = SimpleDateFormat("yyyy/MM/dd", Locale("ar"))

    fun renderCardBitmap(
        context: Context,
        person: PersonEntity,
        neighborhoodName: String,
        squareName: String,
        settings: AppSettingsEntity?,
        card: CitizenCardEntity? = null
    ): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(pale)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Pale patterned paper and rounded double border
        p.color = Color.rgb(239, 244, 253)
        c.drawRoundRect(RectF(8f, 8f, 1528f, 1016f), 52f, 52f, p)
        p.color = Color.rgb(226, 234, 247)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        for (x in -300..1700 step 46) {
            c.drawLine(x.toFloat(), 250f, (x + 760).toFloat(), 1010f, p)
            c.drawLine(x.toFloat(), 1010f, (x + 760).toFloat(), 250f, p)
        }
        p.color = gold
        p.strokeWidth = 5f
        c.drawRoundRect(RectF(8f, 8f, 1528f, 1016f), 52f, 52f, p)
        p.color = navy
        p.strokeWidth = 3f
        c.drawRoundRect(RectF(15f, 15f, 1521f, 1009f), 46f, 46f, p)
        p.style = Paint.Style.FILL

        // Sweeping navy header and gold lower edge
        val header = Path().apply {
            moveTo(12f, 12f); lineTo(1524f, 12f); lineTo(1524f, 205f)
            cubicTo(1320f, 260f, 1110f, 245f, 900f, 250f)
            cubicTo(620f, 255f, 390f, 210f, 12f, 270f); close()
        }
        p.color = navy
        c.drawPath(header, p)
        p.color = gold
        val goldEdge = Path().apply {
            moveTo(12f, 246f); cubicTo(380f, 188f, 620f, 242f, 900f, 226f)
            cubicTo(1160f, 218f, 1350f, 242f, 1524f, 190f)
            lineTo(1524f, 212f); cubicTo(1320f, 268f, 1110f, 258f, 900f, 250f)
            cubicTo(620f, 265f, 390f, 230f, 12f, 278f); close()
        }
        c.drawPath(goldEdge, p)

        val bold = OfficialAssetsHelper.loadArabicTypeface(context, true)
        val regular = OfficialAssetsHelper.loadArabicTypeface(context, false)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; typeface = bold; textSize = 82f; textAlign = Paint.Align.CENTER
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gold; typeface = bold; textSize = 54f; textAlign = Paint.Align.CENTER
        }
        c.drawText(settings?.organizationTitle?.ifBlank { "السلطة المحلية" } ?: "السلطة المحلية", 770f, 105f, titlePaint)
        c.drawText("إدارة المساعدات والمنظمات", 770f, 190f, subtitlePaint)

        // Official emblem at upper right
        val eagle = OfficialAssetsHelper.loadEagleEmblemBitmap(context, settings)
        drawContained(c, eagle, RectF(1215f, 22f, 1510f, 232f))

        // Citizen portrait on the left
        val photoBox = RectF(55f, 278f, 414f, 680f)
        p.color = Color.WHITE
        c.drawRoundRect(photoBox, 34f, 34f, p)
        val photo = person.photoLocalPath?.let(::File)?.takeIf { it.exists() }?.let {
            BitmapFactory.decodeFile(it.absolutePath)
        }
        if (photo != null) {
            drawCover(c, photo, RectF(68f, 291f, 401f, 667f))
            if (!photo.isRecycled) photo.recycle()
        } else {
            p.color = Color.rgb(151, 160, 179)
            c.drawRoundRect(RectF(68f, 291f, 401f, 667f), 25f, 25f, p)
            val silhouette = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(218, 223, 234) }
            c.drawCircle(235f, 420f, 92f, silhouette)
            c.drawRoundRect(RectF(125f, 480f, 345f, 665f), 85f, 85f, silhouette)
        }
        p.color = gold; p.style = Paint.Style.STROKE; p.strokeWidth = 8f
        c.drawRoundRect(photoBox, 34f, 34f, p)
        p.color = navy; p.strokeWidth = 5f
        c.drawRoundRect(RectF(48f, 270f, 421f, 688f), 42f, 42f, p)
        p.style = Paint.Style.FILL

        // Data field rows: values and labels align exactly as in the reference.
        val rows = listOf(
            "الاسم" to person.fullName,
            "الوظيفة" to person.occupation,
            "الإدارة" to (settings?.organizationTitle ?: "إدارة المساعدات والمنظمات"),
            "الحارة" to neighborhoodName,
            "المربع" to squareName,
            "رقم البطاقة" to person.citizenCode,
            "تاريخ الإصدار" to (card?.let { dateFormat.format(Date(it.issueDate)) } ?: "غير صادر"),
            "تاريخ الانتهاء" to (card?.let { dateFormat.format(Date(it.expiryDate)) } ?: "—")
        )
        val valueLeft = 446f
        val valueRight = 894f
        val labelLeft = 910f
        val labelRight = 1195f
        val top = 278f
        val rowH = 74f
        rows.forEachIndexed { index, pair ->
            val y = top + index * 75f
            p.color = Color.rgb(250, 252, 255)
            c.drawRoundRect(RectF(valueLeft, y, valueRight, y + rowH), 17f, 17f, p)
            p.color = navy; p.style = Paint.Style.STROKE; p.strokeWidth = 3f
            c.drawRoundRect(RectF(valueLeft, y, valueRight, y + rowH), 17f, 17f, p)
            p.style = Paint.Style.FILL
            p.color = navy
            c.drawRoundRect(RectF(labelLeft, y - 3f, labelRight, y + rowH + 3f), 18f, 18f, p)

            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; typeface = bold; textSize = 38f; textAlign = Paint.Align.RIGHT
            }
            val value = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(14, 31, 61); typeface = bold; textSize = 34f; textAlign = Paint.Align.CENTER
            }
            c.drawText(pair.first, labelRight - 28f, y + 49f, label)
            val safeValue = pair.second.ifBlank { "—" }
            c.drawText(TextUtils.ellipsize(safeValue, android.text.TextPaint(value), valueRight-valueLeft-28f, TextUtils.TruncateAt.END).toString(),
                (valueLeft+valueRight)/2f, y + 48f, value)
        }

        // Unique QR code, placed at the right in the reference position.
        val qr = QrCodeGenerator.generate(person.id, 260)
        p.color = Color.WHITE
        c.drawRoundRect(RectF(1228f, 322f, 1500f, 600f), 28f, 28f, p)
        p.color = gold; p.style = Paint.Style.STROKE; p.strokeWidth = 7f
        c.drawRoundRect(RectF(1228f, 322f, 1500f, 600f), 28f, 28f, p)
        p.style = Paint.Style.FILL
        c.drawBitmap(qr, null, Rect(1240, 334, 1488, 582), Paint(Paint.FILTER_BITMAP_FLAG))
        qr.recycle()
        p.color = navy
        c.drawRoundRect(RectF(1230f, 610f, 1500f, 720f), 28f, 28f, p)
        val scanText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; typeface = bold; textSize = 34f; textAlign = Paint.Align.CENTER
        }
        c.drawText("امسح للتحقق", 1365f, 655f, scanText)
        c.drawText("من صحة البطاقة", 1365f, 697f, scanText)
        val cardStatus = when { card == null -> "غير صادرة"; card.status == "CANCELLED" -> "ملغاة نهائياً"; card.status == "DISABLED" -> "معطلة"; card.expiryDate <= System.currentTimeMillis() -> "منتهية"; else -> "سارية" }
        c.drawText(cardStatus, 1365f, 750f, scanText)

        // Official round seal lower-left, matching the visual hierarchy.
        p.color = Color.WHITE
        c.drawCircle(238f, 830f, 143f, p)
        p.color = Color.rgb(0, 72, 190); p.style = Paint.Style.STROKE; p.strokeWidth = 8f
        c.drawCircle(238f, 830f, 132f, p)
        p.strokeWidth = 4f
        c.drawCircle(238f, 830f, 105f, p)
        p.style = Paint.Style.FILL
        val sealText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 57, 170); typeface = bold; textSize = 27f; textAlign = Paint.Align.CENTER
        }
        c.drawText("السلطة المحلية", 238f, 735f, sealText)
        c.drawText("إدارة المساعدات والمنظمات", 238f, 925f, sealText)
        val sealEagle = OfficialAssetsHelper.loadEagleEmblemBitmap(context, settings)
        drawContained(c, sealEagle, RectF(157f, 770f, 319f, 890f))
        p.color = Color.rgb(0, 57, 170)
        c.drawCircle(125f, 830f, 12f, p); c.drawCircle(351f, 830f, 12f, p)

        // Individual Code-128 barcode at lower right. It encodes the same UUID as the QR.
        val barcode = QrCodeGenerator.generateBarcode(person.id, 900, 140)
        p.color = Color.WHITE
        c.drawRoundRect(RectF(1007f, 870f, 1498f, 990f), 26f, 26f, p)
        p.color = gold; p.style = Paint.Style.STROKE; p.strokeWidth = 7f
        c.drawRoundRect(RectF(1007f, 870f, 1498f, 990f), 26f, 26f, p)
        p.style = Paint.Style.FILL
        c.drawBitmap(barcode, null, Rect(1024, 880, 1480, 978), Paint(Paint.FILTER_BITMAP_FLAG))
        barcode.recycle()

        // Gold/navy lower ribbon
        val footer = Path().apply {
            moveTo(12f, 955f); cubicTo(310f, 1010f, 650f, 1000f, 1008f, 920f)
            lineTo(1008f, 946f); cubicTo(650f, 1020f, 310f, 1030f, 12f, 980f); close()
        }
        p.color = gold; c.drawPath(footer, p)
        p.color = navy
        c.drawRoundRect(RectF(12f, 987f, 1524f, 1010f), 12f, 12f, p)
        return bmp
    }

    private fun drawContained(canvas: Canvas, bitmap: Bitmap, target: RectF) {
        val aspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
        val targetAspect = target.width() / target.height()
        val w: Float
        val h: Float
        if (aspect > targetAspect) { w = target.width(); h = w / aspect }
        else { h = target.height(); w = h * aspect }
        val left = target.centerX() - w / 2f
        val top = target.centerY() - h / 2f
        canvas.drawBitmap(bitmap, null, RectF(left, top, left+w, top+h), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun drawCover(canvas: Canvas, bitmap: Bitmap, target: RectF) {
        val save = canvas.save()
        val path = Path().apply { addRoundRect(target, 22f, 22f, Path.Direction.CW) }
        canvas.clipPath(path)
        val scale = maxOf(target.width()/bitmap.width, target.height()/bitmap.height)
        val w = bitmap.width*scale
        val h = bitmap.height*scale
        canvas.drawBitmap(bitmap, null, RectF(target.centerX()-w/2, target.centerY()-h/2,
            target.centerX()+w/2, target.centerY()+h/2), Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restoreToCount(save)
    }

    fun exportCardPng(context: Context, person: PersonEntity, neighborhoodName: String,
        squareName: String, settings: AppSettingsEntity?, card: CitizenCardEntity? = null): File {
        val bmp = renderCardBitmap(context, person, neighborhoodName, squareName, settings, card)
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val outFile = File(dir, "card_${person.citizenCode}.png")
        FileOutputStream(outFile).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
        bmp.recycle()
        return outFile
    }

    fun exportCardPdf(context: Context, person: PersonEntity, neighborhoodName: String,
        squareName: String, settings: AppSettingsEntity?, card: CitizenCardEntity? = null): File {
        val bmp = renderCardBitmap(context, person, neighborhoodName, squareName, settings, card)
        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(842, 595, 1).create()
        val page = pdf.startPage(pageInfo)
        page.canvas.drawBitmap(bmp, null, RectF(12f, 12f, 830f, 583f), Paint(Paint.FILTER_BITMAP_FLAG))
        pdf.finishPage(page)
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val outFile = File(dir, "card_${person.citizenCode}.pdf")
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
        bmp.recycle()
        return outFile
    }

    /** حفظ البطاقة تلقائياً في مجلد Pictures/سجل الفهد باسم المواطن، مع استبدال النسخة السابقة. */
    fun saveCardToPhone(context: Context, person: PersonEntity, neighborhoodName: String,
        squareName: String, settings: AppSettingsEntity?, card: CitizenCardEntity? = null): String {
        require(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "الحفظ التلقائي في المعرض يتطلب Android 10 أو أحدث"
        }
        val safeName = person.fullName.trim().replace(Regex("""[\\\\/:*?"<>|]"""), "_")
            .ifBlank { person.citizenCode }
        val displayName = "$safeName.png"
        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        resolver.query(collection, arrayOf(MediaStore.Images.Media._ID),
            "${MediaStore.Images.Media.DISPLAY_NAME}=? AND ${MediaStore.Images.Media.RELATIVE_PATH}=?",
            arrayOf(displayName, "Pictures/سجل الفهد/"), null)?.use { cursor ->
            while (cursor.moveToNext()) {
                resolver.delete(android.content.ContentUris.withAppendedId(collection, cursor.getLong(0)), null, null)
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/سجل الفهد")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: error("تعذر إنشاء ملف البطاقة في الهاتف")
        try {
            val bitmap = renderCardBitmap(context, person, neighborhoodName, squareName, settings, card)
            try {
                resolver.openOutputStream(uri, "w")?.use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "تعذر حفظ صورة البطاقة" }
                } ?: error("تعذر فتح ملف البطاقة")
            } finally { bitmap.recycle() }
            resolver.update(uri, ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }, null, null)
            return displayName
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
