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

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * SmartKey 127 and Lite 44: "Key sets". The person holds the switch key and then presses another key: all the keys get the
 * actions of the set of that key. The second way works on every phone: hold the switch key, hear the signal, let it go and
 * press the second key within 3 seconds. A key that is empty in the set does what it does in the usual set. In a text
 * field, during a call and in the number field of the phone the keys work as always.
 *
 * Nothing here is on until the person picks the switch key. The sets are ordinary settings, so they are in the backup.
 */
object NikaKeySets {
  /** The hold of the switch key. Inner: not in the lists of the actions. */
  const val ARM = "nika_kset_arm"

  /** Actions for keys and gestures. Their values never change once released. */
  const val WHICH = "nika_kset_which"
  const val NEXT = "nika_kset_next"
  const val NORMAL = "nika_kset_normal"

  const val PREF_SWITCH = "nika_kset_switch"
  const val PREF_LIST = "nika_kset_list"
  const val PREF_NORMAL_KEY = "nika_kset_normal_key"
  const val PREF_BACK = "nika_kset_back"

  /** How long the second key is waited for after the switch key is let go. */
  private const val WINDOW_MS = 3000L

  val TYPES = arrayOf("tap1", "hold", "tap2", "tap3")

  /** The keys that a set has actions for, in the order of the settings. */
  val SLOTS =
    listOf(
      "d1", "d2", "d3", "d4", "d5", "d6", "d7", "d8", "d9", "d0", "star", "pound", "up", "down", "left", "right",
      "vol_up", "vol_down", "c1", "c2", "c3", "c4",
    )

  class KSet(val id: String, var name: String, var key: Int)

  private val handler by lazy { Handler(Looper.getMainLooper()) }

  /** The set that is on now; null is the usual set. It is not kept: after a restart of Nika the usual set is on. */
  @JvmStatic @Volatile var current: String? = null
    private set

  @Volatile private var armed = false
  @Volatile private var armedKey = 0
  @Volatile private var switchDown = false
  @Volatile private var armedUntil = 0L
  private val swallow = HashSet<Int>()
  private var backTask: Runnable? = null

  private fun prefs(c: Context): SharedPreferences = SharedPreferencesUtils.getSharedPreferences(c)

  @JvmStatic fun actionKey(id: String, slot: String, type: String) = "nika_kset_${id}_${slot}_$type"

  // ------------------------------------------------------------------ the stored sets

  /** One set a line: id, key code, name. The name is last, so it may have any sign. */
  @JvmStatic
  fun load(c: Context): MutableList<KSet> = parse(prefs(c).getString(PREF_LIST, "") ?: "")

  @JvmStatic
  fun parse(text: String): MutableList<KSet> {
    val out = ArrayList<KSet>()
    for (line in text.split('\n')) {
      val p = line.split('|', limit = 3)
      if (p.size < 3 || p[0].isEmpty()) continue
      out.add(KSet(p[0], p[2], p[1].toIntOrNull() ?: 0))
    }
    return out
  }

  @JvmStatic
  fun format(list: List<KSet>): String =
    list.joinToString("\n") { it.id + "|" + it.key + "|" + it.name.replace('\n', ' ') }

  @JvmStatic
  fun save(c: Context, list: List<KSet>) {
    prefs(c).edit().putString(PREF_LIST, format(list)).apply()
    if (current != null && list.none { it.id == current }) current = null
  }

  /** A new id that no set has. */
  @JvmStatic
  fun newId(list: List<KSet>): String {
    var n = 1
    while (list.any { it.id == "s$n" }) n++
    return "s$n"
  }

  /** Removes a set and its actions. */
  @JvmStatic
  fun delete(c: Context, id: String) {
    val p = prefs(c)
    val e = p.edit()
    p.all.keys.filter { it.startsWith("nika_kset_" + id + "_") }.forEach { e.remove(it) }
    e.putString(PREF_LIST, format(load(c).filter { it.id != id }))
    e.apply()
    if (current == id) current = null
  }

  @JvmStatic fun switchKey(c: Context): Int = prefs(c).getInt(PREF_SWITCH, 0)

  /** The key that brings back the usual set after the switch key; 0 by default. */
  @JvmStatic fun normalKey(c: Context): Int = prefs(c).getInt(PREF_NORMAL_KEY, KeyEvent.KEYCODE_0)

  /** "0": never, or the seconds after which the usual set comes back by itself. */
  @JvmStatic fun back(c: Context): String = prefs(c).getString(PREF_BACK, "0") ?: "0"

  /** The name of the key in the settings of the keys (d4, star, up, c1...), or null when the key has none. */
  @JvmStatic
  fun slotOfCode(c: Context, code: Int): String? {
    if (code == 0) return null
    for (n in 1..4) if (prefs(c).getInt(NikaKeyActions.customCodeKey(n), 0) == code) return "c$n"
    return when (code) {
      KeyEvent.KEYCODE_VOLUME_UP -> "vol_up"
      KeyEvent.KEYCODE_VOLUME_DOWN -> "vol_down"
      in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> "d${code - KeyEvent.KEYCODE_0}"
      in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> "d${code - KeyEvent.KEYCODE_NUMPAD_0}"
      KeyEvent.KEYCODE_STAR, KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> "star"
      KeyEvent.KEYCODE_POUND -> "pound"
      KeyEvent.KEYCODE_DPAD_UP -> "up"
      KeyEvent.KEYCODE_DPAD_DOWN -> "down"
      KeyEvent.KEYCODE_DPAD_LEFT -> "left"
      KeyEvent.KEYCODE_DPAD_RIGHT -> "right"
      else -> null
    }
  }

