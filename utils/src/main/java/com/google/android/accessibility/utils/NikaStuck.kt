/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.utils

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.google.android.accessibility.utils.output.SpeechControllerImpl

/**
 * The texts of Nika are spoken one after another: the next one waits until the engine says that the last one is finished.
 * Some engines never say it (music began in the middle of "Pause", the phone put the engine to sleep), and then every
 * notification waited behind that phrase and was lost. Here such a phrase is let go: nothing is heard, the engine reports
 * nothing, but the phrase is still "being spoken". The texts behind it are spoken at once.
 *
 * The time is taken with the sleep of the phone counted in. It acts only when the speech of the engine can be seen in the
 * list of the sounds that play now (NikaTtsWatch has seen it at least once).
 */
object NikaStuck {
  /** The engine began to speak, then nothing is heard for so long. */
  const val HEARD_MS = 6000L
  /** The engine has not begun at all: voices from the internet may need a long time. */
  const val START_MS = 12000L
  /** The engine keeps its sound open, so the silence cannot be seen: more than any reading of this text can take. */
  const val OPEN_MS = 30000L
  private const val EVERY_MS = 3000L

  private val main = Handler(Looper.getMainLooper())
  private var app: Context? = null
  private var controller: SpeechControllerImpl? = null
  private var silentSince = 0L
  private var posted = false
  private var freed = 0
  private var lastFreed = 0L

  /** [stillMs]: since the engine reported anything about the phrase; [silentMs]: since the last sound of speech. */
  @JvmStatic
  fun isStuck(heard: Boolean, stillMs: Long, silentMs: Long, speechNow: Boolean, chars: Int): Boolean =
    when {
      speechNow -> stillMs >= OPEN_MS + chars * 300L
      heard -> stillMs >= HEARD_MS && silentMs >= HEARD_MS
      else -> stillMs >= START_MS + minOf(chars * 25L, 8000L) && silentMs >= HEARD_MS
    }

  @android.annotation.SuppressLint("NewApi")
  private fun speechNow(c: Context): Boolean {
    val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val now = am.activePlaybackConfigurations.any { it.audioAttributes?.contentType == AudioAttributes.CONTENT_TYPE_SPEECH }
    if (now) silentSince = 0L else if (silentSince == 0L) silentSince = SystemClock.elapsedRealtime()
    return now
  }

  /** From the list of the sounds that play now. */
  @JvmStatic
  fun onSounds(speech: Boolean) {
    if (speech) silentSince = 0L else if (silentSince == 0L) silentSince = SystemClock.elapsedRealtime()
  }

  /** The engine speaks, so letting a phrase go has helped. */
  @JvmStatic
  fun onEngineStart() {
    freed = 0
  }

  @JvmStatic
  fun screenOff(c: Context): Boolean =
    try {
      !(c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
    } catch (e: Throwable) {
      false
    }

  /** A new text is given: a phrase that hangs is let go before it, so the new text is spoken at once. */
  @JvmStatic
  fun onSpeak(c: Context, speechController: Any) {
    controller = speechController as? SpeechControllerImpl ?: return
    app = c.applicationContext ?: c
    if (Looper.myLooper() == Looper.getMainLooper()) look()
    if (!posted) {
      posted = true
      main.postDelayed(again, HEARD_MS + 500L)
    }
  }

  private val again: Runnable =
    object : Runnable {
      override fun run() {
        posted = false
        look()
        if (controller?.nikaHasPhrase() == true) {
          posted = true
          main.postDelayed(this, EVERY_MS)
        }
      }
    }

  private fun look() {
    val c = app ?: return
    val sc = controller ?: return
    try {
      if (!sc.nikaHasPhrase()) return
      val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
      if (am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION) return
      val speech = speechNow(c)
      val silent = if (silentSince == 0L) 0L else SystemClock.elapsedRealtime() - silentSince
      if (!sc.nikaFree(speech, silent, screenOff(c))) return
      val now = SystemClock.elapsedRealtime()
      freed = if (now - lastFreed > 120000L) 1 else freed + 1
      lastFreed = now
      // Letting go did not bring the speech back: the engine itself is connected again.
      if (freed >= 2) {
        freed = 0
        NikaTtsWatch.connectAgain("a phrase hangs for the second time and the engine is silent")
      }
    } catch (e: Throwable) {
      NikaDiag.log("tts", "stuck: " + e)
    }
  }
}
