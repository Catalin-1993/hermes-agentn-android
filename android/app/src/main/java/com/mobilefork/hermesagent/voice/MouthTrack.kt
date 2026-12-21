package com.mobilefork.hermesagent.voice

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import java.io.File
import java.nio.ByteOrder

/**
 * The mouth of a whole recording, read from its sound before it is heard: one shape for every [STRETCH_MS].
 * With it the lips of an online voice go with the very syllable that plays, not with a guess from the text.
 */
internal class MouthTrack private constructor(private val shapes: List<MouthShape>) {
    fun at(playedMs: Int): MouthShape {
        val place = (playedMs + LEAD_MS).toFloat() / STRETCH_MS
        val here = shapes.getOrNull(place.toInt()) ?: return MouthShape.Closed
        return here.toward(shapes.getOrNull(place.toInt() + 1) ?: here, place - place.toInt())
    }

    companion object {
        const val STRETCH_MS = 25
        private const val LEAD_MS = 45
        private const val WAIT_US = 10_000L

        /** The mouths of samples that lie between -1 and 1. */
        fun of(samples: Sequence<Float>, sampleRate: Int): MouthTrack {
            val ear = MouthEar(sampleRate)
            val stretch = sampleRate * STRETCH_MS / 1000
            val shapes = ArrayList<MouthShape>()
            var count = 0
            samples.forEach { sample ->
                ear.add(sample)
                if (++count == stretch) {
                    shapes += ear.take()
                    count = 0
                }
            }
            return MouthTrack(shapes)
        }

        /** Listens through [file]; null when this phone cannot read it. Takes a moment, so never on the main thread. */
        fun of(file: File): MouthTrack? = runCatching {
            val source = MediaExtractor()
            try {
                source.setDataSource(file.absolutePath)
                val index = (0 until source.trackCount).first { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
                source.selectTrack(index)
                val format = source.getTrackFormat(index)
                val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
                try {
                    codec.configure(format, null, null, 0)
                    codec.start()
                    listen(source, codec, format)
                } finally {
                    codec.release()
                }
            } finally {
                source.release()
            }
        }.getOrNull()

        private fun listen(source: MediaExtractor, codec: MediaCodec, format: MediaFormat): MouthTrack {
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val info = MediaCodec.BufferInfo()
            val samples = sequence {
                var allIn = false
                while (true) {
                    if (!allIn) {
                        val slot = codec.dequeueInputBuffer(WAIT_US)
                        if (slot >= 0) {
                            val size = source.readSampleData(requireNotNull(codec.getInputBuffer(slot)), 0)
                            if (size < 0) {
                                codec.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                allIn = true
                            } else {
                                codec.queueInputBuffer(slot, 0, size, source.sampleTime, 0)
                                source.advance()
                            }
                        }
                    }
                    val slot = codec.dequeueOutputBuffer(info, WAIT_US)
                    if (slot >= 0) {
                        val sound = requireNotNull(codec.getOutputBuffer(slot)).order(ByteOrder.nativeOrder()).asShortBuffer()
                        while (sound.remaining() >= channels) {
                            var sum = 0f
                            repeat(channels) { sum += sound.get() / 32768f }
                            yield(sum / channels)
                        }
                        codec.releaseOutputBuffer(slot, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return@sequence
                    }
                }
            }.iterator()
            // The first sound settles the format the decoder really gives.
            val first = if (samples.hasNext()) samples.next() else return MouthTrack(emptyList())
            codec.outputFormat.let { out ->
                require(!out.containsKey(MediaFormat.KEY_PCM_ENCODING) || out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
                rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
            return of(sequence { yield(first); yieldAll(samples) }, rate)
        }
    }
}

/**
 * Goes with a recording [player] plays from [file]: by its words at once, and by its own sound as soon as
 * that has been listened through, a fraction of a second later.
 */
internal fun SpokenLine.followRecording(player: MediaPlayer, file: File) {
    followPlayer(player)
    Thread {
        val track = MouthTrack.of(file) ?: return@Thread
        VoiceMouth.hear(this) { runCatching { track.at(player.currentPosition) }.getOrNull() }
    }.apply { name = "HermesMouthTrack"; isDaemon = true }.start()
}
