package io.github.prairietree.bookmediaplayer.library

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.Locale

data class PlaylistChoice(val treeUri: String, val documentUri: String, val title: String)

internal data class PlaylistContents(val title: String, val tracks: List<BookTrack>)

internal data class PlaylistEntry(val path: String, val title: String?)

internal open class InvalidPlaylistException(message: String) : IOException(message)

internal class AbsolutePlaylistPathException :
    InvalidPlaylistException("Absolute playlist paths are not supported")

internal fun findPlaylists(resolver: ContentResolver, treeUri: Uri): List<PlaylistChoice> =
    walkTree(resolver, treeUri)
        .filter { isPlaylistName(it.name) }
        .sortedWith { left, right -> naturalFilenameOrder.compare(left.name, right.name) }
        .map { document ->
            PlaylistChoice(
                treeUri = treeUri.toString(),
                documentUri = document.uri.toString(),
                title = document.name,
            )
        }

internal fun importM3uPlaylist(
    resolver: ContentResolver,
    choice: PlaylistChoice,
): PlaylistContents {
    val treeUri = Uri.parse(choice.treeUri)
    val documents = walkTree(resolver, treeUri)
    val playlist = documents.singleOrNull { it.uri == choice.documentUri }
        ?: throw IOException("Selected playlist is no longer available")
    return importM3uPlaylist(resolver, documents, playlist)
}

internal fun importM3uPlaylist(
    resolver: ContentResolver,
    documents: List<TreeDocument>,
    playlist: TreeDocument,
): PlaylistContents {
    val content = readPlaylist(resolver, Uri.parse(playlist.uri))
    val audioByPath = documents
        .filter { isAudioName(it.name) }
        .associateBy { it.path }
    val uriMap = documents.filter { isAudioName(it.name) }.associateBy { it.uri.toString() }
    val playlistDirectory = playlist.path.substringBeforeLast('/', "")
    val entries = parseM3u(content)
    if (entries.isEmpty()) throw InvalidPlaylistException("Playlist has no audio entries")

    val tracks = entries.mapIndexed { index, entry ->
        val uriDocument = uriMap[entry.path]
        val document = uriDocument ?: resolvePlaylistEntry(audioByPath, entry.path, playlistDirectory)
            ?: throw InvalidPlaylistException("Playlist references a file outside the selected folder or a missing file")
        BookTrack(
            bookId = 0,
            trackIndex = index,
            uri = document.uri.toString(),
            title = entry.title?.takeIf { it.isNotBlank() } ?: document.name,
            durationMs = probeDurationMs(resolver, Uri.parse(document.uri)),
        )
    }
    val title = playlist.name.substringBeforeLast('.', playlist.name).ifBlank { playlist.name }
    return PlaylistContents(title, tracks)
}

private fun readPlaylist(resolver: ContentResolver, uri: Uri): String {
    val input = resolver.openInputStream(uri) ?: throw IOException("Could not read the selected playlist")
    return input.use { stream ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8_192)
        var totalBytes = 0
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            totalBytes += count
            if (totalBytes > MAX_PLAYLIST_BYTES) {
                throw InvalidPlaylistException("Playlist exceeds the supported size limit")
            }
            output.write(buffer, 0, count)
        }
        String(output.toByteArray(), StandardCharsets.UTF_8)
    }
}

private fun resolvePlaylistEntry(
    audioByPath: Map<String, TreeDocument>,
    entry: String,
    playlistDirectory: String,
): TreeDocument? {
    val normalizedPath = resolvePlaylistPath(entry, playlistDirectory)
    return audioByPath[normalizedPath] ?: audioByPath[Uri.decode(normalizedPath)]
}

internal fun resolvePlaylistPath(entry: String, playlistDirectory: String): String {
    if (isAbsolutePlaylistPath(entry)) throw AbsolutePlaylistPathException()
    val relativePath = if (playlistDirectory.isEmpty()) entry else "$playlistDirectory/$entry"
    return normalizePlaylistPath(relativePath)
}

