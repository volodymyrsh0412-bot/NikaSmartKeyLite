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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.app.NotificationManager
import android.provider.Settings
import android.media.AudioManager
import android.os.Build

/**
 * Nika 853: the sounds of Nika on a phone that is silent or on vibration. Until now the sounds of the gestures played
 * there too. Vibration and speech are never touched here. The ringer mode is kept and changed by the system's broadcasts,
 * so no sound asks the system for it.
 *
 * Nika 856: "Do not disturb" by itself mutes nothing. On some phones Android reports a silent ringer while it is on, though
 * the person has not silenced the phone, so the ringer the person chose is asked for then. And by default only the sounds
 * of the gestures stay quiet on a silent phone, not the whole sound theme.
 */
object NikaQuietSounds {
  /** The setting "Nika's sounds when the phone is silent". */
  const val PREF = "nika_853_quiet_sounds"
  const val GESTURES = "gestures"
  const val ALL = "all"
  const val KEEP = "keep"

  /** The sounds of gestures and of the windows they open, by the names of their resources. */
  private val GESTURE_SOUNDS =
    setOf("gesture_begin", "gesture_end", "complete", "window_state", "chime_up", "chime_down", "swipe", "ready")

  @Volatile private var started = false
  @Volatile private var silent = false
  @Volatile private var ringer = -1
  @Volatile private var disturb = false
  @Volatile private var mode = GESTURES
  private var receiver: BroadcastReceiver? = null
  private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

  /** Whether the sound with this resource name stays quiet now. Never throws: a failure lets the sound play. */
  @JvmStatic
  fun blocks(context: Context, name: String?): Boolean {
    try {
      if (!started) start(context)
      val quiet = decide(silent, mode, name)
      // The diary: the name of the sound, whether it played, and the ringer mode. Never the text of anything.
      NikaDiag.log("sound", (name ?: "?") + (if (quiet) " muted" else " played") + ", ringer " + ringerName(ringer) + (if (disturb) ", do not disturb" else ""))
      return quiet
    } catch (e: Throwable) {
      if (e is VirtualMachineError && e !is StackOverflowError) throw e
      return false
    }
  }

  /** Pure: the same choice without Android, for the tests. */
  @JvmStatic
  fun decide(ringerSilent: Boolean, mode: String?, name: String?): Boolean {
    if (!ringerSilent) return false
    return when (mode) {
      KEEP -> false
      GESTURES -> name != null && name in GESTURE_SOUNDS
      else -> true
    }
  }

  /**
   * Pure: whether the phone is really silent. [ringer] is what Android reports, [chosen] is the ringer the person chose (-1
   * when it is not known), [disturb] is "Do not disturb".
   */
  @JvmStatic
  fun reallySilent(ringer: Int, chosen: Int, disturb: Boolean): Boolean = if (disturb) isSilent(chosen) else isSilent(ringer)

  private fun refresh(app: Context, am: AudioManager?) {
    ringer = am?.ringerMode ?: -1
    disturb =
      try {
        val f = (app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.currentInterruptionFilter ?: 0
        f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
      } catch (e: RuntimeException) {
        false
      }
    val chosen =
      try {
        Settings.Global.getInt(app.contentResolver, Settings.Global.MODE_RINGER, -1)
      } catch (e: RuntimeException) {
        -1
      }
    silent = reallySilent(ringer, chosen, disturb)
  }

  private fun ringerName(m: Int): String =
    when (m) {
      AudioManager.RINGER_MODE_SILENT -> "silent"
      AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
      AudioManager.RINGER_MODE_NORMAL -> "normal"
      else -> "unknown"
    }

  @Synchronized
  private fun start(context: Context) {
    if (started) return
    val app = context.applicationContext ?: context
    val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    refresh(app, am)
    val prefs = SharedPreferencesUtils.getSharedPreferences(app)
    mode = prefs.getString(PREF, GESTURES) ?: GESTURES
    val l = SharedPreferences.OnSharedPreferenceChangeListener { p, key -> if (key == PREF) mode = p.getString(PREF, GESTURES) ?: GESTURES }
    // A listener that nobody holds is thrown away, so it is kept here.
    listener = l
    prefs.registerOnSharedPreferenceChangeListener(l)
    val r =
      object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
          try {
            refresh(app, am)
          } catch (e: RuntimeException) {
            silent = false
          }
        }
      }
    val f = IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION)
    f.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
    // Only the system sends these protected broadcasts.
    if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_EXPORTED) else app.registerReceiver(r, f)
    receiver = r
    started = true
  }

  private fun isSilent(m: Int): Boolean = m == AudioManager.RINGER_MODE_SILENT || m == AudioManager.RINGER_MODE_VIBRATE
}
