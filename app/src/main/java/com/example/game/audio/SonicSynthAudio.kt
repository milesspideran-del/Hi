package com.example.game.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class SonicSynthAudio {

    private val sampleRate = 22050
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val ringClip = synthTwoTone(987.77f, 1318.51f, 0.14f, 0.35f)
    private val jumpClip = synthSweep(320f, 880f, 0.16f, 0.38f)
    private val boostClip = synthSweep(180f, 1180f, 0.28f, 0.45f)
    private val spinDashClip = synthSweep(240f, 1020f, 0.22f, 0.42f)
    private val homingClip = synthTwoTone(1480f, 1975f, 0.12f, 0.4f)
    private val smashClip = synthSweep(460f, 110f, 0.20f, 0.45f)
    private val stompClip = synthSweep(220f, 55f, 0.24f, 0.5f)
    private val springClip = synthSweep(390f, 1240f, 0.22f, 0.4f)
    private val hazardClip = synthSweep(540f, 140f, 0.28f, 0.38f)
    private val lightDashClip = synthSweep(1100f, 2200f, 0.18f, 0.36f)
    private val stepGrassClip = synthSweep(140f, 75f, 0.045f, 0.22f)
    private val stepWoodClip = synthSweep(210f, 110f, 0.045f, 0.24f)
    private val stepMarbleClip = synthSweep(320f, 165f, 0.045f, 0.24f)
    private val grindClip = synthTwoTone(1850f, 2400f, 0.045f, 0.22f)
    private val goalClip = synthArpeggio(floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f), 0.42f, 0.42f)

    @Volatile
    var enabled: Boolean = true

    fun playRing() = playAsync(ringClip)
    fun playJump() = playAsync(jumpClip)
    fun playBoost() = playAsync(boostClip)
    fun playSpinDash() = playAsync(spinDashClip)
    fun playHoming() = playAsync(homingClip)
    fun playSmash() = playAsync(smashClip)
    fun playStomp() = playAsync(stompClip)
    fun playSpring() = playAsync(springClip)
    fun playHazard() = playAsync(hazardClip)
    fun playLightDash() = playAsync(lightDashClip)
    fun playFootstep(surface: String) = playAsync(
        when (surface) {
            "wood" -> stepWoodClip
            "marble" -> stepMarbleClip
            else -> stepGrassClip
        }
    )
    fun playGrindTick() = playAsync(grindClip)
    fun playGoal() = playAsync(goalClip)

    fun release() {
        scope.cancel()
    }

    private fun playAsync(pcm: ShortArray) {
        if (!enabled) return
        scope.launch {
            runCatching {
                val byteCount = pcm.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(byteCount)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                val durationMs = (pcm.size * 1000L) / sampleRate + 60L
                kotlinx.coroutines.delay(durationMs)
                track.stop()
                track.release()
            }
        }
    }

    private fun synthSweep(fStart: Float, fEnd: Float, durSec: Float, amp: Float): ShortArray {
        val n = (sampleRate * durSec).toInt()
        val out = ShortArray(n)
        var phase = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val freq = fStart + (fEnd - fStart) * t
            phase += (2f * PI.toFloat() * freq) / sampleRate
            val env = exp(-t * 3.8f) * (1f - t * 0.25f)
            out[i] = (sin(phase) * env * amp * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthTwoTone(f1: Float, f2: Float, durSec: Float, amp: Float): ShortArray {
        val n = (sampleRate * durSec).toInt()
        val out = ShortArray(n)
        val split = n / 3
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val freq = if (i < split) f1 else f2
            val env = exp(-t * 4.5f)
            val s = sin(2f * PI.toFloat() * freq * (i.toFloat() / sampleRate))
            out[i] = (s * env * amp * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthArpeggio(freqs: FloatArray, durSec: Float, amp: Float): ShortArray {
        val n = (sampleRate * durSec).toInt()
        val out = ShortArray(n)
        val seg = n / freqs.size
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val idx = (i / seg).coerceAtMost(freqs.lastIndex)
            val env = exp(-t * 2.2f)
            val s = sin(2f * PI.toFloat() * freqs[idx] * (i.toFloat() / sampleRate))
            out[i] = (s * env * amp * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
