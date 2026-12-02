package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural acoustic synthesizer generating realistic phenolic ball clacks,
 * wooden cue-tip impacts, rubber rail thuds, pocket drops, and chimes
 * loaded into a low-latency polyphonic SoundPool.
 */
class BilliardSoundEngine(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sampleRate = 22050

    private var soundPool: SoundPool? = null
    private var ballHitId = 0
    private var cueHitId = 0
    private var cushionId = 0
    private var pocketId = 0
    private var winId = 0
    private var foulId = 0

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var vibrationEnabled: Boolean = true

    private var lastBallSoundMs = 0L

    init {
        initSoundPool()
    }

    private fun initSoundPool() {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val pool = SoundPool.Builder()
            .setMaxStreams(14)
            .setAudioAttributes(attrs)
            .build()
        soundPool = pool

        scope.launch {
            runCatching {
                val ballFile = writeWav("snd_ball_hit.wav", synthesizeBallClack())
                val cueFile = writeWav("snd_cue_hit.wav", synthesizeCueStrike())
                val cushionFile = writeWav("snd_cushion.wav", synthesizeCushionThud())
                val pocketFile = writeWav("snd_pocket.wav", synthesizePocketDrop())
                val winFile = writeWav("snd_win.wav", synthesizeWinChime())
                val foulFile = writeWav("snd_foul.wav", synthesizeFoulTone())

                ballHitId = pool.load(ballFile.absolutePath, 1)
                cueHitId = pool.load(cueFile.absolutePath, 1)
                cushionId = pool.load(cushionFile.absolutePath, 1)
                pocketId = pool.load(pocketFile.absolutePath, 1)
                winId = pool.load(winFile.absolutePath, 1)
                foulId = pool.load(foulFile.absolutePath, 1)
            }
        }
    }

    fun playBallHit(intensity: Float) {
        if (!soundEnabled || ballHitId == 0) return
        val now = System.currentTimeMillis()
        if (now - lastBallSoundMs < 14L) return
        lastBallSoundMs = now
        val vol = intensity.coerceIn(0.08f, 1.0f)
        val rate = 0.92f + (intensity * 0.16f).coerceAtMost(0.22f)
        soundPool?.play(ballHitId, vol, vol, 1, 0, rate)
    }

    fun playCueStrike(power: Float) {
        if (soundEnabled && cueHitId != 0) {
            val vol = (0.35f + power * 0.65f).coerceIn(0.2f, 1.0f)
            val rate = 0.90f + power * 0.18f
            soundPool?.play(cueHitId, vol, vol, 2, 0, rate)
        }
        vibrate((14 + (power * 28).toInt()).toLong(), (60 + (power * 160).toInt()).coerceIn(40, 220))
    }

    fun playCushion(intensity: Float) {
        if (!soundEnabled || cushionId == 0) return
        val vol = (intensity * 0.85f).coerceIn(0.08f, 0.9f)
        soundPool?.play(cushionId, vol, vol, 1, 0, 0.95f + intensity * 0.1f)
    }

    fun playPocket() {
        if (soundEnabled && pocketId != 0) {
            soundPool?.play(pocketId, 0.95f, 0.95f, 2, 0, 1.0f)
        }
        vibrate(35L, 140)
    }

    fun playWin() {
        if (soundEnabled && winId != 0) {
            soundPool?.play(winId, 0.9f, 0.9f, 3, 0, 1.0f)
        }
        vibrate(75L, 190)
    }

    fun playFoul() {
        if (soundEnabled && foulId != 0) {
            soundPool?.play(foulId, 0.7f, 0.7f, 2, 0, 1.0f)
        }
        vibrate(45L, 160)
    }

    private fun vibrate(durationMs: Long, amplitude: Int) {
        if (!vibrationEnabled) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(durationMs, amplitude)
                )
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
                } else {
                    @Suppress("DEPRECATION")
                    v?.vibrate(durationMs)
                }
            }
        }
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

    private fun writeWav(filename: String, samples: ShortArray): File {
        val file = File(context.cacheDir, filename)
        val byteStream = ByteArrayOutputStream(44 + samples.size * 2)
        val dataSize = samples.size * 2
        val totalSize = 36 + dataSize

        fun writeString(s: String) = byteStream.write(s.toByteArray(Charsets.US_ASCII))
        fun writeInt(v: Int) {
            byteStream.write(v and 0xFF)
            byteStream.write((v shr 8) and 0xFF)
            byteStream.write((v shr 16) and 0xFF)
            byteStream.write((v shr 24) and 0xFF)
        }
        fun writeShort(v: Int) {
            byteStream.write(v and 0xFF)
            byteStream.write((v shr 8) and 0xFF)
        }

        writeString("RIFF")
        writeInt(totalSize)
        writeString("WAVE")
        writeString("fmt ")
        writeInt(16) // PCM chunk size
        writeShort(1) // PCM format
        writeShort(1) // Mono
        writeInt(sampleRate)
        writeInt(sampleRate * 2)
        writeShort(2)
        writeShort(16)
        writeString("data")
        writeInt(dataSize)
        for (s in samples) {
            writeShort(s.toInt())
        }

        FileOutputStream(file).use { it.write(byteStream.toByteArray()) }
        return file
    }

    fun release() {
        soundPool?.release()
        soundPool = null
    }
}