internal fun parseM3u(content: String): List<PlaylistEntry> {
    val entries = mutableListOf<PlaylistEntry>()
    var pendingTitle: String? = null
    content.removePrefix("\uFEFF").lineSequence().forEach { rawLine ->
        val line = rawLine.trim()
        if (line.isEmpty()) return@forEach
        if (line.startsWith("#EXTINF:", ignoreCase = true)) {
            pendingTitle = line.substringAfter(',', "").trim().takeIf { it.isNotEmpty() }
            return@forEach
        }
        if (line.startsWith('#')) return@forEach
        entries += PlaylistEntry(line, pendingTitle)
        pendingTitle = null
    }
    return entries
}

internal data class TreeDocument(val uri: String, val name: String, val path: String, val isDirectory: Boolean)

private data class PendingDirectory(val documentId: String, val path: String, val depth: Int)

internal fun walkTree(resolver: ContentResolver, treeUri: Uri): List<TreeDocument> {
    val rootId = try {
        DocumentsContract.getTreeDocumentId(treeUri)
    } catch (error: IllegalArgumentException) {
        throw IOException("Invalid selected folder", error)
    }
    val pending = ArrayDeque<PendingDirectory>()
    val visitedDirectories = mutableSetOf(rootId)
    val documents = mutableListOf<TreeDocument>()
    pending.add(PendingDirectory(rootId, "", 0))

    while (pending.isNotEmpty()) {
        val directory = pending.removeFirst()
        if (directory.depth > MAX_DIRECTORY_DEPTH) {
            throw IOException("Folder nesting is too deep to scan safely")
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, directory.documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                if (documents.size >= MAX_DOCUMENTS) throw IOException("Selected folder contains too many files to scan")
                val id = cursor.getString(idColumn) ?: throw IOException("Folder contains a document without an ID")
                val name = cursor.getString(nameColumn)?.takeIf { it.isNotBlank() }
                    ?: throw IOException("Folder contains an unnamed document")
                val path = if (directory.path.isEmpty()) name else "${directory.path}/$name"
                val isDirectory = cursor.getString(mimeColumn) == DocumentsContract.Document.MIME_TYPE_DIR
                val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString()
                documents += TreeDocument(uri, name, path, isDirectory)
                if (isDirectory && visitedDirectories.add(id)) {
                    pending.add(PendingDirectory(id, path, directory.depth + 1))
                }
            }
        } ?: throw IOException("Could not list folder contents")
    }
    return documents
}

internal fun normalizePlaylistPath(path: String): String {
    val normalizedSeparators = path.replace('\\', '/')
    if (isAbsolutePlaylistPath(normalizedSeparators)) {
        throw AbsolutePlaylistPathException()
    }
    val parts = mutableListOf<String>()
    normalizedSeparators.split('/').forEach { part ->
        when (part) {
            "", "." -> Unit
            ".." -> if (parts.isEmpty()) {
                throw InvalidPlaylistException("Playlist references a file outside the selected folder")
            } else {
                parts.removeAt(parts.lastIndex)
            }
            else -> parts += part
        }
    }
    return parts.joinToString("/")
}

private fun isAbsolutePlaylistPath(path: String): Boolean {
    val normalizedPath = path.replace('\\', '/')
    return normalizedPath.startsWith('/') ||
        normalizedPath.startsWith("file:", ignoreCase = true) ||
        WINDOWS_ABSOLUTE_PATH_REGEX.containsMatchIn(normalizedPath)
}

internal fun isPlaylistName(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("m3u", "m3u8")

internal fun isAudioName(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase(Locale.ROOT) in
        setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac", "wav")

internal const val MAX_DOCUMENTS = 10_000
private const val MAX_DIRECTORY_DEPTH = 32
private const val MAX_PLAYLIST_BYTES = 1_048_576
private val WINDOWS_ABSOLUTE_PATH_REGEX = Regex("^[A-Za-z]:/")
