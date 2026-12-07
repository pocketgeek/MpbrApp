package com.example.mpbr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.pdf.PrintedPdfDocument
import java.io.FileOutputStream

/**
 * Prints [pages] one bitmap per page, each scaled to fit the printable area and
 * centered — what PrintHelper.SCALE_MODE_FIT does, for any number of pages, as a
 * document job so the print service honors two-sided printing. Always
 * writes every page (reported as ALL_PAGES); the print system picks the requested ones.
 */
class BitmapPagesPrintAdapter(
    private val context: Context,
    private val pages: List<Bitmap>,
    private val jobName: String
) : PrintDocumentAdapter() {

    private var attributes: PrintAttributes? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?, newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) { callback.onLayoutCancelled(); return }
        attributes = newAttributes
        val info = PrintDocumentInfo.Builder(jobName.replace(Regex("[^A-Za-z0-9 _-]"), "_") + ".pdf")
            // DOCUMENT, not PHOTO: print services treat photo jobs as photo prints and
            // ignore the user's two-sided setting.
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(pages.size)
            .build()
        callback.onLayoutFinished(info, newAttributes != oldAttributes)
    }

    override fun onWrite(
        ranges: Array<out PageRange>, destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?, callback: WriteResultCallback
    ) {
        val pdf = PrintedPdfDocument(context, checkNotNull(attributes))
        try {
            pages.forEachIndexed { i, bmp ->
                if (cancellationSignal?.isCanceled == true) { callback.onWriteCancelled(); return }
                val page = pdf.startPage(i)
                val area = RectF(page.info.contentRect)
                val scale = minOf(area.width() / bmp.width, area.height() / bmp.height)
                val w = bmp.width * scale
                val h = bmp.height * scale
                val left = area.left + (area.width() - w) / 2f
                val top = area.top + (area.height() - h) / 2f
                page.canvas.drawBitmap(bmp, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
                pdf.finishPage(page)
            }
            FileOutputStream(destination.fileDescriptor).use { pdf.writeTo(it) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        } finally {
            pdf.close()
        }
    }
}
