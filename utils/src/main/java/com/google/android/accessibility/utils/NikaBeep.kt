/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */
package com.google.android.accessibility.utils

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.sin

/**
 * Nika: short own beeps (microphone on and off, "sound" before a translation). They do not depend
 * on the sound theme, play on the accessibility volume and follow the volume of the sounds.
 */
object NikaBeep {
  const val PREF_MIC = "nika_mic_beeps"
  const val PREF_VOLUME = "nika_soundback_vol"
  const val START = 1
  const val STOP = 2
  const val TRANSLATE = 3
  /** Nika 847: a voice command was done. */
  const val DONE = 4

  // Nika 847: the sounds of the voice commands are chosen by the person.
  const val PREF_VOICE_ON = "nika_vs_on_"
  const val PREF_VOICE_SOUND = "nika_vs_sound_"
  const val PREF_VOICE_LEVEL = "nika_vs_level"
  const val PREF_VOICE_VIBRATE = "nika_vs_vibrate"
  const val RISING = "rising"
  const val FALLING = "falling"
  const val SHORT = "short"
  const val SOFT = "soft"
  const val DOUBLE = "double"
  const val CLICK = "click"
  val SOUNDS = listOf(SHORT, SOFT, DOUBLE, RISING, FALLING, CLICK)
  const val QUIET = "quiet"
  const val MEDIUM = "medium"
  const val LOUD = "loud"
  val LEVELS = listOf(QUIET, MEDIUM, LOUD)

  private const val RATE = 22050
  private val handler = Handler(Looper.getMainLooper())
  @Volatile private var micOn = false
  @Volatile private var ownMic = false
  @Volatile private var micSeq = 0
  @Volatile private var beeped = false
  @Volatile private var ownUntil = 0L
  @Volatile private var externalSince = 0L

  /** Nika's own recognizer (voice commands) uses the microphone: no beeps, it is not "outside". */
  @JvmStatic
  fun setOwnMic(on: Boolean) {
    ownMic = on
    if (!on) ownUntil = android.os.SystemClock.uptimeMillis() + 1000
  }

  private fun isOwnMic() = ownMic || android.os.SystemClock.uptimeMillis() < ownUntil

  /** True while another app (the keyboard voice input, a call) holds the microphone. */
  @JvmStatic
  fun externalMic(): Boolean {
    val since = externalSince
    return since != 0L && android.os.SystemClock.uptimeMillis() - since < 120000
  }

  private const val MIC_BEEPS_AVAILABLE = false

  fun micEnabled(context: Context): Boolean =
    SharedPreferencesUtils.getSharedPreferences(context).getBoolean(PREF_MIC, false)

  /** The microphone started or stopped. Beeps only for voice input, and only if the switch is on. */
  @JvmStatic
  fun mic(context: Context, active: Boolean, voiceInput: Boolean) {
    // The sounds of the microphone were removed: the keyboard makes its own, and ours disturbed it.
    if (!MIC_BEEPS_AVAILABLE) return
    try {
      if (isOwnMic()) return
      externalSince = if (active) android.os.SystemClock.uptimeMillis() else 0L
      NikaDiag.log("mic", (if (active) "on" else "off") + ", voice input: " + voiceInput)
      if (active) {
        micOn = voiceInput
        micSeq++
        val seq = micSeq
        // A short flicker of the microphone (a failed start) must not beep.
        if (voiceInput && micEnabled(context)) {
          handler.postDelayed({ if (micOn && micSeq == seq) { beeped = true; play(context, START) } }, 500)
        }
      } else if (micOn) {
        micOn = false
        micSeq++
        if (beeped) {
          beeped = false
          if (micEnabled(context)) play(context, STOP)
        }
      }
    } catch (e: Throwable) {
      // skip
    }
  }

  /** Pairs of a tone in hertz (0 is silence) and its time in milliseconds. */
  private fun tones(sound: String): IntArray =
    when (sound) {
      RISING -> intArrayOf(700, 90, 1000, 90)
      FALLING -> intArrayOf(1000, 90, 700, 90)
      SOFT -> intArrayOf(520, 200)
      DOUBLE -> intArrayOf(900, 60, 0, 50, 900, 60)
      CLICK -> intArrayOf(1800, 14)
      else -> intArrayOf(880, 90)
    }

