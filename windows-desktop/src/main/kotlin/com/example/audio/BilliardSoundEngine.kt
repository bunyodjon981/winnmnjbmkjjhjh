package com.example.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.FloatControl
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural acoustic synthesizer for Windows Desktop generating the exact same
 * phenolic ball clacks, cue strikes, cushion thuds, pocket drops, and chimes
 * as Android using Java Sound polyphonic Clips.
 */
class BilliardSoundEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sampleRate = 22050
    private val format = AudioFormat(sampleRate.toFloat(), 16, 1, true, false)

    private var ballClips: List<Clip> = emptyList()
    private var cueClips: List<Clip> = emptyList()
    private var cushionClips: List<Clip> = emptyList()
    private var pocketClips: List<Clip> = emptyList()
    private var winClips: List<Clip> = emptyList()
    private var foulClips: List<Clip> = emptyList()

    private var ballIdx = 0
    private var cueIdx = 0
    private var cushionIdx = 0
    private var pocketIdx = 0

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var vibrationEnabled: Boolean = true

    @Volatile
    private var lastBallSoundMs = 0L

    init {
        scope.launch {
            runCatching {
                ballClips = createClipPool(synthesizeBallClack(), 6)
                cueClips = createClipPool(synthesizeCueStrike(), 2)
                cushionClips = createClipPool(synthesizeCushionThud(), 3)
                pocketClips = createClipPool(synthesizePocketDrop(), 2)
                winClips = createClipPool(synthesizeWinChime(), 1)
                foulClips = createClipPool(synthesizeFoulTone(), 1)
            }
        }
    }

    private fun createClipPool(samples: ShortArray, poolSize: Int): List<Clip> {
        val pcm = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val s = samples[i].toInt()
            pcm[i * 2] = (s and 0xFF).toByte()
            pcm[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return List(poolSize) {
            AudioSystem.getClip().apply {
                open(format, pcm, 0, pcm.size)
            }
        }
    }

    private fun playFromPool(clips: List<Clip>, nextIndex: () -> Int, volume: Float) {
        if (!soundEnabled || clips.isEmpty()) return
        val clip = clips[nextIndex() % clips.size]
        runCatching {
            if (clip.isRunning) clip.stop()
            clip.framePosition = 0
            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                val gain = clip.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
                val v = volume.coerceIn(0.05f, 1.0f)
                val db = (20f * log10(v.toDouble()).toFloat()).coerceIn(gain.minimum, gain.maximum)
                gain.value = db
            }
            clip.start()
        }
    }

    fun playBallHit(intensity: Float) {
        if (!soundEnabled || ballClips.isEmpty()) return
        val now = System.currentTimeMillis()
        if (now - lastBallSoundMs < 14L) return
        lastBallSoundMs = now
        val vol = intensity.coerceIn(0.08f, 1.0f)
        playFromPool(ballClips, { ballIdx++ }, vol)
    }

    fun playCueStrike(power: Float) {
        if (!soundEnabled) return
        val vol = (0.35f + power * 0.65f).coerceIn(0.2f, 1.0f)
        playFromPool(cueClips, { cueIdx++ }, vol)
    }

    fun playCushion(intensity: Float) {
        if (!soundEnabled) return
        val vol = (intensity * 0.85f).coerceIn(0.08f, 0.9f)
        playFromPool(cushionClips, { cushionIdx++ }, vol)
    }

    fun playPocket() {
        if (!soundEnabled) return
        playFromPool(pocketClips, { pocketIdx++ }, 0.95f)
    }

    fun playWin() {
        if (!soundEnabled) return
        playFromPool(winClips, { 0 }, 0.9f)
    }

    fun playFoul() {
        if (!soundEnabled) return
        playFromPool(foulClips, { 0 }, 0.7f)
    }

    private fun synthesizeBallClack(): ShortArray {
        val count = (sampleRate * 0.055f).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i / sampleRate.toFloat()
            val envSharp = exp(-t * 155f)
            val envRing = exp(-t * 70f)
            val click = (Random.nextFloat() * 2f - 1f) * exp(-t * 450f) * 0.45f
            val tone = sin(2.0 * PI * 2150.0 * t).toFloat() * 0.50f * envRing +
                sin(2.0 * PI * 3840.0 * t).toFloat() * 0.35f * envSharp +
                sin(2.0 * PI * 5420.0 * t).toFloat() * 0.25f * envSharp
            val sample = ((click + tone) * 0.92f).coerceIn(-1f, 1f)
            out[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthesizeCueStrike(): ShortArray {
        val count = (sampleRate * 0.075f).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i / sampleRate.toFloat()
            val woodEnv = exp(-t * 85f)
            val tipEnv = exp(-t * 280f)
            val chalkNoise = (Random.nextFloat() * 2f - 1f) * tipEnv * 0.38f
            val woodBody = sin(2.0 * PI * 360.0 * t).toFloat() * woodEnv * 0.55f +
                sin(2.0 * PI * 1120.0 * t).toFloat() * exp(-t * 140f) * 0.4f
            val sample = ((chalkNoise + woodBody) * 0.95f).coerceIn(-1f, 1f)
            out[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthesizeCushionThud(): ShortArray {
        val count = (sampleRate * 0.09f).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i / sampleRate.toFloat()
            val env = exp(-t * 58f)
            val thud = sin(2.0 * PI * 115.0 * t).toFloat() * 0.72f +
                sin(2.0 * PI * 235.0 * t).toFloat() * 0.32f
            val sample = (thud * env * 0.95f).coerceIn(-1f, 1f)
            out[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthesizePocketDrop(): ShortArray {
        val count = (sampleRate * 0.22f).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i / sampleRate.toFloat()
            val thump1 = sin(2.0 * PI * 140.0 * t).toFloat() * exp(-t * 45f) * 0.55f
            val rattle = if (t > 0.05f) {
                val tr = t - 0.05f
                ((Random.nextFloat() * 2f - 1f) * 0.35f + sin(2.0 * PI * 210.0 * tr).toFloat() * 0.4f) * exp(-tr * 26f)
            } else 0f
            val sample = ((thump1 + rattle) * 0.9f).coerceIn(-1f, 1f)
            out[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthesizeWinChime(): ShortArray {
        val count = (sampleRate * 0.65f).toInt()
        val out = ShortArray(count)
        val freqs = listOf(523.25f, 659.25f, 783.99f, 1046.50f)
        for (i in 0 until count) {
            val t = i / sampleRate.toFloat()
            var acc = 0f
            freqs.forEachIndexed { idx, freq ->
                val start = idx * 0.09f
                if (t >= start) {
                    val lt = t - start
                    acc += sin(2.0 * PI * freq * lt).toFloat() * exp(-lt * 6.5f) * 0.28f
                }
            }
            out[i] = (acc.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthesizeFoulTone(): ShortArray {
        val count = (sampleRate * 0.28f).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i / sampleRate.toFloat()
            val f = if (t < 0.13f) 260.0 else 195.0
            val lt = if (t < 0.13f) t else t - 0.13f
            val sample = sin(2.0 * PI * f * lt).toFloat() * exp(-lt * 14f) * 0.5f
            out[i] = (sample.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    fun release() {
        (ballClips + cueClips + cushionClips + pocketClips + winClips + foulClips).forEach {
            runCatching { it.close() }
        }
    }
}
