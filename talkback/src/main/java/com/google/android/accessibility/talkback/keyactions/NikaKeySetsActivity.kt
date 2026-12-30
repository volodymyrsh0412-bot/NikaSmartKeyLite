/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.keyactions

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.KeyEvent
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.preference.base.GestureListPreference
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * SmartKey 127 and Lite 44: the settings of the sets of the keys. One list, worked from the keys: the switch key, the key of
 * the usual set, the way back to the usual set, the sets themselves, a new set and a ready set. Everything else opens in
 * small windows with lists, so no touch is needed.
 */
class NikaKeySetsActivity : Activity() {

  companion object {
    @JvmStatic
    fun open(c: Context) {
      try {
        c.startActivity(Intent(c, NikaKeySetsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      } catch (e: RuntimeException) {
        // the settings stay where they were
      }
    }

    /** A short line for the row in the settings of the keys. */
    @JvmStatic
    fun summary(c: Context): String {
      val sw = NikaKeySets.switchKey(c)
      if (sw == 0) return c.getString(R.string.nika_ks_off)
      return c.getString(R.string.nika_ks_on, NikaKeyBusy.nameOf(c, sw), NikaKeySets.load(c).size)
    }
  }

  private lateinit var list: ListView
  private val rows = ArrayList<Row>()
  private var labels: Map<String, String>? = null

  private class Row(val text: String, val run: () -> Unit) {
    override fun toString(): String = text
  }

  private fun prefs() = SharedPreferencesUtils.getSharedPreferences(this)

  private fun keyName(code: Int): String = if (code == 0) getString(R.string.nika_ks_key_none) else NikaKeyBusy.nameOf(this, code)

  override fun onCreate(saved: Bundle?) {
    super.onCreate(saved)
    title = getString(R.string.nika_ks_title)
    val box = LinearLayout(this)
    box.orientation = LinearLayout.VERTICAL
    val pad = (12 * resources.displayMetrics.density).toInt()
    box.setPadding(pad, pad, pad, pad)
    val about = TextView(this)
    about.text = getString(R.string.nika_ks_about)
    about.isFocusable = true
    about.setPadding(0, 0, 0, pad)
    box.addView(about)
    list = ListView(this)
    list.isFocusable = true
    list.setOnItemClickListener { _, _, position, _ -> rows.getOrNull(position)?.run?.invoke() }
    box.addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    setContentView(box)
    fill()
  }

  override fun onDestroy() {
    NikaKeyActions.capturing = false
    super.onDestroy()
  }

  private fun fill() {
    val keep = list.selectedItemPosition
    rows.clear()
    val sw = NikaKeySets.switchKey(this)
    rows.add(Row(getString(R.string.nika_ks_row_switch, if (sw == 0) getString(R.string.nika_ks_switch_none) else keyName(sw))) { chooseSwitch() })
    if (sw != 0) {
      rows.add(Row(getString(R.string.nika_ks_row_normal, keyName(NikaKeySets.normalKey(this)))) { chooseNormal() })
      rows.add(Row(getString(R.string.nika_ks_row_back, backName(NikaKeySets.back(this)))) { chooseBack() })
    }
    for (s in NikaKeySets.load(this)) {
      rows.add(Row(getString(R.string.nika_ks_row_set, s.name, keyName(s.key))) { setMenu(s.id) })
    }
    rows.add(Row(getString(R.string.nika_ks_add)) { addSet() })
    rows.add(Row(getString(R.string.nika_ks_add_ready)) { addReady() })
    list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, rows)
    if (keep in rows.indices) list.setSelection(keep)
  }

  private fun backName(v: String): String =
    getString(
      when (v) {
        "30" -> R.string.nika_ks_back_30
        "120" -> R.string.nika_ks_back_120
        else -> R.string.nika_ks_back_never
      }
    )

  private fun tell(text: String) {
    Toast.makeText(this, text, Toast.LENGTH_LONG).show()
  }

  // ------------------------------------------------------------------ catching a key

  /** A window that waits for a key. Every key that Nika sees can be chosen; "Back" closes the window. */
  private fun capture(title: String, clear: (() -> Unit)?, got: (Int) -> Unit) {
    NikaKeyActions.capturing = true
    val b =
      AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(R.string.nika_ks_capture)
        .setNegativeButton(android.R.string.cancel, null)
    if (clear != null) b.setNeutralButton(R.string.nika_ks_clear) { _, _ -> clear() }
    b.setOnKeyListener { dialog, keyCode, event ->
      if (
        event.action == KeyEvent.ACTION_DOWN &&
          event.repeatCount == 0 &&
          keyCode != KeyEvent.KEYCODE_BACK &&
          keyCode != KeyEvent.KEYCODE_HOME &&
          keyCode != KeyEvent.KEYCODE_POWER &&
          keyCode != KeyEvent.KEYCODE_UNKNOWN &&
          !KeyEvent.isModifierKey(keyCode)
      ) {
        dialog.dismiss()
        got(keyCode)
        true
      } else {
        false
      }
    }
    b.setOnDismissListener { NikaKeyActions.capturing = false }
    b.create().show()
  }

  /** Why a key cannot be the key of a set or of the usual set, or null. */
  private fun usedBy(code: Int, exceptSet: String?): String? {
    if (code == NikaKeySets.switchKey(this)) return getString(R.string.nika_ks_used_switch)
    if (exceptSet != "normal" && code == NikaKeySets.normalKey(this)) return getString(R.string.nika_ks_used_normal)
    NikaKeySets.load(this).firstOrNull { it.key == code && it.id != exceptSet }?.let { return getString(R.string.nika_ks_used_set, it.name) }
    return null
  }

  // ------------------------------------------------------------------ the switch key

  private fun chooseSwitch() {
    capture(getString(R.string.nika_ks_switch_title), { saveSwitch(0) }) { code ->
      val other = NikaKeySets.load(this).firstOrNull { it.key == code }
      when {
        code == NikaKeySets.normalKey(this) -> tell(getString(R.string.nika_ks_used_normal))
        other != null -> tell(getString(R.string.nika_ks_used_set, other.name))
        else -> warnSwitch(code)
      }
    }
  }

  /** Before the key becomes the switch: what its hold and its press do now, as the check of the busy keys says it. */
  private fun warnSwitch(code: Int) {
    val notes = ArrayList<String>()
    val slot = NikaKeySets.slotOfCode(this, code)
    if (slot != null) {
      val hold = prefs().getString(NikaKeyActions.actionKey(slot, "hold"), null)
      if (hold != null && hold != NikaKeyActions.UNASSIGNED) notes.add(getString(R.string.nika_ks_warn_hold, label(hold)))
      NikaKeyBusy.shortNote(this, NikaKeyActions.actionKey(slot, "hold"))?.let { notes.add(it) }
      val tap = prefs().getString(NikaKeyActions.actionKey(slot, "tap1"), null)
      if (tap == null || tap == NikaKeyActions.UNASSIGNED) notes.add(getString(R.string.nika_ks_warn_tap))
    } else {
      notes.add(getString(R.string.nika_ks_warn_tap))
    }
    if (notes.isEmpty()) {
      saveSwitch(code)
      return
    }
    AlertDialog.Builder(this)
      .setTitle(getString(R.string.nika_ks_warn_title, keyName(code)))
      .setMessage(notes.joinToString("\n"))
      .setPositiveButton(R.string.nika_ks_warn_yes) { _, _ -> saveSwitch(code) }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun saveSwitch(code: Int) {
    prefs().edit().putInt(NikaKeySets.PREF_SWITCH, code).apply()
    tell(if (code == 0) getString(R.string.nika_ks_switch_none) else getString(R.string.nika_ks_switch_set, keyName(code)))
    fill()
  }

  // ------------------------------------------------------------------ the usual set and the way back

  private fun chooseNormal() {
    capture(getString(R.string.nika_ks_normal_title), null) { code ->
      val why = usedBy(code, "normal")
      if (why != null) {
        tell(why)
        return@capture
      }
      prefs().edit().putInt(NikaKeySets.PREF_NORMAL_KEY, code).apply()
      fill()
    }
  }

  private fun chooseBack() {
    val values = arrayOf("0", "30", "120")
    val names = values.map { backName(it) }.toTypedArray()
    AlertDialog.Builder(this)
      .setTitle(R.string.nika_ks_back_title)
      .setSingleChoiceItems(names, values.indexOf(NikaKeySets.back(this)).coerceAtLeast(0)) { d, which ->
        prefs().edit().putString(NikaKeySets.PREF_BACK, values[which]).apply()
        d.dismiss()
        fill()
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  // ------------------------------------------------------------------ a set

  private fun addSet() {
    askName(getString(R.string.nika_ks_new_name), "") { name ->
      val all = NikaKeySets.load(this)
      val set = NikaKeySets.KSet(NikaKeySets.newId(all), name, 0)
      all.add(set)
      NikaKeySets.save(this, all)
      fill()
      chooseSetKey(set.id)
    }
  }

  private fun addReady() {
    val ex = NikaKeySets.examples(this)
    val names = ex.map { getString(it.nameRes) }.toTypedArray()
    AlertDialog.Builder(this)
      .setTitle(R.string.nika_ks_add_ready)
      .setItems(names) { _, which ->
        val known = GestureListPreference.nikaActionGroups(this).map { it[1] }.toSet()
        val set = NikaKeySets.addExample(this, ex[which], known)
        fill()
        if (set.key == 0) {
          tell(getString(R.string.nika_ks_ready_key, set.name))
          chooseSetKey(set.id)
        } else {
          tell(getString(R.string.nika_ks_ready_added, set.name, keyName(set.key)))
        }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun setMenu(id: String) {
    val set = NikaKeySets.load(this).firstOrNull { it.id == id } ?: return
    val items =
      arrayOf(
        getString(R.string.nika_ks_menu_actions),
        getString(R.string.nika_ks_menu_key),
        getString(R.string.nika_ks_menu_rename),
        getString(R.string.nika_ks_menu_delete),
      )
    AlertDialog.Builder(this)
      .setTitle(set.name)
      .setItems(items) { _, which ->
        when (which) {
          0 -> keysOf(id)
          1 -> chooseSetKey(id)
          2 ->
            askName(getString(R.string.nika_ks_menu_rename), set.name) { name ->
              val all = NikaKeySets.load(this)
              all.firstOrNull { it.id == id }?.name = name
              NikaKeySets.save(this, all)
              fill()
            }
          else ->
            AlertDialog.Builder(this)
              .setTitle(getString(R.string.nika_ks_delete_q, set.name))
              .setPositiveButton(R.string.nika_ks_menu_delete) { _, _ ->
                NikaKeySets.delete(this, id)
                fill()
              }
              .setNegativeButton(android.R.string.cancel, null)
              .show()
        }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun chooseSetKey(id: String) {
    val set = NikaKeySets.load(this).firstOrNull { it.id == id } ?: return
    capture(getString(R.string.nika_ks_set_key_title, set.name), null) { code ->
      val why = usedBy(code, id)
      if (why != null) {
        tell(why)
        return@capture
      }
      val all = NikaKeySets.load(this)
      all.firstOrNull { it.id == id }?.key = code
      NikaKeySets.save(this, all)
      fill()
    }
  }

  private fun askName(title: String, now: String, done: (String) -> Unit) {
    val edit = EditText(this)
    edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    edit.setText(now)
    edit.setSelection(edit.text.length)
    AlertDialog.Builder(this)
      .setTitle(title)
      .setView(edit)
      .setPositiveButton(android.R.string.ok) { _, _ ->
        val name = edit.text.toString().replace('|', ' ').replace('\n', ' ').trim()
        if (name.isEmpty()) tell(getString(R.string.nika_ks_name_empty)) else done(name)
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  // ------------------------------------------------------------------ the actions of the keys of a set

  private fun label(value: String): String {
    val map = labels ?: GestureListPreference.nikaActionGroups(this).associate { it[1] to it[2] }.also { labels = it }
    return map[value] ?: value
  }

  private fun slotName(slot: String): String {
    val res = resources.getIdentifier("nika_key_$slot", "string", packageName)
    return if (res != 0) getString(res) else slot
  }

  private fun typeName(type: String): String =
    getString(
      when (type) {
        "hold" -> R.string.nika_press_hold
        "tap2" -> R.string.nika_press_tap2
        "tap3" -> R.string.nika_press_tap3
        else -> R.string.nika_press_tap1
      }
    )

  /** The keys of the set: each with the actions it has in the set, or "as in the usual set". */
  private fun keysOf(id: String) {
    val set = NikaKeySets.load(this).firstOrNull { it.id == id } ?: return
    val slots = NikaKeySets.SLOTS.filter { !it.startsWith("c") || prefs().getInt(NikaKeyActions.customCodeKey(it.substring(1).toInt()), 0) != 0 }
    val names =
      slots
        .map { slot ->
          val own = NikaKeySets.TYPES.filter { NikaKeySets.action(this, id, slot, it) != NikaKeyActions.UNASSIGNED }
          if (own.isEmpty()) getString(R.string.nika_ks_key_usual, slotName(slot))
          else slotName(slot) + ". " + own.joinToString(". ") { typeName(it) + ": " + label(NikaKeySets.action(this, id, slot, it)) }
        }
        .toTypedArray()
    AlertDialog.Builder(this)
      .setTitle(getString(R.string.nika_ks_keys_title, set.name))
      .setItems(names) { _, which -> typesOf(id, slots[which]) }
      .setNegativeButton(R.string.nika_ks_done, null)
      .show()
  }

  private fun typesOf(id: String, slot: String) {
    val names =
      NikaKeySets.TYPES.map { t ->
          val a = NikaKeySets.action(this, id, slot, t)
          typeName(t) + ": " + (if (a == NikaKeyActions.UNASSIGNED) getString(R.string.nika_ks_as_usual) else label(a))
        }
        .toTypedArray()
    AlertDialog.Builder(this)
      .setTitle(slotName(slot))
      .setItems(names) { _, which -> pickGroup(id, slot, NikaKeySets.TYPES[which]) }
      .setNegativeButton(R.string.nika_ks_done) { _, _ -> keysOf(id) }
      .show()
  }

  /** First the group of the actions, then the action; the first line gives the key back to the usual set. */
  private fun pickGroup(id: String, slot: String, type: String) {
    val all = GestureListPreference.nikaActionGroups(this)
    val order = LinkedHashMap<String, MutableList<Array<String>>>()
    for (g in all) order.getOrPut(if (g[0].isEmpty()) getString(R.string.nika_ks_other) else g[0]) { ArrayList() }.add(g)
    val groups = order.keys.toList()
    val names = (listOf(getString(R.string.nika_ks_as_usual)) + groups).toTypedArray()
    AlertDialog.Builder(this)
      .setTitle(slotName(slot) + ", " + typeName(type))
      .setItems(names) { _, which ->
        if (which == 0) {
          prefs().edit().remove(NikaKeySets.actionKey(id, slot, type)).apply()
          typesOf(id, slot)
          return@setItems
        }
        val items = order[groups[which - 1]] ?: return@setItems
        AlertDialog.Builder(this)
          .setTitle(groups[which - 1])
          .setItems(items.map { it[2] }.toTypedArray()) { _, i ->
            prefs().edit().putString(NikaKeySets.actionKey(id, slot, type), items[i][1]).apply()
            typesOf(id, slot)
          }
          .setNegativeButton(android.R.string.cancel) { _, _ -> pickGroup(id, slot, type) }
          .show()
      }
      .setNegativeButton(android.R.string.cancel) { _, _ -> typesOf(id, slot) }
      .show()
  }
}