  fun voiceOn(context: Context, kind: Int): Boolean =
    SharedPreferencesUtils.getSharedPreferences(context).getBoolean(PREF_VOICE_ON + kind, kind != DONE)

  fun voiceSound(context: Context, kind: Int): String =
    SharedPreferencesUtils.getSharedPreferences(context).getString(PREF_VOICE_SOUND + kind, null)
      ?: when (kind) {
        START -> RISING
        STOP -> FALLING
        else -> DOUBLE
      }

  fun voiceLevel(context: Context): String =
    SharedPreferencesUtils.getSharedPreferences(context).getString(PREF_VOICE_LEVEL, MEDIUM) ?: MEDIUM

  fun voiceVibrate(context: Context): Boolean =
    SharedPreferencesUtils.getSharedPreferences(context).getBoolean(PREF_VOICE_VIBRATE, false)

  /** The signal of the voice commands. [alone]: nothing is said before it, so without the sound there is a vibration. */
  @JvmStatic
  @JvmOverloads
  fun voice(context: Context, kind: Int, alone: Boolean = false) {
    val on = voiceOn(context, kind)
    if (on) sound(context, voiceSound(context, kind))
    if ((voiceVibrate(context) && (on || kind == START)) || (alone && !on)) vibrate(context, if (kind == START) 60L else 30L)
  }

  /** Plays one of [SOUNDS] with the volume of the voice commands. */
  fun sound(context: Context, id: String) {
    val gain =
      when (voiceLevel(context)) {
        QUIET -> 0.35f
        LOUD -> 2.4f
        else -> 1f
      }
    render(context, tones(id), if (id == SOFT) gain * 0.8f else gain, if (id == SOFT) 1500f else if (id == CLICK) 60f else 200f)
  }

  private fun vibrate(context: Context, ms: Long) {
    try {
      @Suppress("DEPRECATION")
      (context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator)?.vibrate(
        android.os.VibrationEffect.createOneShot(ms, android.os.VibrationEffect.DEFAULT_AMPLITUDE)
      )
    } catch (e: RuntimeException) {
      // no vibrator
    }
  }

  @JvmStatic
  fun play(context: Context, kind: Int) {
    val tones =
      when (kind) {
        START -> tones(RISING)
        STOP -> tones(FALLING)
        else -> tones(SHORT)
      }
    render(context, tones, 1f, 200f)
  }

  private fun render(context: Context, tones: IntArray, gain: Float, fadeSamples: Float) {
    // SmartKey 125: a silent phone keeps the short sounds quiet; the vibration and the speech stay.
    if (NikaQuietSounds.blocks(context, "nika_beep")) return
    try {
      val pref = SharedPreferencesUtils.getSharedPreferences(context)
      val level = pref.getInt(PREF_VOLUME, 50).coerceIn(0, 100) / 100f
      var time = 0
      for (n in 1 until tones.size step 2) time += tones[n]
      val data = ShortArray(RATE * time / 1000 + tones.size)
      var at = 0
      for (n in tones.indices step 2) {
        val samples = RATE * tones[n + 1] / 1000
        for (i in 0 until samples) {
          val fade = minOf(1f, i / fadeSamples, (samples - i) / fadeSamples)
          data[at++] = (sin(2.0 * PI * tones[n] * i / RATE) * fade * 12000 * gain).toInt().coerceIn(-32000, 32000).toShort()
        }
      }
      val track =
        AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
              .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
              .build()
          )
          .setAudioFormat(
            AudioFormat.Builder()
              .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
              .setSampleRate(RATE)
              .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
              .build()
          )
          .setBufferSizeInBytes(data.size * 2)
          .setTransferMode(AudioTrack.MODE_STATIC)
          .build()
      track.write(data, 0, data.size)
      track.setVolume(level)
      track.play()
      handler.postDelayed(
        {
          try {
            track.release()
          } catch (e: Throwable) {
            // skip
          }
        },
        (time + 300).toLong(),
      )
    } catch (e: Throwable) {
      // skip
    }
  }
}
