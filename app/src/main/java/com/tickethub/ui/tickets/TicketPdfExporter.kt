package com.tickethub.ui.tickets

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.tickethub.domain.model.Ticket
import com.tickethub.domain.model.TicketStatus
import com.tickethub.ui.events.formatEventDate
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Exports a [Ticket] and its QR PNG bytes to a native A4 PDF via [PdfDocument], stores an offline
 * copy in app files for [FileProvider] viewing/sharing, and publishes a copy to [MediaStore.Downloads]
 * on Android 10+.
 */
object TicketPdfExporter {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 40f

    suspend fun export(context: Context, ticket: Ticket, qrPngBytes: ByteArray): Uri = withContext(Dispatchers.IO) {
        val qrBitmap = BitmapFactory.decodeByteArray(qrPngBytes, 0, qrPngBytes.size)
            ?: throw IllegalArgumentException("Invalid QR image bytes")

        val pdfBytes = try {
            renderPdfBytes(ticket, qrBitmap)
        } finally {
            qrBitmap.recycle()
        }

        val internalFile = internalPdfFile(context, ticket.id)
        internalFile.parentFile?.mkdirs()
        FileOutputStream(internalFile).use { it.write(pdfBytes) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveToMediaStoreDownloads(context, downloadFileName(ticket), pdfBytes)
        }

        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", internalFile)
    }

    fun existingPdfUri(context: Context, ticketId: String): Uri? {
        val file = internalPdfFile(context, ticketId)
        if (!file.exists() || file.length() == 0L) return null
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun openPdf(context: Context, uri: Uri): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    fun sharePdf(context: Context, uri: Uri, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Clears app-private ticket PDFs and QR PNGs (never touches MediaStore Downloads). */
    fun clearPrivateCache(context: Context) {
        File(context.filesDir, "tickets").deleteRecursively()
        File(context.filesDir, "tickets_qr").deleteRecursively()
    }

    private fun internalPdfFile(context: Context, ticketId: String): File =
        File(File(context.filesDir, "tickets"), "TicketHub_$ticketId.pdf")

    private fun downloadFileName(ticket: Ticket): String {
        val slug = ticket.eventTitle
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(28)
            .ifBlank { "evento" }
        return "TicketHub-$slug-${ticket.id.take(8)}.pdf"
    }

    private fun saveToMediaStoreDownloads(context: Context, fileName: String, pdfBytes: ByteArray) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/TicketHub")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        try {
            resolver.openOutputStream(uri)?.use { it.write(pdfBytes) }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (_: Exception) {
            runCatching { resolver.delete(uri, null, null) }
        }
    }

    private fun renderPdfBytes(ticket: Ticket, qrBitmap: Bitmap): ByteArray {
        val document = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            val page = document.startPage(pageInfo)
            drawTicketPage(page.canvas, ticket, qrBitmap)
            document.finishPage(page)

            return ByteArrayOutputStream().use { out ->
                document.writeTo(out)
                out.toByteArray()
            }
        } finally {
            document.close()
        }
    }

    private fun drawTicketPage(canvas: Canvas, ticket: Ticket, qrBitmap: Bitmap) {
        val contentWidth = PAGE_WIDTH - MARGIN * 2

        val headerBg = Paint().apply { color = Color.parseColor("#0B0C16") }
        val accentPaint = Paint().apply { color = Color.parseColor("#17A2B8") }
        val cardBg = Paint().apply { color = Color.parseColor("#F4F7FA") }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#D0DCE5")
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4DD0E1")
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 13f
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#101426")
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#54617A")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#101426")
            textSize = 14f
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#54617A")
            textSize = 10f
            textAlign = Paint.Align.CENTER
        }

