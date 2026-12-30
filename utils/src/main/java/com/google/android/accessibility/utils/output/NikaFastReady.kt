/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.utils.output

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.google.android.accessibility.utils.NikaDiag

/**
 * SmartKey 126 (Nika 859/860): with "Quick start of speech" the sound of the phone is kept ready between the phrases: an almost
 * silent sound plays for some seconds after each phrase, so the first word is not lost while the sound wakes up. It stops at
 * once when the microphone is used (Nika 860: before, voice input did not hear the person), during a call and in power saving.
 * Only from Android 11, as the quick way of the sound itself.
 */
object NikaFastReady {
  private const val KEEP_MS = 15_000L
  private val main = Handler(Looper.getMainLooper())
  @Volatile private var track: AudioTrack? = null
  @Volatile private var lastPost = 0L
  private var app: Context? = null
  private val stopIt = Runnable { safe { silence() } }

  private fun safe(block: () -> Unit) {
    try {
      block()
    } catch (e: RuntimeException) {
      NikaDiag.log("tts", "the sound is not kept ready: " + e.javaClass.simpleName)
      track = null
    }
  }

  /** From the thread of the speech: cheap. */
  @JvmStatic
  fun spoke(context: Context) {
    if (!NikaFastSpeech.on || Build.VERSION.SDK_INT < Build.VERSION_CODES.R || LowLatencyAudio.isMicrophoneInUse()) return
    val now = SystemClock.uptimeMillis()
    if (now - lastPost < 400) return
    lastPost = now
    if (app == null) app = context.applicationContext
    LowLatencyAudio.onMicrophone = { microphone() }
    main.post { safe { play() } }
  }

  /** The setting was switched off. */
  @JvmStatic
  fun off() {
    LowLatencyAudio.onMicrophone = null
    main.post { safe { silence() } }
  }

  private fun microphone() {
    if (track == null) return
    if (Looper.myLooper() == Looper.getMainLooper()) safe { hush() } else main.postAtFrontOfQueue { safe { hush() } }
  }

  private fun hush() {
    if (track != null) NikaDiag.log("tts", "the sound is not kept ready: the microphone")
    silence()
  }

  private fun play() {
    val c = app ?: return
    if (!NikaFastSpeech.on || LowLatencyAudio.isMicrophoneInUse()) return silence()
    val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    if (am.mode != AudioManager.MODE_NORMAL || (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode) return silence()
    main.removeCallbacks(stopIt)
    main.postDelayed(stopIt, KEEP_MS)
    if (track != null) return
    val rate = 16000
    val data = ShortArray(rate) { i -> if (i % 64 < 32) 2 else -2 }
    val t =
      AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        )
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(data.size * 2)
        .build()
    t.write(data, 0, data.size)
    t.setLoopPoints(0, data.size, -1)
    t.play()
    track = t
  }

  private fun silence() {
    main.removeCallbacks(stopIt)
    val t = track ?: return
    track = null
    try {
      t.stop()
    } catch (e: IllegalStateException) {
      // skip
    }
    t.release()
  }
}
