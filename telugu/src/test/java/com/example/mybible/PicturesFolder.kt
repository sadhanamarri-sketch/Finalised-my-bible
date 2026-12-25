package com.example.mybible

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.example.mybible.versescroll.SharePictureLayout
import org.robolectric.Robolectric
import java.io.File

/** A folder of your own pictures, as Android's folder picker gives an app one. */
class PicturesFolder : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, columns: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        val asked = if (uri.lastPathSegment == "children") files.keys.toList() else listOf(DocumentsContract.getDocumentId(uri))
        return MatrixCursor(columns!!).apply {
            for (name in asked) addRow(columns.map { column ->
                when (column) {
                    Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME -> name
                    Document.COLUMN_MIME_TYPE -> if (name in files) "image/png" else Document.MIME_TYPE_DIR
                    Document.COLUMN_LAST_MODIFIED -> 1L
                    Document.COLUMN_SIZE -> files[name]?.length() ?: 0L
                    else -> null
                }
            })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(files.getValue(DocumentsContract.getDocumentId(uri)), ParcelFileDescriptor.MODE_READ_ONLY)

    override fun getType(uri: Uri) = "image/png"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    companion object {
        private const val AUTHORITY = "pictures.test"
        private val files = LinkedHashMap<String, File>()

        /** One with a picture for each of these: its name ("Psalms 23.1.png"), and its width and height. */
        fun of(context: Context, vararg pictures: Triple<String, Int, Int>): Uri {
            val photo = context.assets.open("verse_scroll/scenes/lake-1503614472.webp").use { BitmapFactory.decodeStream(it) }
            files.clear()
            for ((name, width, height) in pictures) {
                val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val part = SharePictureLayout.crop(photo.width, photo.height, width, height)
                Canvas(picture).apply {
                    drawBitmap(photo, Rect(part.left, part.top, part.right, part.bottom), Rect(0, 0, width, height), null)
                    // Its very edges, to see that none is cut off.
                    drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { color = Color.YELLOW; style = Paint.Style.STROKE; strokeWidth = 24f })
                }
                files[name] = File(context.cacheDir, name).also { file -> file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
            Robolectric.setupContentProvider(PicturesFolder::class.java, AUTHORITY)
            return DocumentsContract.buildTreeDocumentUri(AUTHORITY, "Pictures")
        }
    }
}
