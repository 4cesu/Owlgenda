package com.owlgenda.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_SIDE = 2048
private const val QUALITY = 85
val PHOTO_NAME = Regex("[0-9a-f-]{36}\\.jpg")

/** Photos live in the app's private folder. Assignments only remember their file names. */
class Photos(private val context: Context) {
    val folder: File get() = File(context.filesDir, "photos").apply { mkdirs() }

    fun file(name: String): File {
        require(PHOTO_NAME.matches(name)) { "Not a photo name" }
        return File(folder, name)
    }

    /** An empty place for the camera to put its picture. */
    fun cameraFile(): File = File(File(context.cacheDir, "camera").apply { mkdirs() }, "photo.jpg")

    /** Copies a picture into the app, made smaller. Returns its name, or null when it can't be read. */
    suspend fun add(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val picture = decode(uri) ?: return@withContext null
            val name = "${newId()}.jpg"
            file(name).outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            name
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun decode(uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize(sample(info.size.width, info.size.height))
            }
        }
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        val options = BitmapFactory.Options().apply { inSampleSize = sample(size.outWidth, size.outHeight) }
        val picture = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val turn = context.contentResolver.openInputStream(uri)?.use { degrees(ExifInterface(it)) } ?: 0f
        return if (turn == 0f) picture else Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { postRotate(turn) }, true)
    }

    private fun degrees(exif: ExifInterface) = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }

    private fun sample(width: Int, height: Int): Int =
        generateSequence(1) { it * 2 }.first { maxOf(width, height) / it <= MAX_SIDE }

    /** Removes every picture, also half-finished copies. */
    suspend fun clear() = withContext(Dispatchers.IO) {
        listOf(folder, context.cacheDir).forEach { place -> place.listFiles().orEmpty().forEach { it.deleteRecursively() } }
    }

    /** Removes pictures no assignment uses. Runs when the app opens, so Undo still finds them. */
    suspend fun tidy(library: Library) = withContext(Dispatchers.IO) {
        val used = library.assignments.flatMap { it.photos }.toSet()
        val old = System.currentTimeMillis() - DAY_MS
        folder.listFiles().orEmpty().filter { it.name !in used && it.lastModified() < old }.forEach { it.delete() }
    }
}

private const val DAY_MS = 86_400_000L
