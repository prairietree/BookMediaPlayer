package io.github.prairietree.bookmediaplayer.library

import android.content.ContentResolver
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import java.io.IOException

// Metadata probing failures are common (unsupported codec, revoked permission) and should not abort an import.
internal fun probeDurationMs(resolver: ContentResolver, uri: Uri): Long? {
    val retriever = MediaMetadataRetriever()
    return try {
        resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            retriever.setDataSource(descriptor.fileDescriptor)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        }
    } catch (error: RuntimeException) {
        null
    } catch (error: IOException) {
        null
    } finally {
        retriever.release()
    }
}

internal fun totalDurationMs(trackDurationsMs: List<Long?>): Long? =
    if (trackDurationsMs.any { it == null }) null else trackDurationsMs.sumOf { it ?: 0L }

internal suspend fun backfillBookDuration(dao: BookDao, id: Long, probe: (String) -> Long?) {
    val book = dao.findById(id) ?: return
    if (book.durationMs != null && book.durationMs > 0) return
    if (book.sourceType == "FILE") {
        val duration = probe(book.sourceUri)?.takeIf { it > 0 }
        if (duration != null) dao.updateFileDuration(id, duration)
        else Log.w("MediaDuration", "Duration unavailable for book $id")
    } else if (book.sourceType == "FOLDER" || book.sourceType == "PLAYLIST") {
        val tracks = dao.findTracks(id)
        val durations = tracks.filter { it.durationMs == null || it.durationMs <= 0 }
            .mapNotNull { track ->
                probe(track.uri)?.takeIf { it > 0 }?.let { track.trackIndex to it }
            }.toMap()
        if (tracks.isEmpty() || durations.size < tracks.count { it.durationMs == null || it.durationMs <= 0 }) {
            Log.w("MediaDuration", "Some durations are unavailable for book $id")
        }
        dao.updateTrackDurations(id, durations)
    } else {
        Log.w("MediaDuration", "Unknown source type for book $id")
    }
}
