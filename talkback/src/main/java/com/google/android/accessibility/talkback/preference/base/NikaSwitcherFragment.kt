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
import android.os.Bundle
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.SwitchPreferenceCompat
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.nikafocus.NikaSwitcher

/** Nika 863: the page "Switcher of screen readers": the keys, the own list and its order, the way back. */
class NikaSwitcherFragment : NikaKeysBaseFragment(R.xml.nika_list_preferences) {
  override val collapseSections: Boolean = false

  override fun getTitle(): CharSequence = getText(R.string.nika_863_name)

  override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
    super.onCreatePreferences(savedInstanceState, rootKey)
    rebuild()
  }

  override fun onResume() {
    super.onResume()
    rebuild()
  }

  private fun row(title: String, summary: String?, click: () -> Unit): Preference =
    Preference(requireContext()).apply {
      this.title = title
      if (summary != null) this.summary = summary
      isPersistent = false
      setOnPreferenceClickListener {
        click()
        true
      }
    }

  private fun rebuild() {
    val c = context ?: return
    val screen: PreferenceGroup = preferenceScreen ?: return
    screen.removeAll()
    if (NikaSwitcher.hasShortcut()) screen.addPreference(
      SwitchPreferenceCompat(c).apply {
        key = "nika_863_hold"
        isPersistent = false
        title = getString(R.string.nika_863_hold)
        summary = getString(R.string.nika_863_hold_s)
        isChecked = NikaSwitcher.hasKeys(c)
        setOnPreferenceChangeListener { _, v ->
          if (!NikaSwitcher.may(c)) {
            tell(R.string.nika_862_need_usb)
            return@setOnPreferenceChangeListener false
          }
          val ok = NikaSwitcher.setKeys(c, v as Boolean)
          if (!ok) tell(R.string.nika_863_keys_no)
          ok
        }
      }
    )
    screen.addPreference(row(getString(R.string.nika_863_key), getString(KEYS.first { it.first == NikaSwitcher.chooseKey(c) }.second)) { chooseKey() })
    val list = PreferenceCategory(c).apply { title = getString(R.string.nika_863_list) }
    screen.addPreference(list)
    val mine = NikaSwitcher.list(c)
    mine.forEachIndexed { i, r -> list.addPreference(row(getString(R.string.nika_863_row, i + 1, r.name), getString(R.string.nika_863_row_s)) { open(i) }) }
    val rest = NikaSwitcher.installed(c).filter { r -> mine.none { it.id == r.id } }
    if (rest.isNotEmpty()) {
      list.addPreference(
        row(getString(R.string.nika_863_add), getString(R.string.nika_863_add_s, rest.size)) {
          AlertDialog.Builder(activity)
            .setTitle(R.string.nika_863_add)
            .setItems(rest.map { it.name }.toTypedArray()) { _, i -> save(mine + rest[i]) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        }
      )
    }
    if (NikaSwitcher.hasShortcut()) list.addPreference(
      SwitchPreferenceCompat(c).apply {
        key = NikaSwitcher.PREF_OFF_ITEM
        isPersistent = false
        title = getString(R.string.nika_863_off_item)
        summary = getString(R.string.nika_863_off_item_s)
        isChecked = NikaSwitcher.offItem(c)
        setOnPreferenceChangeListener { _, v ->
          NikaSwitcher.prefs(c).edit().putBoolean(NikaSwitcher.PREF_OFF_ITEM, v as Boolean).apply()
          true
        }
      }
    )
    screen.addPreference(row(getString(R.string.nika_863_after), afterText(NikaSwitcher.backAfter(c))) { chooseAfter() })
    screen.addPreference(
      row(getString(R.string.nika_863_try), getString(R.string.nika_863_try_s)) {
        if (!NikaSwitcher.may(c)) tell(R.string.nika_862_need_usb)
        else NikaSwitcher.open(c) { tell(R.string.nika_863_not_started) }
      }
    )
  }

  private fun tell(text: Int) {
    context?.let { Toast.makeText(it, text, Toast.LENGTH_LONG).show() }
  }

  private fun afterText(s: Int) = if (s == 0) getString(R.string.nika_863_after_never) else getString(R.string.nika_861_seconds, s)

  private fun save(list: List<NikaSwitcher.Reader>) {
    NikaSwitcher.save(requireContext(), list.map { it.id })
    rebuild()
  }

  private fun open(i: Int) {
    val list = NikaSwitcher.list(requireContext())
    val r = list.getOrNull(i) ?: return
    val acts = ArrayList<Pair<Int, () -> Unit>>()
    fun to(at: Int) = save((list - r).toMutableList().apply { add(at, r) })
    if (i > 0) acts.add(R.string.nika_863_up to { to(i - 1) })
    if (i < list.size - 1) acts.add(R.string.nika_863_down to { to(i + 1) })
    if (i > 1) acts.add(R.string.nika_863_first to { to(0) })
    // One must stay: an empty list would mean all of them.
    if (list.size > 1) acts.add(R.string.nika_863_remove to { save(list - r) })
    if (acts.isEmpty()) return tell(R.string.nika_863_only)
    AlertDialog.Builder(activity)
      .setTitle(r.name)
      .setItems(acts.map { getString(it.first) }.toTypedArray()) { _, k -> acts[k].second() }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun chooseKey() {
    val c = requireContext()
    AlertDialog.Builder(activity)
      .setTitle(R.string.nika_863_key)
      .setSingleChoiceItems(KEYS.map { getString(it.second) }.toTypedArray(), KEYS.indexOfFirst { it.first == NikaSwitcher.chooseKey(c) }) { d, i ->
        NikaSwitcher.prefs(c).edit().putString(NikaSwitcher.PREF_KEY, KEYS[i].first).apply()
        d.dismiss()
        rebuild()
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun chooseAfter() {
    val c = requireContext()
    val values = listOf(10, 15, 30, 60, 0)
    AlertDialog.Builder(activity)
      .setTitle(R.string.nika_863_after)
      .setSingleChoiceItems(values.map { afterText(it) }.toTypedArray(), values.indexOf(NikaSwitcher.backAfter(c))) { d, i ->
        NikaSwitcher.prefs(c).edit().putString(NikaSwitcher.PREF_BACK, values[i].toString()).apply()
        d.dismiss()
        rebuild()
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private companion object {
    val KEYS = listOf("down" to R.string.nika_863_key_down, "up" to R.string.nika_863_key_up, "any" to R.string.nika_863_key_any)
  }
}
