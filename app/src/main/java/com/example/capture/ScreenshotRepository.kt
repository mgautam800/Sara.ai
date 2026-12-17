package com.example.capture

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.diagnostics.SaraErrorLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "ScreenshotRepository"

data class CapturedScreenshot(
    val uri: Uri,
    val displayName: String,
    val timestampMs: Long,
    val width: Int,
    val height: Int,
)

class ScreenshotRepository(context: Context) {

    private val appContext = context.applicationContext

    private val _screenshots = MutableStateFlow<List<CapturedScreenshot>>(emptyList())
    val screenshots: StateFlow<List<CapturedScreenshot>> = _screenshots.asStateFlow()

    suspend fun saveBitmapToPicturesSara(bitmap: Bitmap): CapturedScreenshot? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
        val fileName = "SARA_Screenshot_$stamp.png"

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SARA")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = appContext.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext null

                val wroteOk = resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: false

                if (!wroteOk) {
                    resolver.delete(uri, null, null)
                    return@withContext null
                }

                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)

                val item = CapturedScreenshot(
                    uri = uri,
                    displayName = fileName,
                    timestampMs = now,
                    width = bitmap.width,
                    height = bitmap.height,
                )
                _screenshots.value = listOf(item) + _screenshots.value
                SaraErrorLogger.info(TAG, "Saved screenshot to Pictures/SARA/$fileName")
                item
            } else {
                val dir = File(
                    appContext.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                    "SARA",
                ).apply { mkdirs() }
                val outFile = File(dir, fileName)
                FileOutputStream(outFile).use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        return@withContext null
                    }
                }
                if (!outFile.exists() || outFile.length() == 0L) return@withContext null
                val item = CapturedScreenshot(
                    uri = Uri.fromFile(outFile),
                    displayName = fileName,
                    timestampMs = now,
                    width = bitmap.width,
                    height = bitmap.height,
                )
                _screenshots.value = listOf(item) + _screenshots.value
                item
            }
        }.onFailure {
            SaraErrorLogger.error(TAG, "Failed to save screenshot to MediaStore", it)
        }.getOrNull()
    }

    suspend fun refreshFromMediaStore() = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext
        runCatching {
            val found = mutableListOf<CapturedScreenshot>()
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.WIDTH,
                MediaStore.Images.Media.HEIGHT,
            )
            val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
            val selectionArgs = arrayOf("%Pictures/SARA%")
            val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

            appContext.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val wCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val hCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    found.add(
                        CapturedScreenshot(
                            uri = contentUri,
                            displayName = cursor.getString(nameCol) ?: "SARA_Screenshot.png",
                            timestampMs = cursor.getLong(dateCol) * 1000L,
                            width = cursor.getInt(wCol),
                            height = cursor.getInt(hCol),
                        ),
                    )
                }
            }
            if (found.isNotEmpty()) {
                _screenshots.value = found
            }
        }.onFailure {
            SaraErrorLogger.warn(TAG, "MediaStore refresh warning: ${it.localizedMessage}")
        }
    }

    suspend fun deleteScreenshot(item: CapturedScreenshot): Boolean = withContext(Dispatchers.IO) {
        val deleted = runCatching {
            if (item.uri.scheme == "file") {
                File(item.uri.path.orEmpty()).delete()
            } else {
                appContext.contentResolver.delete(item.uri, null, null) > 0
            }
        }.getOrDefault(false)
        if (deleted) {
            _screenshots.value = _screenshots.value.filterNot { it.uri == item.uri }
        }
        deleted
    }
}
