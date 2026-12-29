package com.example.export

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.MdtaMetadataEntry
import androidx.media3.container.Mp4LocationData
import androidx.media3.container.Mp4OrientationData
import androidx.media3.container.Mp4TimestampData
import androidx.media3.container.XmpData
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Muxer
import androidx.media3.transformer.DefaultMuxer
import com.google.common.collect.ImmutableList
import java.nio.ByteBuffer

@OptIn(UnstableApi::class)
object ExportMetadataSanitizer {

    /**
     * Returns true for descriptive/identifying metadata entries (timestamps, GPS coordinates, XMP,
     * device/encoder/software tags, source-path MDTA keys, comments, etc.) that should be stripped,
     * while preserving structural MP4 container/orientation/auxiliary-track entries.
     */
    fun shouldStrip(entry: Metadata.Entry): Boolean {
        return when (entry) {
            is Mp4OrientationData -> false
            is MdtaMetadataEntry -> {
                val k = entry.key
                val isStructural = k == MdtaMetadataEntry.KEY_ANDROID_CAPTURE_FPS ||
                    k.startsWith("auxiliary.tracks.")
                !isStructural
            }
            is Mp4TimestampData,
            is Mp4LocationData,
            is XmpData -> true
            else -> true
        }
    }
}

@OptIn(UnstableApi::class)
class CleanMetadataMuxer(
    private val delegate: Muxer
) : Muxer {

    var strippedEntryCount: Int = 0
        private set

    var preservedEntryCount: Int = 0
        private set

    override fun addTrack(format: Format): Int {
        return delegate.addTrack(format)
    }

    override fun writeSampleData(trackIndex: Int, data: ByteBuffer, bufferInfo: BufferInfo) {
        delegate.writeSampleData(trackIndex, data, bufferInfo)
    }

    override fun addMetadataEntry(metadataEntry: Metadata.Entry) {
        if (ExportMetadataSanitizer.shouldStrip(metadataEntry)) {
            strippedEntryCount++
        } else {
            preservedEntryCount++
            delegate.addMetadataEntry(metadataEntry)
        }
    }

    override fun close() {
        delegate.close()
    }
}

@OptIn(UnstableApi::class)
class CleanMetadataMuxerFactory(
    private val delegate: Muxer.Factory = DefaultMuxer.Factory()
) : Muxer.Factory {

    override fun create(path: String): Muxer {
        return CleanMetadataMuxer(delegate.create(path))
    }

    override fun getSupportedSampleMimeTypes(trackType: Int): ImmutableList<String> {
        return delegate.getSupportedSampleMimeTypes(trackType)
    }

    override fun supportsWritingNegativeTimestampsInEditList(): Boolean {
        return delegate.supportsWritingNegativeTimestampsInEditList()
    }
}
