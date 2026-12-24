package com.owlgenda.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable

private const val FORMAT = 1
private const val LIST = "owlgenda.json"
private const val PHOTO_FOLDER = "photos/"
private const val MAX_LIST = 50L * 1024 * 1024
private const val MAX_PHOTO = 20L * 1024 * 1024
private const val MAX_PHOTOS = 5_000
private const val MAX_ALL_PHOTOS = 1024L * 1024 * 1024
/** Android can't read back a record of more than about 2 MB, so a larger one would lock the user out. */
private const val MAX_ITEM = 200_000

@Serializable
private data class SavedItem(val kind: String, val id: String, val data: String)

@Serializable
private data class BackupList(val app: String, val format: Int, val items: List<SavedItem>)

/** A checked backup, waiting for the user to say yes. Its photos are still in a temporary folder. */
data class ReadyBackup(val items: List<Item>, val photos: File, val library: Library)

class BackupError(message: String) : Exception(message)

/** Writes and reads the backup file: a zip with one list and the photos. */
class Backup(private val store: Store, private val dao: ItemDao, private val photos: File, private val temporary: File) {
    suspend fun write(out: OutputStream) {
        val items = dao.all()
        val used = libraryOf(items).assignments.flatMap { it.photos }.toSet()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(LIST))
            zip.write(AppJson.encodeToString(BackupList("owlgenda", FORMAT, items.map { SavedItem(it.kind, it.id, it.data) })).toByteArray())
            zip.closeEntry()
            photos.listFiles().orEmpty().filter { it.name in used }.forEach { file ->
                zip.putNextEntry(ZipEntry(PHOTO_FOLDER + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Reads and checks a file without changing anything yet. */
    fun read(input: InputStream): ReadyBackup {
        val folder = File(temporary, "restore").apply { deleteRecursively(); mkdirs() }
        return try {
            read(input, folder)
        } catch (e: BackupError) {
            folder.deleteRecursively()
            throw e
        }
    }

    private fun read(input: InputStream, folder: File): ReadyBackup {
        var size = 0L
        var list: ByteArray? = null
        var count = 0
        try {
            ZipInputStream(input).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    val photo = entry.name.removePrefix(PHOTO_FOLDER)
                    when {
                        entry.name == LIST -> list = zip.limited(MAX_LIST)
                        entry.name.startsWith(PHOTO_FOLDER) && PHOTO_NAME.matches(photo) && ++count <= MAX_PHOTOS ->
                            {
                                val picture = zip.limited(MAX_PHOTO)
                                size += picture.size
                                if (size > MAX_ALL_PHOTOS) throw IOException("This file is too large.")
                                File(folder, photo).writeBytes(picture)
                            }
                    }
                }
            }
        } catch (_: ZipException) {
            throw BackupError("This file is damaged.")
        } catch (e: IOException) {
            throw BackupError(e.message ?: "This file couldn't be read.")
        }
        val saved = try {
            AppJson.decodeFromString<BackupList>((list ?: throw BackupError("This isn't an Owlgenda backup file.")).decodeToString())
        } catch (_: SerializationException) {
            throw BackupError("This isn't an Owlgenda backup file.")
        }
        if (saved.app != "owlgenda") throw BackupError("This isn't an Owlgenda backup file.")
        if (saved.format > FORMAT) throw BackupError("This backup is from a newer Owlgenda. Update the app first.")
        val items = saved.items.filter { it.kind in KINDS && it.data.length <= MAX_ITEM }.map { Item(it.kind, it.id, it.data, 0) }.filter { readItem(it) != null }
        if (items.isEmpty()) throw BackupError("This backup is empty.")
        return ReadyBackup(items, folder, libraryOf(items))
    }

    suspend fun restore(backup: ReadyBackup) {
        photos.mkdirs()
        backup.photos.listFiles().orEmpty().forEach { it.copyTo(File(photos, it.name), overwrite = true) }
        store.replaceAll(backup.items)
        backup.photos.deleteRecursively()
    }

    private fun InputStream.limited(max: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) return out.toByteArray()
            if (out.size() + count > max) throw IOException("This file is too large.")
            out.write(buffer, 0, count)
        }
    }
}
