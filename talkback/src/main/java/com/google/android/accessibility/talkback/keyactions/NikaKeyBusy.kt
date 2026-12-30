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
package com.google.android.accessibility.talkback.keyactions

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.preference.PreferenceManager
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import androidx.annotation.StringRes
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * SmartKey 125: before an action is put on a key, Nika says what the key already does: while text is typed, during a call,
 * the action that is there now and the pair of keys it is in. Nothing is forbidden, it is only said. And "Check a key":
 * the person presses and holds a key, Nika says whether the press and the hold reach it.
 */
object NikaKeyBusy {
  private const val NONE = "UNASSIGNED"
  private val TYPES = listOf("tap1", "hold", "tap2", "tap3")

  // The same pairs as in NikaKeyActions (the pairs of the keys pressed together).
  private val PAIRS =
    listOf(
      "up_down", "left_right", "up_left", "up_right", "down_left", "down_right",
      "up_d1", "up_d2", "down_d1", "down_d2", "left_d1", "left_d2", "right_d1", "right_d2",
      "d1_d2", "d2_d3", "d1_d3", "d4_d5", "d5_d6", "d4_d6", "d7_d8", "d8_d9", "d7_d9",
    )

  /** The key and the kind of the press of a row "nika_key_<key>_<press>", or null. */
  @JvmStatic
  fun parse(prefKey: String?): Pair<String, String>? {
    if (prefKey == null || !prefKey.startsWith("nika_key_")) return null
    val rest = prefKey.removePrefix("nika_key_")
    val type = TYPES.firstOrNull { rest.endsWith("_$it") } ?: return null
    val slot = rest.removeSuffix("_$type")
    if (slot.isEmpty()) return null
    return Pair(slot, type)
  }

  // ------------------------------------------------------------------ what the key does now

  @StringRes
  private fun typingWhat(slot: String, type: String): Int =
    when (slot) {
      "d0" -> R.string.nika_kbz_w_space
      "d1" -> R.string.nika_kbz_w_signs
      "d2", "d3", "d4", "d5", "d6", "d7", "d8", "d9" -> R.string.nika_kbz_w_letters
      "star" -> if (type == "hold") R.string.nika_kbz_w_newline else R.string.nika_kbz_w_lang
      "pound" ->
        when (type) {
          "hold" -> R.string.nika_kbz_w_clear
          "tap2" -> R.string.nika_kbz_w_case
          else -> R.string.nika_kbz_w_del
        }
      "up", "down", "left", "right" -> R.string.nika_kbz_w_cursor
      else -> 0
    }

  private fun isDialKey(slot: String) = slot == "star" || slot == "pound" || (slot.length == 2 && slot[0] == 'd' && slot[1].isDigit())

  private fun action(c: Context, key: String): String {
    val first = SharedPreferencesUtils.getSharedPreferences(c).getString(key, null)
    if (first != null && first != NONE) return first
    @Suppress("DEPRECATION")
    val second =
      try {
        PreferenceManager.getDefaultSharedPreferences(c).getString(key, null)
      } catch (e: RuntimeException) {
        null
      }
    return if (second != null && second != NONE) second else NONE
  }

  /** The first pair with an action that this key is in. */
  private fun pairOf(c: Context, slot: String): String? {
    if (slot.startsWith("k_")) return null
    for (p in PAIRS) {
      val keys = p.split('_')
      if (slot !in keys) continue
      if (TYPES.any { action(c, NikaKeyActions.actionKey("k_$p", it)) != NONE }) return p
    }
    return null
  }

  @StringRes
  private fun pairName(p: String): Int =
    when (p) {
      "up_down" -> R.string.nika_combo_up_down
      "left_right" -> R.string.nika_combo_left_right
      "up_left" -> R.string.nika_combo_up_left
      "up_right" -> R.string.nika_combo_up_right
      "down_left" -> R.string.nika_combo_down_left
      "down_right" -> R.string.nika_combo_down_right
      "up_d1" -> R.string.nika_combo_up_d1
      "up_d2" -> R.string.nika_combo_up_d2
      "down_d1" -> R.string.nika_combo_down_d1
      "down_d2" -> R.string.nika_combo_down_d2
      "left_d1" -> R.string.nika_combo_left_d1
      "left_d2" -> R.string.nika_combo_left_d2
      "right_d1" -> R.string.nika_combo_right_d1
      "right_d2" -> R.string.nika_combo_right_d2
      "d1_d2" -> R.string.nika_combo_d1_d2
      "d2_d3" -> R.string.nika_combo_d2_d3
      "d1_d3" -> R.string.nika_combo_d1_d3
      "d4_d5" -> R.string.nika_combo_d4_d5
      "d5_d6" -> R.string.nika_combo_d5_d6
      "d4_d6" -> R.string.nika_combo_d4_d6
      "d7_d8" -> R.string.nika_combo_d7_d8
      "d8_d9" -> R.string.nika_combo_d8_d9
      else -> R.string.nika_combo_d7_d9
    }

