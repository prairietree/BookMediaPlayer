package io.github.prairietree.bookmediaplayer.library

import android.content.ContentResolver
import android.media.MediaMetadataRetriever
import android.net.Uri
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
