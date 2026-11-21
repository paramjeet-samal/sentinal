package com.sentinel.antitheft.security

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates and plays real high-priority alarm audio routed to USAGE_ALARM + optional vibration.
 */
class AlarmAudioEngine(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var playbackJob: Job? = null
    private var previewTimerJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var audioTrack: AudioTrack? = null
    private var previousAlarmVolume: Int? = null

    fun start(
        preset: AlarmSoundPreset,
        volumeFraction: Float,
        vibrate: Boolean,
        previewDurationMillis: Long? = null
    ) {
        stop()

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager != null) {
            runCatching {
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                previousAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                val targetVol = (maxVol * volumeFraction.coerceIn(0.1f, 1.0f)).toInt().coerceIn(1, maxVol)
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
            }
        }

        if (vibrate && previewDurationMillis == null) {
            startVibration()
        }

        if (preset == AlarmSoundPreset.SYSTEM_ALARM) {
            startSystemAlarmPlayer(volumeFraction)
        } else {
            startSynthesizedAlarm(preset, volumeFraction)
        }

        if (previewDurationMillis != null) {
            previewTimerJob = scope.launch {
                delay(previewDurationMillis)
                stop()
            }
        }
    }

    fun stop() {
        previewTimerJob?.cancel()
        previewTimerJob = null

        playbackJob?.cancel()
        playbackJob = null

        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null

        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null

        stopVibration()

        val prev = previousAlarmVolume
        if (prev != null) {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            runCatching {
                audioManager?.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0)
            }
            previousAlarmVolume = null
        }
    }

    private fun startSystemAlarmPlayer(volumeFraction: Float) {
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        if (alarmUri == null) {
            startSynthesizedAlarm(AlarmSoundPreset.TACTICAL_SIREN, volumeFraction)
            return
        }

        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(context, alarmUri)
                isLooping = true
                setVolume(volumeFraction, volumeFraction)
                prepare()
                start()
            }
        }.onFailure {
            startSynthesizedAlarm(AlarmSoundPreset.TACTICAL_SIREN, volumeFraction)
        }
    }

    private fun startSynthesizedAlarm(preset: AlarmSoundPreset, volumeFraction: Float) {
        val sampleRate = 44100
        val bufferSamples = sampleRate / 2 // 0.5s chunk
        val minBufBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(bufferSamples * 2)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(minBufBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioTrack = track
        track.play()

        playbackJob = scope.launch {
            val pcm = ShortArray(bufferSamples)
            var phase = 0.0
            var totalSamples = 0L
            val amplitude = (Short.MAX_VALUE * 0.85f * volumeFraction.coerceIn(0.1f, 1.0f))

            while (isActive) {
                for (i in pcm.indices) {
                    val tSec = (totalSamples + i).toDouble() / sampleRate
                    val (freqHz, gate) = when (preset) {
                        AlarmSoundPreset.TACTICAL_SIREN -> {
                            val sweep = (sin(2.0 * PI * 1.4 * tSec) + 1.0) * 0.5
                            (900.0 + sweep * 1050.0) to 1.0
                        }
                        AlarmSoundPreset.PULSE_KLAXON -> {
                            val cycle = (tSec * 4.0) % 1.0
                            val on = if (cycle < 0.6) 1.0 else 0.0
                            val f = if (((tSec * 2.0).toInt() % 2) == 0) 1480.0 else 1860.0
                            f to on
                        }
                        AlarmSoundPreset.HIGH_BEACON -> {
                            val cycle = (tSec * 2.5) % 1.0
                            val on = if (cycle < 0.72) 1.0 else 0.0
                            2800.0 to on
                        }
                        AlarmSoundPreset.SYSTEM_ALARM -> 1200.0 to 1.0
                    }

                    phase += 2.0 * PI * freqHz / sampleRate
                    if (phase > 2.0 * PI) phase -= 2.0 * PI
                    val sample = (sin(phase) * amplitude * gate).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    pcm[i] = sample.toShort()
                }
                totalSamples += pcm.size
                runCatching {
                    track.write(pcm, 0, pcm.size)
                }.onFailure {
                    return@launch
                }
            }
        }
    }

    private fun startVibration() {
        val pattern = longArrayOf(0, 450, 200, 450, 350)
        val vibrator = getVibrator() ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, 0)
            }
        }
    }

    private fun stopVibration() {
        runCatching { getVibrator()?.cancel() }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
}
