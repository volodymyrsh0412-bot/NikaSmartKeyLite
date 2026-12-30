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
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.talkback.plus.NikaPlusUi
import com.google.android.accessibility.talkback.preference.base.NikaAppsPreference
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.SharedPreferencesUtils
import com.google.android.accessibility.utils.screencapture.NikaShot

/**
 * Nika 859 (SmartKey 126): a screenshot goes at once to the app that the person chose in the settings. With several apps she asks which one.
 * The chat and the button "Send" stay with the person: Android lets no app send a message in another one.
 */
object NikaShotShare {
  const val PREF = "nika_859_shot_apps"
  /** The phone makes its own picture first: a window over it would be in the picture. */
  private const val AFTER_MS = 1200L

  private val handler = Handler(Looper.getMainLooper())

  internal fun picture(): Intent = Intent(Intent.ACTION_SEND).setType("image/png")

  /** The chosen apps that are still on the phone and take pictures: the package and the name. */
  private fun apps(c: Context): List<Pair<String, String>> {
    val set = SharedPreferencesUtils.getSharedPreferences(c).getStringSet(PREF, null) ?: return emptyList()
    val pm = c.packageManager
    return set
      .mapNotNull { app ->
        try {
          if (pm.queryIntentActivities(picture().setPackage(app), 0).isEmpty()) null
          else app to pm.getApplicationLabel(pm.getApplicationInfo(app, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
          null
        }
      }
      .sortedBy { it.second.lowercase() }
  }

  /** The command "Screenshot": the phone keeps its picture as always, and then the chosen app opens. False: no app is chosen. */
  @JvmStatic
  fun take(service: AccessibilityService): Boolean {
    if (service !is TalkBackService) return false
    // SmartKey 126: Android takes the picture for an app only from Android 11.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    try {
      if (apps(service).isEmpty()) return false
      NikaShot.take(service, -1, service.mainExecutor) { whole, state ->
        val kept = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
        NikaDiag.log("quick", "the screenshot: the phone's own $kept, for an app " + (whole != null))
        handler.postDelayed(
          {
            if (whole == null) NikaQuickActions.say(service, service.getString(NikaBeMyEyes.noPicture(state)))
            else give(service, whole)
          },
          AFTER_MS,
        )
      }
      return true
    } catch (e: RuntimeException) {
      NikaDiag.log("quick", "the screenshot was not sent on: " + e.javaClass.simpleName)
      return false
    }
  }

  /** One app opens at once, of several the person picks one, and without any the list "Share" of the phone comes. */
  internal fun give(service: TalkBackService, picture: Bitmap) {
    val apps = apps(service)
    if (apps.size < 2) return to(service, picture, apps.firstOrNull()?.first.orEmpty())
    val names = apps.map { it.second } + service.getString(R.string.nika_859_shot_other)
    val shown = NikaPlusUi.list(service, service.getString(R.string.nika_859_shot), names) { i -> to(service, picture, apps.getOrNull(i)?.first.orEmpty()) }
    if (!shown) to(service, picture, "")
  }

  private fun to(service: TalkBackService, picture: Bitmap, app: String) {
    if (!NikaQuickActions.share(service, picture, app)) NikaQuickActions.say(service, service.getString(R.string.nika_share_failed))
  }
}

/** The apps for a screenshot: only those that take pictures. */
class NikaShotAppsPreference @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : NikaAppsPreference(context, attrs) {
  init {
    // SmartKey 126: Android takes the picture for an app only from Android 11; older phones do not show this.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) isVisible = false
  }

  override fun fits(): (String) -> Boolean {
    val takes = context.packageManager.queryIntentActivities(NikaShotShare.picture(), 0).map { it.activityInfo.packageName }.toSet()
    return { it in takes }
  }
}
