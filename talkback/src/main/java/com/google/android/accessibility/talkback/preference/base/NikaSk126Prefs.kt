/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.preference.base

import android.app.AlertDialog
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.AttributeSet
import androidx.preference.Preference
import com.google.android.accessibility.material.preference.AccessibilitySuiteSwitchPreference
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.utils.SharedPreferencesUtils

/** SmartKey 126: a switch for what works only from Android 11; older phones do not show it at all. */
class NikaFromRSwitchPreference @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
  AccessibilitySuiteSwitchPreference(context, attrs) {
  init {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) isVisible = false
  }
}

/**
 * SmartKey 126 (Nika 853/859): a list of apps with marks; the chosen ones are kept as a set under the key. It opens from the
 * keys as any list: the arrows go over the apps, the middle key marks one.
 */
open class NikaAppsPreference @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : Preference(context, attrs) {
  init {
    isPersistent = false
  }

  private fun prefs() = SharedPreferencesUtils.getSharedPreferences(context)

  private fun chosen(): MutableSet<String> = prefs().getStringSet(key, null)?.toMutableSet() ?: HashSet()

  private val about: CharSequence? = super.getSummary()

  override fun getSummary(): CharSequence {
    val n = chosen().size
    val base = about ?: ""
    return if (n == 0) base else context.getString(R.string.nika_8533_apps_count, n) + ". " + base
  }

  /** Which apps are in the list. */
  protected open fun fits(): (String) -> Boolean = { true }

  override fun onClick() {
    val pm = context.packageManager
    val apps =
      try {
        val fits = fits()
        pm.getInstalledApplications(0)
          .filter { fits(it.packageName) && pm.getLaunchIntentForPackage(it.packageName) != null && it.packageName != context.packageName }
          .map { it.packageName to label(pm, it) }
          .sortedBy { it.second.lowercase() }
      } catch (e: RuntimeException) {
        emptyList()
      }
    val set = chosen()
    val checked = BooleanArray(apps.size) { apps[it].first in set }
    AlertDialog.Builder(context)
      .setTitle(title)
      .setMultiChoiceItems(apps.map { it.second }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
      .setPositiveButton(android.R.string.ok) { _, _ ->
        val out = HashSet<String>()
        for (i in apps.indices) if (checked[i]) out.add(apps[i].first)
        prefs().edit().putStringSet(key, out).apply()
        notifyChanged()
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun label(pm: PackageManager, a: ApplicationInfo): String =
    try {
      a.loadLabel(pm).toString()
    } catch (e: RuntimeException) {
      a.packageName
    }
}
