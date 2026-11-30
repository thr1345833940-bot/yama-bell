package org.yamabell.app

import android.content.Context
import android.media.SoundPool

internal class BellAudio(
    context: Context,
    private val onFailure: (Tone) -> Unit = {},
) : AutoCloseable {
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(bellAttributes).build()
    private val sounds = mutableMapOf<Tone, Int>()
    private val ready = mutableSetOf<Int>()
    private val failed = mutableSetOf<Tone>()
    private val streams = ArrayDeque<Int>()
    private var pending: Strike? = null
    private var closed = false

    init {
        pool.setOnLoadCompleteListener { _, sample, status ->
            if (closed) return@setOnLoadCompleteListener
            val tone = sounds.entries.firstOrNull { it.value == sample }?.key ?: return@setOnLoadCompleteListener
            if (status == 0) {
                ready.add(sample)
                pending?.takeIf { it.tone == tone }?.let { strike ->
                    pending = null
                    play(strike.tone, strike.volume, strike.pitch)
                }
            } else {
                failed += tone
                onFailure(tone)
            }
        }
        for (tone in Tone.entries) {
            val sample = pool.load(context, tone.raw, 1)
            sounds[tone] = sample
            if (sample == 0) failed += tone
        }
    }

    fun play(tone: Tone, volume: Float, pitch: Float = 1f) {
        if (closed || volume <= 0f) return
        if (tone in failed) {
            onFailure(tone)
            return
        }
        val sample = sounds.getValue(tone)
        if (sample !in ready) {
            pending = Strike(tone, volume, pitch)
            return
        }
        val stream = pool.play(sample, volume, volume, 1, 0, pitch.coerceIn(.5f, 2f))
        if (stream == 0) return
        if (streams.size >= 12) streams.removeFirst()
        streams.addLast(stream)
    }

    fun silence() {
        pending = null
        streams.forEach(pool::stop)
        streams.clear()
    }

    override fun close() {
        if (closed) return
        silence()
        closed = true
        pool.release()
    }

    private data class Strike(val tone: Tone, val volume: Float, val pitch: Float)
}
