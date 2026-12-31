/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.nikafocus

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.talkback.macros.NikaAutoStart
import com.google.android.accessibility.talkback.plus.NikaPlusUi
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * Nika 861: turns on another screen reader and turns Nika off. When Nika is turned on again (both volume keys), she turns that
 * one off, so that two of them do not speak at once. It needs the permission WRITE_SECURE_SETTINGS, which is given once with a
 * cable; without it the accessibility settings of the phone open.
 */
object NikaReaderSwitch {
  const val ACTION = "nika_pl_reader_switch"
  private const val PREF_OTHER = "nika_861_other_reader"
  private const val SAY_MS = 1500L
  private val handler by lazy { Handler(Looper.getMainLooper()) }

  private class Reader(val name: String, val id: ComponentName)

  /** The enabled services after the change: without those in [off], and with [on] at the end. */
  fun change(list: String?, off: List<ComponentName>, on: ComponentName?): String {
    val rest =
      list.orEmpty().split(':').filter { it.isNotBlank() }.filter { p ->
        (off + listOfNotNull(on)).none { p.equals(it.flattenToString(), true) || p.equals(it.flattenToShortString(), true) }
      }
    return (rest + listOfNotNull(on?.flattenToString())).joinToString(":")
  }

  private fun may(c: Context) = c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

  /** The other programs on the phone that speak and take the touches: only these are screen readers. */
  private fun readers(c: Context): List<Reader> {
    val am = c.getSystemService(AccessibilityManager::class.java) ?: return emptyList()
    return am.installedAccessibilityServiceList
      .filter {
        it.resolveInfo?.serviceInfo != null &&
          it.resolveInfo.serviceInfo.packageName != c.packageName &&
          it.feedbackType and AccessibilityServiceInfo.FEEDBACK_SPOKEN != 0 &&
          it.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_TOUCH_EXPLORATION != 0
      }
      .map {
        val s = it.resolveInfo.serviceInfo
        Reader(it.resolveInfo.loadLabel(c.packageManager).toString(), ComponentName(s.packageName, s.name))
      }
  }

  /** Nika 862: why the action would not work on this phone now, or null. */
  @JvmStatic
  fun problem(c: Context): String? =
    when {
      readers(c).isEmpty() -> c.getString(R.string.nika_861_reader_none)
      !may(c) -> c.getString(R.string.nika_862_need_usb)
      else -> null
    }

  fun go(service: TalkBackService) {
    val all = readers(service)
    NikaDiag.log("reader", "other screen readers " + all.size + ", may switch " + may(service))
    if (all.isEmpty()) return NikaQuickActions.say(service, service.getString(R.string.nika_861_reader_none))
    if (!may(service)) {
      NikaQuickActions.say(service, service.getString(R.string.nika_861_reader_need))
      try {
        service.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      } catch (e: RuntimeException) {
        NikaDiag.log("reader", "the settings did not open: " + e.javaClass.simpleName)
      }
      return
    }
    // Nika 863: the list has a voice of its own. When the phone does not start it, the window of Nika.
    NikaSwitcher.open(service) { if (TalkBackService.getInstance() === service) window(service, all) }
  }

  private fun window(service: TalkBackService, all: List<Reader>) {
    if (all.size == 1) return to(service, all[0])
    NikaPlusUi.list(service, service.getString(R.string.nika_861_reader_which), all.map { it.name }) { to(service, all[it]) }
  }

  /** Nika 863: the switcher turned on [id] instead of Nika. When Nika is on again, that one goes off. */
  fun setOther(c: Context, id: ComponentName) = SharedPreferencesUtils.getSharedPreferences(c).edit().putString(PREF_OTHER, id.flattenToString()).apply()

  private fun to(service: TalkBackService, r: Reader) {
    // Both volume keys bring Nika back only if they are given to her in the settings of the phone.
    val words = if (keysAreMine(service)) R.string.nika_861_reader_on else R.string.nika_861_reader_on_plain
    NikaQuickActions.say(service, service.getString(words, r.name))
    // The words are heard first: after the change there is nobody to say them.
    handler.postDelayed({ change(service, r) }, SAY_MS)
  }

  private fun keysAreMine(c: Context): Boolean =
    try {
      val mine = NikaAutoStart.myComponent(c)
      Settings.Secure.getString(c.contentResolver, "accessibility_shortcut_target_service").orEmpty().split(':').any {
        ComponentName.unflattenFromString(it) == mine
      }
    } catch (e: RuntimeException) {
      false
    }

  private fun change(service: TalkBackService, r: Reader) {
    val c = service.applicationContext
    val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    try {
      SharedPreferencesUtils.getSharedPreferences(c).edit().putString(PREF_OTHER, r.id.flattenToString()).apply()
      // The other one is on before Nika is off: the phone is never without speech.
      Settings.Secure.putString(c.contentResolver, key, change(Settings.Secure.getString(c.contentResolver, key), emptyList(), r.id))
      handler.postDelayed(
        {
          val on = Settings.Secure.getString(c.contentResolver, key).orEmpty().split(':').mapNotNull { ComponentName.unflattenFromString(it) }
          if (r.id in on) {
            // Otherwise Nika would put herself back.
            NikaAutoStart.userTurnedOff(c)
            service.disableSelf()
          } else NikaQuickActions.say(service, service.getString(R.string.nika_861_reader_fail))
        },
        SAY_MS,
      )
    } catch (e: RuntimeException) {
      NikaDiag.log("reader", "not switched: " + e.javaClass.simpleName)
      NikaQuickActions.say(service, service.getString(R.string.nika_861_reader_fail))
    }
  }

  /** Whether the person went from Nika to another screen reader with this action, and it is still on. */
  @JvmStatic
  fun away(c: Context): Boolean =
    try {
      val other = SharedPreferencesUtils.getSharedPreferences(c).getString(PREF_OTHER, null)?.let { ComponentName.unflattenFromString(it) }
      other != null &&
        other in Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').mapNotNull { ComponentName.unflattenFromString(it) }
    } catch (e: RuntimeException) {
      false
    }

  /** Nika is on again: the screen reader that she had turned on goes off. Only that one, and only once. */
  @JvmStatic
  fun started(service: TalkBackService) {
    try {
      com.google.android.accessibility.talkback.macros.NikaUnlock.run(service) {
        val p = SharedPreferencesUtils.getSharedPreferences(service)
        val other = p.getString(PREF_OTHER, null)?.let { ComponentName.unflattenFromString(it) }
        if (other != null) {
          p.edit().remove(PREF_OTHER).apply()
          if (may(service)) {
            val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            Settings.Secure.putString(service.contentResolver, key, change(Settings.Secure.getString(service.contentResolver, key), listOf(other), null))
            NikaDiag.log("reader", "the other screen reader is off")
          }
        }
      }
    } catch (e: RuntimeException) {
      NikaDiag.log("reader", "the other one was not turned off: " + e.javaClass.simpleName)
    }
  }
}
