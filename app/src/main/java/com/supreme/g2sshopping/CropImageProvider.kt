package com.supreme.g2sshopping

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

class CropImageProvider : ContentProvider() {

    companion object {
        const val PREFS_NAME = "g2s_shopping_prefs"
        private const val CROP_FILE_NAME = "c2s_crop.jpg"
    }

    override fun onCreate(): Boolean = true

    private fun cropFile(): File {
        val ctx = context ?: throw FileNotFoundException("Context unavailable")
        val dir = File(ctx.cacheDir, "shared_crops")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, CROP_FILE_NAME)
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (uri.lastPathSegment != "crop.jpg") {
            throw FileNotFoundException("Unknown URI: $uri")
        }
        val file = cropFile()
        val pfdMode = ParcelFileDescriptor.parseMode(mode)
        // MODE_READ_WRITE = MODE_READ_ONLY | MODE_WRITE_ONLY, so check MODE_WRITE_ONLY only!
        val isWrite = (pfdMode and ParcelFileDescriptor.MODE_WRITE_ONLY) != 0
        if (isWrite) {
            if (!file.exists()) {
                file.createNewFile()
            }
            return ParcelFileDescriptor.open(
                file,
                ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_TRUNCATE or
                    ParcelFileDescriptor.MODE_READ_WRITE
            )
        }
        if (!file.exists()) {
            throw FileNotFoundException("Crop file not found")
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val ctx = context ?: return null
        if (uri.lastPathSegment == "config") {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cursor = MatrixCursor(arrayOf("key", "enabled"))
            for (spec in ShoppingApps.ALL) {
                val enabled = prefs.getBoolean(spec.key, spec.defaultEnabled)
                cursor.addRow(arrayOf(spec.key, if (enabled) 1 else 0))
            }
            return cursor
        }
        if (uri.lastPathSegment == "crop.jpg") {
            val file = cropFile()
            val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            val cursor = MatrixCursor(cols)
            val row = Array<Any?>(cols.size) { idx ->
                when (cols[idx]) {
                    OpenableColumns.DISPLAY_NAME -> CROP_FILE_NAME
                    OpenableColumns.SIZE -> if (file.exists()) file.length() else 0L
                    else -> null
                }
            }
            cursor.addRow(row)
            return cursor
        }
        return null
    }

    override fun getType(uri: Uri): String? {
        return when (uri.lastPathSegment) {
            "crop.jpg" -> "image/jpeg"
            "config" -> "vnd.android.cursor.dir/vnd.com.supreme.g2sshopping.config"
            else -> null
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