  /** The full sentences for the window before the choice. */
  private fun notes(c: Context, slot: String, type: String): List<String> {
    val out = ArrayList<String>()
    val what = typingWhat(slot, type)
    if (what != 0) out.add(c.getString(R.string.nika_kbz_t9, c.getString(what)))
    // SmartKey 127: the hold of the switch of the sets of the keys.
    if (type == "hold" && NikaKeySets.slotOfCode(c, NikaKeySets.switchKey(c)) == slot) out.add(c.getString(R.string.nika_ks_busy_switch))
    if (isDialKey(slot) && type != "hold") out.add(c.getString(R.string.nika_kbz_call))
    pairOf(c, slot)?.let { out.add(c.getString(R.string.nika_kbz_pair, c.getString(pairName(it)))) }
    return out
  }

  /** The same, short, for the line under the row. Null: the key is free. */
  @JvmStatic
  fun shortNote(c: Context, prefKey: String?): String? {
    val (slot, type) = parse(prefKey) ?: return null
    return try {
      val out = ArrayList<String>()
      val what = typingWhat(slot, type)
      if (what != 0) out.add(c.getString(R.string.nika_kbz_s_t9, c.getString(what)))
      if (type == "hold" && NikaKeySets.slotOfCode(c, NikaKeySets.switchKey(c)) == slot) out.add(c.getString(R.string.nika_ks_s_busy_switch))
      if (isDialKey(slot) && type != "hold") out.add(c.getString(R.string.nika_kbz_s_call))
      pairOf(c, slot)?.let { out.add(c.getString(R.string.nika_kbz_s_pair, c.getString(pairName(it)))) }
      if (out.isEmpty()) null else out.joinToString(". ")
    } catch (e: RuntimeException) {
      null
    }
  }

  /**
   * Before the list of the actions opens: what the key already does. [current] is the text of the action that is on it now,
   * or null when there is none. [open] opens the list.
   */
  @JvmStatic
  fun beforePick(activity: Activity, prefKey: String?, keyTitle: CharSequence?, pressTitle: CharSequence?, current: String?, open: Runnable) {
    val parsed = parse(prefKey)
    val list = if (parsed == null) ArrayList() else ArrayList(notes(activity, parsed.first, parsed.second))
    val has = current != null
    if (list.isEmpty() && !has) {
      open.run()
      return
    }
    if (has) list.add(activity.getString(R.string.nika_kbz_now, current))
    val title = listOfNotNull(keyTitle?.toString()?.takeIf { it.isNotBlank() }, pressTitle?.toString()?.takeIf { it.isNotBlank() }).joinToString(", ")
    try {
      AlertDialog.Builder(activity)
        .setTitle(title.ifEmpty { activity.getString(R.string.nika_kbz_title) })
        .setMessage(list.joinToString("\n"))
        .setPositiveButton(if (has) R.string.nika_kbz_replace else R.string.nika_kbz_next) { _, _ -> open.run() }
        .setNegativeButton(R.string.nika_kbz_cancel, null)
        .show()
    } catch (e: RuntimeException) {
      open.run()
    }
  }

  // ------------------------------------------------------------------ "Check a key"

  @Volatile private var testing: Tester? = null

  private class Tester(val activity: Activity, val holdMs: Long) {
    var view: TextView? = null
    var dialog: AlertDialog? = null
    var downCode = 0
    var downAt = 0L
    var repeated = false
    var lastEvent = ""
    val shortPresses = HashMap<Int, Int>()
    val main = Handler(Looper.getMainLooper())
    val silence = Runnable { say(activity.getString(R.string.nika_kt_none)) }

    fun say(text: String) {
      val v = view ?: return
      v.text = text
      v.announceForAccessibility(text)
    }

