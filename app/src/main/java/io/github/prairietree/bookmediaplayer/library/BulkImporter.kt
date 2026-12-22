package io.github.prairietree.bookmediaplayer.library

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException

/**
 * A book discovered by a recursive bulk scan, before anything is written to the database.
 *
 * [sourceUri] matches the value the existing single-import flows store in [Book.sourceUri]:
 * the leaf folder's document URI for FOLDER candidates, or the playlist document URI for
 * PLAYLIST candidates. [folderUri] is the tree document URI of the leaf directory the
 * candidate came from and is used only for tag derivation and preview display.
 */
data class BulkImportCandidate(
    val sourceUri: String,
    val title: String,
    val sourceType: String,
    val folderUri: String,
    val tags: List<String>,
    val tracks: List<BookTrack>,
)

/**
 * Derives tag labels from the candidate's directory path relative to the selected root.
 *
 * The selected root itself is excluded (it is not part of [relativeDirectoryPath]), any
 * segment whose display name equals [candidateTitle] case-insensitively is excluded,
 * segments are trimmed, duplicates are removed case-insensitively, and path order is kept.
 */
internal fun findBulkCandidateTagNames(relativeDirectoryPath: String, candidateTitle: String): List<String> {
    val trimmedTitle = candidateTitle.trim()
    val seen = mutableSetOf<String>()
    return relativeDirectoryPath.split('/')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .filterNot { it.equals(trimmedTitle, ignoreCase = true) }
        .filter { seen.add(it.lowercase()) }
}

/**
 * Removes candidates whose source URI or any track URI is already in the library, and
 * removes later duplicates within the batch itself. Candidates are processed in discovery
 * order and the first occurrence of each source URI / track overlap is kept.
 */
internal fun filterImportedBulkCandidates(
    candidates: List<BulkImportCandidate>,
    importedSourceUris: Set<String>,
    importedTrackUris: Set<String>,
): List<BulkImportCandidate> {
    val seenSourceUris = mutableSetOf<String>()
    val seenTrackUris = importedTrackUris.toMutableSet()
    return candidates.filter { candidate ->
        val overlapsLibrary = candidate.sourceUri in importedSourceUris ||
            candidate.tracks.any { it.uri in importedTrackUris }
        val overlapsBatch = candidate.sourceUri in seenSourceUris ||
            candidate.tracks.any { it.uri in seenTrackUris }
        if (overlapsLibrary || overlapsBatch) {
            false
        } else {
            seenSourceUris += candidate.sourceUri
            seenTrackUris += candidate.tracks.map { it.uri }
            true
        }
    }
}

/**
 * Plans bulk candidates from a walked SAF tree without touching the database.
 *
 * Tree shape rules:
 * - A directory with direct subdirectories is never considered for media itself; the scan
 *   recurses into each subdirectory instead.
 * - A leaf directory first looks for valid direct M3U/M3U8 playlist candidates; each becomes
 *   its own PLAYLIST candidate. If none is valid, the leaf falls back to a folder candidate.
 * - A leaf with no valid playlist becomes one FOLDER candidate from its direct audio files,
 *   in natural filename order.
 * - An empty leaf produces no candidate.
 * - [root], the selected folder (not part of [documents]), is evaluated like any directory.
 *   Its empty path means it contributes no tag.
 *
 * [importPlaylist] returns null for a malformed playlist, which is skipped. It is injected so the tree-shape rules can be unit-tested on the JVM; the
 * production caller passes [importM3uPlaylist].
 */
internal fun planBulkCandidates(
    documents: List<TreeDocument>,
    root: TreeDocument? = null,
    importPlaylist: (TreeDocument) -> PlaylistContents?,
): List<BulkImportCandidate> {
    val directories = listOfNotNull(root) + documents.filter { it.isDirectory }
    val childrenByParent = documents.groupBy { document ->
        document.path.substringBeforeLast('/', "")
    }
    val candidates = mutableListOf<BulkImportCandidate>()
    for (directory in directories) {
        val directChildren = childrenByParent[directory.path].orEmpty()
        val subdirectories = directChildren.filter { it.isDirectory }
        if (subdirectories.isNotEmpty()) continue
        val files = directChildren.filterNot { it.isDirectory }
        val playlists = files.filter { isPlaylistName(it.name) }
        val playlistCandidates = playlists.mapNotNull { playlist ->
            val contents = importPlaylist(playlist) ?: return@mapNotNull null
            if (contents.tracks.isEmpty()) return@mapNotNull null
            BulkImportCandidate(
                sourceUri = playlist.uri.toString(),
                title = contents.title,
                sourceType = "PLAYLIST",
                folderUri = directory.uri.toString(),
                tags = findBulkCandidateTagNames(directory.path, contents.title),
                tracks = contents.tracks,
            )
        }
        if (playlistCandidates.isNotEmpty()) {
            candidates += playlistCandidates
        } else {
            val audioFiles = files.filter { isAudioName(it.name) }
            if (audioFiles.isEmpty()) continue
            val tracks = audioFiles
                .sortedWith { left, right -> naturalFilenameOrder.compare(left.name, right.name) }
                .mapIndexed { index, document ->
                    BookTrack(
                        bookId = 0,
                        trackIndex = index,
                        uri = document.uri,
                        title = document.name,
                        durationMs = null,
                    )
                }
            candidates += BulkImportCandidate(
                sourceUri = directory.uri.toString(),
                title = directory.name,
                sourceType = "FOLDER",
                folderUri = directory.uri.toString(),
                tags = findBulkCandidateTagNames(directory.path, directory.name),
                tracks = tracks,
            )
        }
    }
    return candidates
}

/**
 * Scans the selected tree and builds bulk import candidates, probing track durations once
 * during discovery. Malformed individual playlists are skipped so one bad playlist does not
 * block valid siblings; provider/security/invalid-root failures propagate as discovery errors.
 */
internal fun discoverBulkImports(
    resolver: ContentResolver,
    treeUri: Uri,
): List<BulkImportCandidate> {
    val documents = walkTree(resolver, treeUri)
    // The root name is only needed when the root itself is a leaf (no direct subfolders).
    val rootIsLeaf = documents.none { it.isDirectory && !it.path.contains('/') }
    val root = if (rootIsLeaf) queryRootDocument(resolver, treeUri) else null
    val candidates = planBulkCandidates(documents, root) { playlist ->
        try {
            importM3uPlaylist(resolver, documents, playlist)
        } catch (error: InvalidPlaylistException) {
            null
        } catch (error: IOException) {
            // S8: an unreadable individual playlist is skipped, not fatal to the scan.
            null
        }
    }
    return candidates.map { candidate ->
        if (candidate.sourceType == "FOLDER") {
            candidate.copy(
                tracks = candidate.tracks.map { track ->
                    track.copy(durationMs = probeDurationMs(resolver, Uri.parse(track.uri)))
                },
            )
        } else {
            candidate
        }
    }
}

private fun queryRootDocument(resolver: ContentResolver, treeUri: Uri): TreeDocument {
    val rootId = try {
        DocumentsContract.getTreeDocumentId(treeUri)
    } catch (error: IllegalArgumentException) {
        throw IOException("Invalid selected folder", error)
    }
    val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
    val name = resolver.query(
        rootUri,
        arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
    } ?: throw IOException("Could not read the selected folder name")
    // Use the tree URI so the root leaf candidate's sourceUri matches single-folder imports.
    return TreeDocument(treeUri.toString(), name, "", true)
}