  @JvmStatic
  fun action(c: Context, id: String, slot: String, type: String): String =
    prefs(c).getString(actionKey(id, slot, type), null) ?: NikaKeyActions.UNASSIGNED

  // ------------------------------------------------------------------ what the keys do now

  /** Whether the keys work as always now: a text field, a call or the number field of the phone. */
  @JvmStatic
  fun plain(c: Context, inEditField: Boolean): Boolean {
    if (inEditField) return true
    if (com.google.android.accessibility.talkback.nikaphone.NikaPhone.callActive) return true
    if (com.google.android.accessibility.talkback.nikaphone.NikaPhone.dialerOn) return true
    return try {
      val m = (c.getSystemService(Context.AUDIO_SERVICE) as AudioManager).mode
      m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION || m == AudioManager.MODE_RINGTONE
    } catch (e: RuntimeException) {
      false
    }
  }

  @JvmStatic
  fun isSwitch(c: Context, code: Int): Boolean = code != 0 && switchKey(c) == code

  /** The actions of a key in the set that is on: an empty one is taken from the usual set. */
  @JvmStatic
  fun overlay(c: Context, slot: String, normal: Array<String>): Array<String> {
    val id = current ?: return normal
    return Array(4) { i ->
      val own = action(c, id, slot, TYPES[i])
      if (own != NikaKeyActions.UNASSIGNED) own else normal[i]
    }
  }

  /** Whether the set that is on has an action of its own on this key. */
  @JvmStatic
  fun hasOwn(c: Context, slot: String): Boolean {
    val id = current ?: return false
    return TYPES.any { action(c, id, slot, it) != NikaKeyActions.UNASSIGNED }
  }

  @JvmStatic
  fun currentName(c: Context): String {
    val id = current ?: return c.getString(R.string.nika_ks_normal_name)
    return load(c).firstOrNull { it.id == id }?.name ?: c.getString(R.string.nika_ks_normal_name)
  }

  // ------------------------------------------------------------------ switching

  /** The hold of the switch key: a short signal, then the next key chooses the set. */
  @JvmStatic
  fun arm(service: TalkBackService, code: Int) {
    armed = true
    armedKey = code
    switchDown = true
    armedUntil = SystemClock.uptimeMillis() + WINDOW_MS
    beep()
  }

  /**
   * Comes before the other handling of the keys. True: the key was used to choose a set (its release and repeats are
   * used too).
   */
  @JvmStatic
  fun preHandle(service: TalkBackService, event: KeyEvent): Boolean {
    try {
      val code = event.keyCode
      val now = SystemClock.uptimeMillis()
      if (event.action == KeyEvent.ACTION_UP) {
        if (swallow.remove(code)) return true
        if (armed && code == armedKey) {
          switchDown = false
          armedUntil = now + WINDOW_MS
        }
        return false
      }
      if (event.action != KeyEvent.ACTION_DOWN) return false
      if (event.repeatCount > 0) return swallow.contains(code)
      if (!armed) return false
      if (!switchDown && now > armedUntil) {
        armed = false
        return false
      }
      if (code == armedKey) return false
      armed = false
      swallow.add(code)
      choose(service, code)
      return true
    } catch (e: RuntimeException) {
      armed = false
      return false
    }
  }

  private fun choose(service: TalkBackService, code: Int) {
    if (code == normalKey(service)) {
      setCurrent(service, null)
      return
    }
    val set = load(service).firstOrNull { it.key == code }
    if (set == null) {
      say(service, service.getString(R.string.nika_ks_no_set, NikaKeyBusy.nameOf(service, code)))
      return
    }
    setCurrent(service, set.id)
  }

  private fun setCurrent(service: TalkBackService, id: String?) {
    current = id
    backTask?.let { handler.removeCallbacks(it) }
    backTask = null
    say(service, service.getString(R.string.nika_ks_now, currentName(service)))
    touched(service)
  }

  /** After a key of a set: the time until the usual set comes back by itself starts again. */
  @JvmStatic
  fun touched(c: Context) {
    if (current == null) return
    val sec = back(c).toLongOrNull() ?: 0L
    backTask?.let { handler.removeCallbacks(it) }
    backTask = null
    if (sec <= 0L) return
    val task = Runnable {
      backTask = null
      if (current == null) return@Runnable
      current = null
      TalkBackService.getInstance()?.let { say(it, it.getString(R.string.nika_ks_now, currentName(it))) }
    }
    backTask = task
    handler.postDelayed(task, sec * 1000L)
  }

  @JvmStatic fun isAction(value: String?): Boolean = value == WHICH || value == NEXT || value == NORMAL

