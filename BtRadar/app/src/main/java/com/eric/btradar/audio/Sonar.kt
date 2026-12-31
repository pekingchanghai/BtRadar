package com.eric.btradar.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.sin

/**
 * “声呐”反馈：把 0..1 的接近度变成声音和震动。
 *
 * - 越近：音调越高（约 620Hz → 1720Hz）、间隔越短（约 1.25s → 0.15s）
 * - 声音用 AudioTrack 实时合成，并通过 setPreferredDevice 指定为“手机内置扬声器”，
 *   这样即使耳机正连着手机，提示音也从手机喇叭出来，不会“自己响给自己听”。
 * - 不申请音频焦点：不打断耳机里正在播放的音乐。
 */
class Sonar(context: Context) {

    private val app = context.applicationContext

    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            app.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            app.getSystemService(Vibrator::class.java)
        }
    } catch (e: Exception) {
        null
    }

    /** 声音开关（循环中实时读取，可在播放中切换） */
    @Volatile
    var audioEnabled: Boolean = true

    /** 震动开关 */
    @Volatile
    var vibrateEnabled: Boolean = true

    /** 0..1 接近度；小于 0 表示当前没有有效信号（静音） */
    @Volatile
    var strength: Float = -1f

    @Volatile
    private var running = false

    @Volatile
    private var worker: Thread? = null

    fun start() {
        if (running && worker?.isAlive == true) return
        running = true
        val t = Thread({ loop() }, "sonar-feedback")
        t.isDaemon = true
        worker = t
        t.start()
    }

    fun stop() {
        running = false
        worker = null
        strength = -1f
    }

    /** 只有当前这一代工作线程仍然有效时才继续发声（避免快速 stop/start 后出现两个线程同时响） */
    private fun alive(): Boolean = running && Thread.currentThread() === worker

    private fun loop() {
        val sampleRate = 48_000
        val minBuf = try {
            AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(4096)
        } catch (e: Exception) {
            4096
        }

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track: AudioTrack? = try {
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            null
        }

        if (track != null) {
            // 关键：把提示音路由到手机扬声器，而不是当前连着的蓝牙耳机/音箱
            try {
                val audioManager = app.getSystemService(AudioManager::class.java)
                val speaker = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (speaker != null) track.setPreferredDevice(speaker)
            } catch (e: Exception) {
                // 个别机型路由失败时退回默认输出
            }
            try {
                track.play()
            } catch (_: Exception) {
            }
        }

        val silence = ShortArray(sampleRate / 100) // 10ms 静音

        try {
            while (alive()) {
                val hasSignal = strength >= 0f
                val s = strength.coerceIn(0f, 1f)
                val audioOn = audioEnabled && hasSignal
                val vibOn = vibrateEnabled && hasSignal
                if (!audioOn && !vibOn) {
                    Thread.sleep(20)
                    continue
                }

                val beepMs = (70 + 45 * s).toInt()                              // 70 ~ 115 ms
                val intervalMs = (1250 - 1100 * s).toInt().coerceAtLeast(150)   // 1250 ~ 150 ms
                val freq = 620f + 1100f * s                                     // 620 ~ 1720 Hz

                if (vibOn) vibrate(beepMs)

                if (audioOn && track != null) {
                    writeTone(track, sampleRate, freq, beepMs, volume = 0.55f)
                    var remaining = (intervalMs - beepMs).coerceAtLeast(60)
                    while (remaining > 0 && alive()) {
                        val chunk = minOf(10, remaining)
                        val frames = sampleRate * chunk / 1000
                        if (track.write(silence, 0, frames) <= 0) break
                        remaining -= chunk
                        // 信号消失或用户关掉全部反馈时，立刻中止本次间隔
                        if (strength < 0f || (!audioEnabled && !vibrateEnabled)) break
                    }
                } else {
                    // 仅震动（或音频设备不可用）：按同样的节奏等待
                    var remaining = intervalMs
                    while (remaining > 0 && alive()) {
                        val chunk = minOf(20, remaining)
                        Thread.sleep(chunk.toLong())
                        remaining -= chunk
                        if (strength < 0f || (!audioEnabled || !vibrateEnabled)) break
                    }
                }
            }
        } catch (e: InterruptedException) {
            // 线程退出
        } catch (e: Exception) {
            // AudioTrack 写入失败等：静默退出，下次 start() 会重建
        } finally {
            if (track != null) {
                try {
                    track.pause()
                    track.flush()
                    track.stop()
                } catch (_: Exception) {
                }
                try {
                    track.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun writeTone(track: AudioTrack, sampleRate: Int, freq: Float, durMs: Int, volume: Float) {
        val frames = sampleRate * durMs / 1000
        if (frames <= 0) return
        val buf = ShortArray(frames)
        val fade = (sampleRate * 0.010f).toInt().coerceAtMost(frames / 2).coerceAtLeast(1)
        val twoPiF = 2.0 * PI * freq / sampleRate
        for (i in 0 until frames) {
            val env = when {
                i < fade -> i.toFloat() / fade
                i >= frames - fade -> (frames - i).toFloat() / fade
                else -> 1f
            }
            buf[i] = (sin(twoPiF * i) * env * volume * Short.MAX_VALUE).toInt()
                .coerceIn(-32768, 32767).toShort()
        }
        var written = 0
        while (written < frames && alive()) {
            val n = track.write(buf, written, frames - written)
            if (n <= 0) break
            written += n
        }
    }

    private fun vibrate(ms: Int) {
        val v = vibrator ?: return
        try {
            if (!v.hasVibrator()) return
            v.vibrate(VibrationEffect.createOneShot(ms.toLong().coerceIn(20, 80), 160))
        } catch (_: Exception) {
        }
    }
}
