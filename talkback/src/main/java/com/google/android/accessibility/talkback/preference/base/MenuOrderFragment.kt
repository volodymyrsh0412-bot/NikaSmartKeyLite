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

package com.google.android.accessibility.talkback.preference.base

import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import androidx.core.view.ViewCompat
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceViewHolder
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.contextmenu.NikaMenuOrder

/**
 * Nika: order of the items of the Nika menu. The list holds only the items that are in the menu, in their order. Nika 848:
 * a deleted item loses its check mark in the settings of the menu, and the check box there brings it back.
 */
class MenuOrderFragment : NikaKeysBaseFragment(R.xml.menu_order_preferences) {
  override val collapseSections: Boolean = false

  override fun getTitle(): CharSequence = getText(R.string.nika_mo_title)

  override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
    super.onCreatePreferences(savedInstanceState, rootKey)
    rebuild()
  }

  private fun rebuild() {
    val ctx = context ?: return
    // An empty group from the XML is removed by the settings filter, so the rows go on the screen itself.
    val group: PreferenceGroup = preferenceScreen ?: return
    group.removeAll()
    val list = NikaMenuOrder.listForScreen(ctx)
    val order = list.map { it.first }
    if (order.isEmpty()) {
      val empty = Preference(ctx)
      empty.title = getString(R.string.nika_mo_empty)
      empty.isSelectable = false
      empty.isPersistent = false
      group.addPreference(empty)
    }
    for ((i, entry) in list.withIndex()) {
      val key = entry.first
      val p = MovePreference(ctx)
      p.title = entry.second
      p.isPersistent = false
      p.up = if (i > 0) ({ move(key, -1) }) else null
      p.down = if (i < order.size - 1) ({ move(key, 1) }) else null
      p.remove = { delete(key) }
      p.top = if (i > 0) ({ moveTo(key, 0) }) else null
      p.bottom = if (i < order.size - 1) ({ moveTo(key, order.size - 1) }) else null
      p.before = if (order.size > 2) ({ chooseBefore(key) }) else null
      p.setOnPreferenceClickListener {
        showMenu(entry.second, key, i, order.size)
        true
      }
      group.addPreference(p)
    }
  }

  private fun delete(key: String) {
    val ctx = context ?: return
    NikaMenuOrder.remove(ctx, key)
    rebuild()
  }

  private fun showMenu(title: String, key: String, index: Int, size: Int) {
    val act = activity ?: return
    val labels = ArrayList<String>()
    val actions = ArrayList<() -> Unit>()
    if (index > 0) {
      labels.add(getString(R.string.nika_mo_up)); actions.add { move(key, -1) }
    }
    if (index < size - 1) {
      labels.add(getString(R.string.nika_mo_down)); actions.add { move(key, 1) }
    }
    if (index > 0) {
      labels.add(getString(R.string.nika_mo_top)); actions.add { moveTo(key, 0) }
    }
    if (index < size - 1) {
      labels.add(getString(R.string.nika_mo_bottom)); actions.add { moveTo(key, size - 1) }
    }
    if (size > 2) {
      labels.add(getString(R.string.nika_mo_before)); actions.add { chooseBefore(key) }
    }
    labels.add(getString(R.string.nika_mo_delete))
    actions.add { delete(key) }
    AlertDialog.Builder(act)
      .setTitle(title)
      .setItems(labels.toTypedArray()) { _, which -> actions[which]() }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  /** Moves the item inside the list that the person sees. */
  private fun change(key: String, place: (MutableList<String>, Int) -> Int) {
    val ctx = context ?: return
    val keys = NikaMenuOrder.listForScreen(ctx).map { it.first }.toMutableList()
    val i = keys.indexOf(key)
    if (i < 0) return
    keys.removeAt(i)
    val to = place(keys, i)
    if (to < 0 || to > keys.size) return
    keys.add(to, key)
    NikaMenuOrder.arrange(ctx, keys)
    rebuild()
  }

  private fun move(key: String, delta: Int) = change(key) { _, i -> i + delta }

  /** Version 150: moves the item to the place [to] (0 is the beginning) of the list. */
  private fun moveTo(key: String, to: Int) = change(key) { keys, _ -> to.coerceIn(0, keys.size) }

  /** Version 150: "Move before...": the list of the other items; the item goes before the chosen one. */
  private fun chooseBefore(key: String) {
    val act = activity ?: return
    val list = NikaMenuOrder.listForScreen(act).filter { it.first != key }
    if (list.isEmpty()) return
    AlertDialog.Builder(act)
      .setTitle(R.string.nika_mo_before_title)
      .setItems(list.map { it.second }.toTypedArray()) { _, which ->
        val before = list[which].first
        change(key) { keys, _ -> keys.indexOf(before).let { if (it < 0) keys.size else it } }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  /** A row of the menu with the accessibility actions "move up", "move down" and "delete". */
  class MovePreference(context: android.content.Context) : Preference(context) {
    var up: (() -> Unit)? = null
    var down: (() -> Unit)? = null
    var remove: (() -> Unit)? = null
    var top: (() -> Unit)? = null
    var bottom: (() -> Unit)? = null
    var before: (() -> Unit)? = null

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
      super.onBindViewHolder(holder)
      val v: View = holder.itemView
      top?.let { f ->
        ViewCompat.addAccessibilityAction(v, context.getString(R.string.nika_mo_top)) { _, _ -> f(); true }
      }
      bottom?.let { f ->
        ViewCompat.addAccessibilityAction(v, context.getString(R.string.nika_mo_bottom)) { _, _ -> f(); true }
      }
      before?.let { f ->
        ViewCompat.addAccessibilityAction(v, context.getString(R.string.nika_mo_before)) { _, _ -> f(); true }
      }
      up?.let { f ->
        ViewCompat.addAccessibilityAction(v, context.getString(R.string.nika_mo_up)) { _, _ -> f(); true }
      }
      down?.let { f ->
        ViewCompat.addAccessibilityAction(v, context.getString(R.string.nika_mo_down)) { _, _ -> f(); true }
      }
      remove?.let { f ->
        ViewCompat.addAccessibilityAction(v, context.getString(R.string.nika_mo_delete)) { _, _ -> f(); true }
      }
    }
  }
}