  @JvmStatic
  fun perform(service: TalkBackService, value: String): Boolean {
    when (value) {
      WHICH -> say(service, service.getString(R.string.nika_ks_now, currentName(service)))
      NORMAL -> setCurrent(service, null)
      NEXT -> {
        val list = load(service)
        if (list.isEmpty()) {
          say(service, service.getString(R.string.nika_ks_none))
          return true
        }
        val at = list.indexOfFirst { it.id == current }
        setCurrent(service, if (at + 1 < list.size) list[at + 1].id else null)
      }
      else -> return false
    }
    return true
  }

  private fun say(service: TalkBackService, text: String) {
    com.google.android.accessibility.talkback.macros.NikaHelpMode.say(service, text)
  }

  private fun beep() {
    try {
      val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
      tg.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
      handler.postDelayed({ tg.release() }, 400L)
    } catch (e: RuntimeException) {
      // no signal on this phone: the second key still works
    }
  }

  // ------------------------------------------------------------------ the ready sets

  /** A ready set: its name, the key that switches it on, and {slot, type, action} lines. */
  class Example(val nameRes: Int, val key: Int, val actions: List<Array<String>>)

  @JvmStatic
  fun examples(c: Context): List<Example> {
    fun s(res: Int) = c.getString(res)
    fun a(slot: String, value: String) = arrayOf(slot, "tap1", value)
    return listOf(
      Example(
        R.string.nika_ks_ex_reading,
        KeyEvent.KEYCODE_1,
        listOf(
          a("d1", s(R.string.shortcut_value_read_from_top)),
          a("d3", s(R.string.shortcut_value_read_from_current)),
          a("d2", s(R.string.shortcut_value_previous)),
          a("d8", s(R.string.shortcut_value_next)),
          a("d4", s(R.string.shortcut_value_previous_granularity)),
          a("d6", s(R.string.shortcut_value_next_granularity)),
          a("d5", s(R.string.shortcut_value_pause_or_resume_feedback)),
          a("d7", s(R.string.shortcut_value_repeat_last_spoken_phrase)),
          a("d9", s(R.string.shortcut_value_spell_last_spoken_phrase)),
        ),
      ),
      Example(
        R.string.nika_ks_ex_volume,
        KeyEvent.KEYCODE_3,
        listOf(
          a("d2", com.google.android.accessibility.talkback.nikafocus.NikaV129Actions.SPEECH_VOL_UP),
          a("d8", com.google.android.accessibility.talkback.nikafocus.NikaV129Actions.SPEECH_VOL_DOWN),
          a("d6", com.google.android.accessibility.talkback.macros.NikaMediaActions.UP),
          a("d4", com.google.android.accessibility.talkback.macros.NikaMediaActions.DOWN),
          a("d5", com.google.android.accessibility.talkback.macros.NikaMediaActions.PLAY),
        ),
      ),
      Example(
        R.string.nika_ks_ex_speech,
        KeyEvent.KEYCODE_6,
        listOf(
          a("d5", s(R.string.shortcut_value_repeat_last_spoken_phrase)),
          a("d1", s(R.string.shortcut_value_spell_last_spoken_phrase)),
          a("d3", s(R.string.shortcut_value_copy_last_spoken_phrase)),
          a("d2", com.google.android.accessibility.talkback.nikafocus.NikaV129Actions.SPEECH_VOL_UP),
          a("d8", com.google.android.accessibility.talkback.nikafocus.NikaV129Actions.SPEECH_VOL_DOWN),
          a("d4", s(R.string.shortcut_value_pause_or_resume_feedback)),
          a("d6", s(R.string.shortcut_value_show_language_options)),
        ),
      ),
      Example(
        R.string.nika_ks_ex_arrows,
        KeyEvent.KEYCODE_2,
        listOf(
          a("d2", s(R.string.shortcut_value_previous)),
          a("d8", s(R.string.shortcut_value_next)),
          a("d4", s(R.string.shortcut_value_previous_granularity)),
          a("d6", s(R.string.shortcut_value_next_granularity)),
          a("d5", s(R.string.shortcut_value_perform_click_action)),
          a("d1", s(R.string.shortcut_value_scroll_back)),
          a("d3", s(R.string.shortcut_value_scroll_forward)),
        ),
      ),
    )
  }

  /**
   * Adds a ready set. Only the actions that this build has in its lists are put, so the set never holds an action that does
   * nothing. The key of the example is taken only when no set and not the usual set use it; otherwise 0 (to be chosen).
   */
  @JvmStatic
  fun addExample(c: Context, ex: Example, known: Set<String>): KSet {
    val list = load(c)
    val busy = list.any { it.key == ex.key } || normalKey(c) == ex.key || switchKey(c) == ex.key
    val set = KSet(newId(list), c.getString(ex.nameRes), if (busy) 0 else ex.key)
    list.add(set)
    val e = prefs(c).edit()
    e.putString(PREF_LIST, format(list))
    for (x in ex.actions) if (x[2] in known) e.putString(actionKey(set.id, x[0], x[1]), x[2])
    e.apply()
    return set
  }
}