    /** One event of a key; from the screen reader or from the window, never twice. */
    fun key(event: KeyEvent) {
      val id = "" + event.keyCode + "/" + event.downTime + "/" + event.action + "/" + event.repeatCount
      if (id == lastEvent) return
      lastEvent = id
      // A key came: the words "the phone takes the key" are not said any more.
      main.removeCallbacks(silence)
      if (event.action == KeyEvent.ACTION_DOWN) {
        if (event.repeatCount == 0) {
          downCode = event.keyCode
          downAt = event.downTime
          repeated = false
        } else if (event.keyCode == downCode) {
          repeated = true
        }
        return
      }
      if (event.action != KeyEvent.ACTION_UP) return
      val name = nameOf(activity, event.keyCode)
      val long = repeated || (event.keyCode == downCode && event.eventTime - downAt >= holdMs) || event.isLongPress
      downCode = 0
      NikaDiag.log("key", "check: " + KeyEvent.keyCodeToString(event.keyCode) + (if (long) " held" else " pressed"))
      if (long) {
        shortPresses.remove(event.keyCode)
        say(activity.getString(R.string.nika_kt_hold, name))
        return
      }
      val n = (shortPresses[event.keyCode] ?: 0) + 1
      shortPresses[event.keyCode] = n
      say(activity.getString(if (n >= 2) R.string.nika_kt_hold_lost else R.string.nika_kt_press, name))
    }
  }

  /** The screen reader gives the keys here while the check is open. True: the key is used by the check. */
  @JvmStatic
  fun serviceKey(event: KeyEvent): Boolean {
    val t = testing ?: return false
    if (event.keyCode == KeyEvent.KEYCODE_BACK) return false
    val copy = KeyEvent(event)
    t.main.post { t.key(copy) }
    return true
  }

  @JvmStatic
  fun test(activity: Activity) {
    val prefs: SharedPreferences = SharedPreferencesUtils.getSharedPreferences(activity)
    val hold = prefs.getString(NikaKeyActions.PREF_HOLD_MS, "500")?.toLongOrNull() ?: 500L
    val t = Tester(activity, hold)
    val text = TextView(activity)
    val pad = (16 * activity.resources.displayMetrics.density).toInt()
    text.setPadding(pad, pad, pad, pad)
    text.textSize = 18f
    text.text = activity.getString(R.string.nika_kt_start)
    text.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_NONE
    t.view = text
    val d =
      AlertDialog.Builder(activity)
        .setTitle(R.string.nika_kt_title)
        .setView(text)
        .setNegativeButton(R.string.nika_pl_close, null)
        .setOnKeyListener { _, _, event ->
          if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            false
          } else {
            t.key(event)
            true
          }
        }
        .setOnDismissListener {
          testing = null
          NikaKeyActions.capturing = false
          t.main.removeCallbacks(t.silence)
        }
        .create()
    t.dialog = d
    testing = t
    NikaKeyActions.capturing = true
    d.show()
    t.main.postDelayed(t.silence, 15_000L)
  }

  /** The name of a key as the settings call it. */
  @JvmStatic
  fun nameOf(c: Context, code: Int): String {
    for (n in 1..4) {
      if (SharedPreferencesUtils.getSharedPreferences(c).getInt(NikaKeyActions.customCodeKey(n), 0) == code) {
        return c.getString(
          when (n) {
            1 -> R.string.nika_key_c1
            2 -> R.string.nika_key_c2
            3 -> R.string.nika_key_c3
            else -> R.string.nika_key_c4
          }
        )
      }
    }
    val res =
      when (code) {
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> R.string.nika_key_d0
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> R.string.nika_key_d1
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> R.string.nika_key_d2
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> R.string.nika_key_d3
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> R.string.nika_key_d4
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> R.string.nika_key_d5
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> R.string.nika_key_d6
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> R.string.nika_key_d7
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> R.string.nika_key_d8
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> R.string.nika_key_d9
        KeyEvent.KEYCODE_STAR, KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> R.string.nika_key_star
        KeyEvent.KEYCODE_POUND -> R.string.nika_key_pound
        KeyEvent.KEYCODE_DPAD_UP -> R.string.nika_key_up
        KeyEvent.KEYCODE_DPAD_DOWN -> R.string.nika_key_down
        KeyEvent.KEYCODE_DPAD_LEFT -> R.string.nika_key_left
        KeyEvent.KEYCODE_DPAD_RIGHT -> R.string.nika_key_right
        KeyEvent.KEYCODE_VOLUME_UP -> R.string.nika_key_vol_up
        KeyEvent.KEYCODE_VOLUME_DOWN -> R.string.nika_key_vol_down
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> R.string.nika_kt_center
        else -> 0
      }
    return if (res != 0) c.getString(res) else KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").replace('_', ' ').lowercase()
  }
}
