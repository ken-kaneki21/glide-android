package com.gharaudio.launcher

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Reduces low-level noise between phrases. It cannot separate voices or remove noise under speech. */
internal fun quietPauses(samples: ShortArray, checkpoint: () -> Unit = {}): ShortArray {
    require(samples.isNotEmpty())
    val frame = 160
    val energy = DoubleArray((samples.size + frame - 1) / frame) { k ->
        val end = minOf(samples.size, (k + 1) * frame)
        var squares = 0.0
        for (i in k * frame until end) squares += samples[i].toDouble() * samples[i]
        sqrt(squares / (end - k * frame))
    }
    val sorted = energy.sortedArray()
    val floor = sorted[sorted.size / 5]
    if (floor < 4 || sorted[sorted.size * 9 / 10] < floor * 3) return samples.copyOf()
    var gain = 1.0
    return ShortArray(samples.size) { i ->
        if (i % frame == 0) checkpoint()
        val loudness = energy[i / frame]
        val target = .30 + .70 * ((loudness / floor - 1.2) / 1.8).coerceIn(0.0, 1.0)
        gain += (target - gain) * (if (target > gain) .06 else .004)
        (samples[i] * gain).toInt().toShort()
    }
}

internal fun writeMonoWave(output: OutputStream, pcm: ShortArray) {
    val bytes = pcm.size * 2
    val buffer = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN)
    buffer.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
    buffer.putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
    buffer.put("data".toByteArray()).putInt(bytes)
    pcm.forEach { buffer.putShort(it) }
    output.write(buffer.array())
}
