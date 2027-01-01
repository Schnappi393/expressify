package com.spotify.expressive.data.transfer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.spotify.expressive.MainActivity
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.domain.transfer.decodeText
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.UUID

class SongListFile(val name: String, val text: String)

/** Wohin Songlisten gehen und woher sie kommen. Jeder Fehler ist eine [UserMessageException] mit verständlichem Text. */
interface SongListFiles {
    suspend fun read(uri: String): Result<SongListFile>

    /** Schreibt alles oder nichts: Nach einem Fehler bleibt keine halbe neue Datei zurück. */
    suspend fun save(uri: String, bytes: ByteArray): Result<Unit>

    /** Öffnet die Auswahl, an welche App die Datei gehen soll. */
    suspend fun share(fileName: String, mimeType: String, bytes: ByteArray): Result<Unit>
    fun copy(label: String, text: String): Result<Unit>
}

class AndroidSongListFiles(context: Context) : SongListFiles {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val sharedFiles = File(appContext.cacheDir, SHARE_DIRECTORY)

    override suspend fun read(uri: String): Result<SongListFile> = onDisk({ it.fileNotReadable }) {
        val source = uri.toUri()
        val bytes = resolver.openInputStream(source)?.use { it.readAtMost(MAX_FILE_BYTES + 1) } ?: fail { it.fileNotReadable }
        if (bytes.size > MAX_FILE_BYTES) fail { it.fileTooLarge }
        val text = decodeText(bytes) ?: fail { it.notAText }
        SongListFile(name = resolver.column(source, OpenableColumns.DISPLAY_NAME) ?: source.lastPathSegment.orEmpty(), text = text)
    }

    override suspend fun save(uri: String, bytes: ByteArray): Result<Unit> = withContext(NonCancellable) {
        onDisk({ it.fileNotSaved }) {
            val target = uri.toUri()
            // Wer eine vorhandene Datei ausgewählt hat, soll sie nicht verlieren, nur weil das Schreiben scheitert
            val isNew = resolver.column(target, OpenableColumns.SIZE)?.toLongOrNull()?.let { it == 0L }
                ?: runCatching { resolver.openInputStream(target)?.use { it.read() < 0 } }.getOrNull()
                ?: false
            try {
                val output = runCatching { resolver.openOutputStream(target, "wt") }.getOrElse { resolver.openOutputStream(target, "w") }
                (output ?: fail { it.fileNotSaved }).use { it.write(bytes) }
            } catch (e: Exception) {
                if (isNew) runCatching { DocumentsContract.deleteDocument(resolver, target) }
                throw e
            }
        }
    }

    override suspend fun share(fileName: String, mimeType: String, bytes: ByteArray): Result<Unit> {
        val prepared = onDisk({ it.notShared }) {
            val oldest = System.currentTimeMillis() - KEEP_SHARED_MS
            sharedFiles.listFiles()?.filter { it.lastModified() < oldest }?.forEach { it.deleteRecursively() }
            // Eigener Ordner je Datei: Eine andere App liest die vorige vielleicht noch, auch wenn sie genauso heißt
            val directory = File(sharedFiles, UUID.randomUUID().toString())
            try {
                check(directory.mkdirs())
                val file = File(directory, fileName).apply { writeBytes(bytes) }
                FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
            } catch (e: Exception) {
                directory.deleteRecursively()
                throw e
            }
        }
        val address = prepared.getOrElse { return Result.failure(it) }
        return withContext(Dispatchers.Main) {
            orMessage({ it.notShared }) { appContext.startActivity(shareChooser(address, fileName, mimeType)) }
        }
    }

    private fun shareChooser(address: Uri, fileName: String, mimeType: String): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, address)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            clipData = ClipData.newRawUri(fileName, address)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, currentAppStrings.playlistTransferTexts.shareTitle)
            // Expressify nimmt selbst Text entgegen und stünde sonst mit in der Auswahl
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(appContext, MainActivity::class.java)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    override fun copy(label: String, text: String): Result<Unit> = orMessage({ it.notCopied }) {
        // Mehr passt nicht sicher in die Zwischenablage von Android
        if (text.length > MAX_COPY_LENGTH) fail { it.tooLongToCopy }
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    /** Beim Abmelden: Die Dateien gehören zum Konto. */
    suspend fun deleteSharedFiles() {
        withContext(Dispatchers.IO) { sharedFiles.deleteRecursively() }
    }

    private suspend fun <T> onDisk(problem: (Texts) -> String, block: () -> T): Result<T> =
        withContext(Dispatchers.IO) { orMessage(problem, block) }

    private companion object {
        const val SHARE_DIRECTORY = "playlist_exports"
        const val MAX_FILE_BYTES = 2 * 1024 * 1024
        const val KEEP_SHARED_MS = 24L * 3_600_000L
        const val MAX_COPY_LENGTH = 200_000
    }
}

private typealias Texts = com.spotify.expressive.ui.i18n.PlaylistTransferStrings

private fun fail(problem: (Texts) -> String): Nothing =
    throw UserMessageException(problem(currentAppStrings.playlistTransferTexts))

private inline fun <T> orMessage(problem: (Texts) -> String, block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: UserMessageException) {
    Result.failure(e)
} catch (_: Exception) {
    Result.failure(UserMessageException(problem(currentAppStrings.playlistTransferTexts)))
}

private fun InputStream.readAtMost(limit: Int): ByteArray {
    val buffer = ByteArray(limit)
    var size = 0
    while (size < limit) {
        val count = read(buffer, size, limit - size)
        if (count < 0) break
        size += count
    }
    return buffer.copyOf(size)
}

private fun ContentResolver.column(uri: Uri, name: String): String? = runCatching {
    query(uri, arrayOf(name), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
    }
}.getOrNull()
