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

import android.accessibilityservice.AccessibilityService
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.talkback.plus.NikaPlusUi
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.SharedPreferencesUtils

/** What is in the list: the newest first, without the app on the screen and without those that were removed. */
internal fun recentApps(all: List<String>, now: String?, exists: (String) -> Boolean): List<String> = all.filter { it != now && exists(it) }

/**
 * Nika 857: a plain list of the recent apps. The screen of the phone has big cards, a button "More" at each and a row with the
 * same apps again. Here every app is there once, the app that is open now is left out, so the last one before it is first.
 */
object NikaRecentList {
  const val PREF = "nika_857_recent_apps"
  const val PHONE = "phone"
  const val NIKA = "nika"
  /** "history" in the name keeps it out of the copies of the settings. */
  private const val PREF_LIST = "nika_857_recent_history"
  private const val MOST = 20
  private const val SYSTEM_MS = 4000L

  private val handler = Handler(Looper.getMainLooper())
  private var apps: ArrayList<String>? = null
  private val screens = HashMap<String, Boolean>()
  private var homes: Set<String>? = null
  private var systemUntil = 0L
  /** The app on the screen now, the home screen too. */
  private var front = ""
  private var dialog: AlertDialog? = null

  private fun prefs(c: Context) = SharedPreferencesUtils.getSharedPreferences(c)

  private fun chosen(c: Context): Boolean = prefs(c).getString(PREF, PHONE) == NIKA && !com.google.android.accessibility.talkback.watch.NikaWatch.isWatch()

  private fun list(c: Context): ArrayList<String> =
    apps ?: ArrayList(prefs(c).getString(PREF_LIST, "").orEmpty().split('\n').filter { it.isNotEmpty() }).also { apps = it }

  /** The apps of the home screen: they are not in the list. */
  private fun homes(c: Context): Set<String> =
    homes ?: c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.toSet().also { homes = it }

  /** Only a real screen of an app counts, not a keyboard or a window over other apps. */
  private fun isScreen(c: Context, app: String, name: String): Boolean =
    screens.getOrPut("$app/$name") {
      if (screens.size > 500) screens.clear()
      try {
        c.packageManager.getActivityInfo(ComponentName(app, name), 0)
        app !in homes(c) && c.packageManager.getLaunchIntentForPackage(app) != null
      } catch (e: PackageManager.NameNotFoundException) {
        false
      }
    }

  @JvmStatic
  fun onEvent(service: TalkBackService, event: AccessibilityEvent?) {
    if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
    try {
      val app = event.packageName?.toString() ?: return
      val name = event.className?.toString() ?: return
      if (name.endsWith("RecentsActivity")) return cover(service)
      if (name.startsWith("android.") || name.startsWith("androidx.")) return
      // Before the phone is unlocked the list cannot be read.
      if (!com.google.android.accessibility.talkback.macros.NikaUnlock.ready(service)) return
      if (app in homes(service)) {
        front = app
        return
      }
      if (!isScreen(service, app, name)) return
      front = app
      val l = list(service)
      if (l.firstOrNull() == app) return
      l.remove(app)
      l.add(0, app)
      while (l.size > MOST) l.removeAt(l.size - 1)
      // It is written down only for those who use it.
      if (chosen(service)) prefs(service).edit().putString(PREF_LIST, l.joinToString("\n")).apply()
    } catch (e: RuntimeException) {
      NikaDiag.log("recents", "the list was not changed: " + e.javaClass.simpleName)
    }
  }

  /** For a while the screen of the phone may open: the person asked for it. */
  @JvmStatic
  fun letSystem() {
    systemUntil = SystemClock.uptimeMillis() + SYSTEM_MS
  }

  /** The gesture "Recent apps". False: the screen of the phone has to open. */
  @JvmStatic
  fun openInstead(service: AccessibilityService): Boolean {
    if (service !is TalkBackService || !chosen(service) || !com.google.android.accessibility.talkback.macros.NikaUnlock.ready(service)) return false
    return show(service, false)
  }

  /** The screen of the phone opened by itself, for example from the bar at the bottom: the list is shown over it. */
  private fun cover(service: TalkBackService) {
    if (!chosen(service) || SystemClock.uptimeMillis() < systemUntil || dialog != null) return
    // The event comes twice; the second one finds the time below.
    letSystem()
    handler.postDelayed({ if (!show(service, true)) NikaDiag.log("recents", "the list was not shown over the phone's screen") }, 200L)
  }

  private fun label(c: Context, app: String): String? =
    try {
      c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(app, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
      null
    }

  private fun show(service: TalkBackService, over: Boolean): Boolean {
    try {
      dialog?.dismiss()
      val found = recentApps(list(service), front) { label(service, it) != null }
      val names = ArrayList<String>(found.map { label(service, it).orEmpty() })
      if (found.isEmpty()) names.add(service.getString(R.string.nika_recent_none))
      val system = names.size
      names.add(service.getString(R.string.nika_857_rec_open))
      var done = false
      val d =
        AlertDialog.Builder(NikaPlusUi.context(service))
          .setItems(names.toTypedArray<CharSequence>()) { _, i ->
            done = true
            when {
              i == system -> system(service, over)
              i < found.size -> open(service, found[i], over)
              over -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            }
          }
          .setOnDismissListener { dialog = null }
          .setOnCancelListener { if (over && !done) handler.postDelayed({ service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }, 150L) }
          .create()
      // The name of the window is said, but it is not one more item before the first app.
      d.window?.setTitle(service.getString(R.string.nika_857_rec_title))
      if (!NikaPlusUi.show(d)) return false
      dialog = d
      NikaDiag.log("recents", "Nika's list, apps " + found.size + (if (over) ", over the phone's screen" else ""))
      return true
    } catch (e: RuntimeException) {
      NikaDiag.log("recents", "no list: " + e.javaClass.simpleName)
      return false
    }
  }

  private fun system(service: TalkBackService, over: Boolean) {
    letSystem()
    if (!over) handler.postDelayed({ service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS) }, 200L)
  }

  /** The same way as from the icon: the app comes back where it was left. */
  private fun open(service: TalkBackService, app: String, over: Boolean) {
    val i = service.packageManager.getLaunchIntentForPackage(app) ?: return
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    try {
      service.startActivity(i)
    } catch (e: RuntimeException) {
      NikaDiag.log("recents", "not opened: " + e.javaClass.simpleName)
      if (over) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }
  }
}
