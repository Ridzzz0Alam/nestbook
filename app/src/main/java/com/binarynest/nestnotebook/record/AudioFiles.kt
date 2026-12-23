package com.binarynest.nestnotebook.record

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.binarynest.nestnotebook.core.AdtsReader
import com.binarynest.nestnotebook.core.Recording
import com.binarynest.nestnotebook.core.RecordingStatus
import com.binarynest.nestnotebook.data.Repository
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

object AudioFiles {
    private const val TAG = "AudioFiles"

    /**
     * Repackages the crash-safe .aac recording as .m4a, which can be searched to an exact time. The sound
     * itself is copied, not compressed again. If this fails, the original stays in place.
     */
    fun finish(repository: Repository, recording: Recording) {
        val source = File(recording.filePath)
        val target = File(source.path.removeSuffix(".aac") + ".m4a")
        try {
            val durationMs = if (source.exists()) remux(source, target) else 0
            if (durationMs > 0) {
                repository.setAudio(recording.id, target, durationMs, RecordingStatus.READY)
                source.delete()
            } else {
                target.delete()
                repository.setStatus(recording.id, RecordingStatus.BROKEN, "Nothing was recorded.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not repackage the recording", e)
            target.delete()
            val durationMs = runCatching { measure(source) }.getOrDefault(0)
            repository.setAudio(recording.id, source, durationMs, RecordingStatus.READY)
        }
    }

    private fun measure(file: File): Long = file.inputStream().use { input ->
        val reader = AdtsReader(input)
        while (reader.next() != null) Unit
        reader.durationMs
    }

    private fun remux(source: File, target: File): Long = source.inputStream().use { input ->
        val reader = AdtsReader(input)
        var frame = reader.next() ?: return 0
        val audio = checkNotNull(reader.format)
        val muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, audio.sampleRate, audio.channels)
            format.setByteBuffer("csd-0", ByteBuffer.wrap(audio.audioSpecificConfig))
            val track = muxer.addTrack(format)
            muxer.start()
            val info = MediaCodec.BufferInfo()
            var index = 0L
            while (true) {
                val timeUs = index * AdtsReader.SAMPLES_PER_FRAME * 1_000_000 / audio.sampleRate
                info.set(0, frame.size, timeUs, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                // The muxer needs a direct buffer on some Android versions.
                val buffer = ByteBuffer.allocateDirect(frame.size)
                buffer.put(frame)
                buffer.flip()
                muxer.writeSampleData(track, buffer, info)
                index++
                frame = reader.next() ?: break
            }
            muxer.stop()
        } finally {
            muxer.release()
        }
        reader.durationMs
    }

    /** Copies a sound file the person picked into the app and adds it to the notebook. */
    fun import(context: Context, repository: Repository, notebookId: Long, uri: Uri): Long = try {
        copyIn(context, repository, notebookId, uri)
    } catch (e: SecurityException) {
        Log.w(TAG, "No access to the file", e)
        throw IOException("The other app didn't give access to this file. Save it to the phone and import it from there.")
    }

    private fun copyIn(context: Context, repository: Repository, notebookId: Long, uri: Uri): Long {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Imported audio"
        val extension = name.substringAfterLast('.', "").filter { it.isLetterOrDigit() }.take(5).ifEmpty { "m4a" }
        val target = File(repository.audioDir, "import_${System.currentTimeMillis()}.$extension")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("The file can't be opened.")
            input.use { from -> target.outputStream().use { from.copyTo(it) } }
            val durationMs = MediaMetadataRetriever().run {
                try {
                    setDataSource(target.path)
                    extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                } catch (_: RuntimeException) {
                    null
                } finally {
                    release()
                }
            } ?: throw IOException("This doesn't look like a sound file the phone can play.")
            return repository.addRecording(
                notebookId, name.substringBeforeLast('.'), target, RecordingStatus.READY, durationMs,
            )
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }
}