        // Top header band
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 96f, headerBg)
        canvas.drawRect(0f, 92f, PAGE_WIDTH.toFloat(), 96f, accentPaint)
        canvas.drawText("TicketHub", MARGIN, 44f, brandPaint)
        canvas.drawText("Boleto de acceso · Compra #${ticket.purchaseId}", MARGIN, 68f, subtitlePaint)

        val statusLabel = when (ticket.status) {
            TicketStatus.VALID -> "VÁLIDO"
            TicketStatus.USED -> "USADO"
            TicketStatus.CANCELLED -> "CANCELADO"
        }
        val statusColor = when (ticket.status) {
            TicketStatus.VALID -> Color.parseColor("#17A2B8")
            TicketStatus.USED -> Color.parseColor("#607D8B")
            TicketStatus.CANCELLED -> Color.parseColor("#C62828")
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = statusColor }
        val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val badgeRect = RectF(PAGE_WIDTH - MARGIN - 104f, 30f, PAGE_WIDTH - MARGIN, 62f)
        canvas.drawRoundRect(badgeRect, 8f, 8f, badgePaint)
        canvas.drawText(statusLabel, badgeRect.centerX(), badgeRect.centerY() + 4f, badgeTextPaint)

        // Event title
        var y = 124f
        y += drawWrappedText(canvas, ticket.eventTitle, titlePaint, MARGIN, y, contentWidth.toInt()) + 16f

        // Ticket details card
        val seatText = if (ticket.rowLabel != null && ticket.seatNumber != null) {
            "Fila ${ticket.rowLabel} · Asiento ${ticket.seatNumber}"
        } else {
            "Admisión general"
        }
        val rows = buildList {
            add("FECHA Y HORA" to formatEventDate(ticket.eventStartsAt))
            add("RECINTO" to "${ticket.venueName}, ${ticket.city}")
            add("ZONA" to ticket.zoneName)
            add("ASIENTO / LOCALIDAD" to seatText)
            if (!ticket.accessGate.isNullOrBlank()) {
                add("PUERTA / ACCESO" to ticket.accessGate)
            }
            add("FOLIO DEL BOLETO" to ticket.id)
        }

        val valueMaxWidth = (contentWidth - 36f).toInt()
        val rowLayouts = rows.map { (label, value) ->
            val layout = StaticLayout.Builder.obtain(value, 0, value.length, valuePaint, valueMaxWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build()
            Triple(label, layout, 26f + layout.height + 10f)
        }

        val cardTop = y
        val cardHeight = 20f + rowLayouts.sumOf { it.third.toDouble() }.toFloat()
        val cardRect = RectF(MARGIN, cardTop, PAGE_WIDTH - MARGIN, cardTop + cardHeight)
        canvas.drawRoundRect(cardRect, 12f, 12f, cardBg)
        canvas.drawRoundRect(cardRect, 12f, 12f, borderPaint)

        var rowY = cardTop + 26f
        rowLayouts.forEach { (label, layout, height) ->
            canvas.drawText(label, MARGIN + 18f, rowY, labelPaint)
            canvas.save()
            canvas.translate(MARGIN + 18f, rowY + 6f)
            layout.draw(canvas)
            canvas.restore()
            rowY += height
        }

        // QR Code section
        val qrSize = 230
        val qrTop = (cardRect.bottom + 30f).coerceAtMost(PAGE_HEIGHT - qrSize - 80f)
        val qrLeft = ((PAGE_WIDTH - qrSize) / 2f)
        val qrFrame = RectF(qrLeft - 14f, qrTop - 14f, qrLeft + qrSize + 14f, qrTop + qrSize + 14f)
        canvas.drawRoundRect(qrFrame, 12f, 12f, borderPaint)

        val qrPaint = Paint().apply { isFilterBitmap = false }
        val dst = Rect(qrLeft.toInt(), qrTop.toInt(), (qrLeft + qrSize).toInt(), (qrTop + qrSize).toInt())
        canvas.drawBitmap(qrBitmap, null, dst, qrPaint)

        canvas.drawText(
            "Presente este código QR en la entrada del recinto.",
            PAGE_WIDTH / 2f,
            qrFrame.bottom + 26f,
            footerPaint,
        )
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        x: Float,
        y: Float,
        maxWidth: Int,
    ): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return layout.height.toFloat()
    }
}

/** Disk cache for ticket QR PNG bytes so viewed/downloaded tickets remain accessible offline. */
object TicketQrCache {
    suspend fun getOrFetch(
        context: Context,
        ticketId: String,
        fetch: suspend (String) -> ByteArray,
    ): ByteArray = withContext(Dispatchers.IO) {
        val file = File(File(context.filesDir, "tickets_qr"), "$ticketId.png")
        if (file.exists() && file.length() > 0L) {
            return@withContext file.readBytes()
        }
        val bytes = fetch(ticketId)
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { it.write(bytes) }
        bytes
    }
}
