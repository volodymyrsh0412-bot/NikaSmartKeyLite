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
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.macros.NikaAutoStart
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * Nika 863: the list of the screen readers, its settings and what is on. The switcher itself is
 * [NikaSwitcherService]: a service apart from the screen readers, so both volume keys, held, open it from any of them and from
 * silence.
 */
object NikaSwitcher {
  const val PREF_LIST = "nika_863_list"
  const val PREF_KEY = "nika_863_key"
  const val PREF_OFF_ITEM = "nika_863_off_item"
  const val PREF_BACK = "nika_863_back_after"
  private const val PREF_OLD_KEYS = "nika_863_old_keys"
  private const val PREF_SILENT = "nika_863_silent"
  private const val TARGETS = "accessibility_shortcut_target_service"

  class Reader(val name: String, val id: ComponentName)

  fun prefs(c: Context): SharedPreferences = SharedPreferencesUtils.getSharedPreferences(c)

  fun me(c: Context) = ComponentName(c.packageName, NikaSwitcherService::class.java.name)

  fun may(c: Context) = c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

  fun parse(list: String?): List<ComponentName> = list.orEmpty().split(':').filter { it.isNotBlank() }.mapNotNull { ComponentName.unflattenFromString(it) }

  fun enabled(c: Context): String = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()

  /** All the screen readers on the phone: Nika first. "Nika 2" is not one of them, she moves back to Nika by herself. */
  fun installed(c: Context): List<Reader> {
    val am = c.getSystemService(AccessibilityManager::class.java) ?: return emptyList()
    val mine = ComponentName(c.packageName, NikaAutoStart.OLD_CLASS)
    val all =
      am.installedAccessibilityServiceList
        .filter { it.resolveInfo?.serviceInfo != null }
        .map { it to ComponentName(it.resolveInfo.serviceInfo.packageName, it.resolveInfo.serviceInfo.name) }
        .filter { (i, id) ->
          if (id.packageName == c.packageName) id == mine
          else
            i.feedbackType and AccessibilityServiceInfo.FEEDBACK_SPOKEN != 0 &&
              i.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_TOUCH_EXPLORATION != 0
        }
        .map { (i, id) -> Reader(i.resolveInfo.loadLabel(c.packageManager).toString(), id) }
    return all.sortedBy { if (it.id == mine) 0 else 1 }
  }

  /** Pure: the chosen ones in the chosen order; those that are no longer on the phone are left out. Nothing chosen: all. */
  fun <T> ordered(all: List<T>, chosen: List<ComponentName>, id: (T) -> ComponentName): List<T> {
    if (chosen.isEmpty()) return all
    return chosen.distinct().mapNotNull { x -> all.firstOrNull { id(it) == x } }.ifEmpty { all }
  }

  fun list(c: Context): List<Reader> = ordered(installed(c), parse(prefs(c).getString(PREF_LIST, null))) { it.id }

  fun save(c: Context, ids: List<ComponentName>) = prefs(c).edit().putString(PREF_LIST, ids.joinToString(":") { it.flattenToString() }).apply()

  fun chooseKey(c: Context): String = prefs(c).getString(PREF_KEY, "down") ?: "down"

  fun offItem(c: Context): Boolean = hasShortcut() && prefs(c).getBoolean(PREF_OFF_ITEM, true)

  /** Both volume keys, held, open a service only from Android 8. Without them nothing would bring the speech back. */
  fun hasShortcut(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

  fun backAfter(c: Context): Int = prefs(c).getString(PREF_BACK, null)?.toIntOrNull() ?: 15

  /** Whether both volume keys, held, open the switcher, and nothing else. */
  fun hasKeys(c: Context): Boolean =
    try {
      parse(Settings.Secure.getString(c.contentResolver, TARGETS)) == listOf(me(c))
    } catch (e: RuntimeException) {
      false
    }

  /** Gives both volume keys to the switcher, or gives them back to what had them before. */
  fun setKeys(c: Context, on: Boolean): Boolean =
    try {
      val r = c.contentResolver
      if (on) {
        val old = Settings.Secure.getString(r, TARGETS).orEmpty()
        if (me(c) !in parse(old)) prefs(c).edit().putString(PREF_OLD_KEYS, old).apply()
        Settings.Secure.putString(r, TARGETS, me(c).flattenToString())
        // Otherwise the phone first asks in a window whether to use the keys, and the window is silent.
        Settings.Secure.putInt(r, "accessibility_shortcut_dialog_shown", 1)
        Settings.Secure.putInt(r, "accessibility_shortcut_on_lock_screen", 1)
      } else {
        val old = prefs(c).getString(PREF_OLD_KEYS, null).orEmpty()
        Settings.Secure.putString(r, TARGETS, old.ifEmpty { ComponentName(c.packageName, NikaAutoStart.OLD_CLASS).flattenToString() })
      }
      NikaDiag.log("switcher", "the volume keys are its own: " + hasKeys(c))
      hasKeys(c) == on
    } catch (e: RuntimeException) {
      NikaDiag.log("switcher", "the volume keys were not given: " + e.javaClass.simpleName)
      false
    }

  /** The person turned everything off to show the phone to somebody: Nika does not turn herself on. */
  @JvmStatic
  fun silent(c: Context): Boolean = prefs(c).getBoolean(PREF_SILENT, false)

  @JvmStatic
  fun setSilent(c: Context, on: Boolean) {
    if (silent(c) != on) prefs(c).edit().putBoolean(PREF_SILENT, on).apply()
  }

  /** Opens the switcher from Nika. When the phone does not let it start, [otherwise] is done. */
  fun open(c: Context, otherwise: () -> Unit) {
    val app = c.applicationContext
    val was = NikaSwitcherService.starts
    try {
      Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, NikaReaderSwitch.change(enabled(app), emptyList(), me(app)))
    } catch (e: RuntimeException) {
      NikaDiag.log("switcher", "not opened: " + e.javaClass.simpleName)
      return otherwise()
    }
    Handler(Looper.getMainLooper()).postDelayed(
      {
        if (NikaSwitcherService.starts == was) {
          NikaDiag.log("switcher", "the phone did not start it")
          try {
            Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, NikaReaderSwitch.change(enabled(app), listOf(me(app)), null))
          } catch (e: RuntimeException) {
            // the old way is tried all the same
          }
          otherwise()
        }
      },
      4000L,
    )
  }
}

/**
 * Pure: what the volume keys do in the switcher. A press moves at once; a second quick press of the key that chooses takes the
 * move of the first one back and chooses.
 */
internal class NikaSwitcherKeys(private val chooser: String, private val count: Int, start: Int) {
  var index = start.coerceIn(0, maxOf(0, count - 1))
    private set

  private var lastUp: Boolean? = null
  private var lastAt = 0L
  private var before = index

  fun move(forward: Boolean) {
    lastUp = null
    step(forward)
  }

  private fun step(forward: Boolean) {
    if (count > 0) index = (index + (if (forward) 1 else count - 1)) % count
  }

  /** Whether the press chooses; otherwise it has moved. */
  fun press(up: Boolean, at: Long): Boolean {
    val chooses = chooser == "any" || (chooser == "up") == up
    if (chooses && lastUp == up && at - lastAt <= DOUBLE_MS) {
      index = before
      lastUp = null
      return true
    }
    before = index
    lastUp = up
    lastAt = at
    step(up)
    return false
  }

  companion object {
    const val DOUBLE_MS = 450L
  }
}

/** Nika 863: speaks the list of the screen readers with a voice of its own and turns on the chosen one. */
class NikaSwitcherService : AccessibilityService() {
  private val handler = Handler(Looper.getMainLooper())
  private var tts: TextToSpeech? = null
  private var ready = false
  private var items: List<Item> = emptyList()
  private var keys = NikaSwitcherKeys("down", 0, 0)
  /** The screen readers that were on. They come back when nothing is chosen. */
  private var before: List<ComponentName> = emptyList()
  private var opened = false
  private var done = false
  /** What must be on when the phone closes the switcher in the middle of the last words. */
  private var pending: List<ComponentName>? = null
  private var said = 0
  private var after: Pair<String, () -> Unit>? = null
  private val down = HashSet<Int>()
  private val back = Runnable { cancel("nothing was chosen") }
  private var cover: android.view.View? = null

  /** [id] null: everything off. */
  private class Item(val name: String, val id: ComponentName?)

  override fun onServiceConnected() {
    super.onServiceConnected()
    starts++
    NikaDiag.log("switcher", "opened, may switch " + NikaSwitcher.may(this))
    opened = false
    done = false
    buzz()
    // The screen reader that is on goes off only when the switcher can speak.
    val t = TextToSpeech(this) { status -> handler.post { voiceReady(status) } }
    tts = t
    handler.postDelayed({ if (!ready) voiceReady(TextToSpeech.ERROR) }, 5000L)
  }

  private fun voiceReady(status: Int) {
    if (ready || done) return
    if (status != TextToSpeech.SUCCESS) {
      NikaDiag.log("switcher", "no voice: nothing is changed")
      done = true
      return leave()
    }
    ready = true
    tts?.setAudioAttributes(
      AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    )
    tts?.setOnUtteranceProgressListener(
      object : UtteranceProgressListener() {
        override fun onStart(id: String?) {}

        override fun onDone(id: String?) = finished(id)

        @Deprecated("Deprecated in Java") override fun onError(id: String?) = finished(id)
      }
    )
    if (!NikaSwitcher.may(this)) {
      done = true
      return say(getString(R.string.nika_862_need_usb)) { leave() }
    }
    open()
  }

  private fun open() {
    val readers = NikaSwitcher.list(this)
    val on = NikaSwitcher.parse(NikaSwitcher.enabled(this))
    before = NikaSwitcher.installed(this).map { it.id }.filter { it in on }
    items = readers.map { Item(it.name, it.id) } + (if (NikaSwitcher.offItem(this)) listOf(Item(getString(R.string.nika_863_off), null)) else emptyList())
    if (items.isEmpty()) {
      done = true
      return say(getString(R.string.nika_861_reader_none)) { leave() }
    }
    keys = NikaSwitcherKeys(NikaSwitcher.chooseKey(this), items.size, items.indexOfFirst { it.id != null && it.id in before })
    opened = true
    coverScreen()
    val mine = NikaAutoStart.myComponent(this)
    if (mine in before) NikaAutoStart.userTurnedOff(this)
    NikaSwitcher.setSilent(this, true)
    write(off = before, on = null)
    NikaDiag.log("switcher", "items " + items.size + ", were on " + before.size)
    speakItem(getString(R.string.nika_863_name) + ". ")
  }

  private fun speakItem(first: String = "") {
    waitForChoice()
    val i = keys.index
    say(first + getString(R.string.nika_863_item, items[i].name, i + 1, items.size))
  }

  private fun waitForChoice() {
    handler.removeCallbacks(back)
    val s = NikaSwitcher.backAfter(this)
    if (s > 0) handler.postDelayed(back, s * 1000L)
  }

  private fun choose() {
    if (done || !opened) return
    done = true
    handler.removeCallbacks(back)
    quiet()
    val item = items[keys.index]
    buzz()
    if (item.id == null) {
      NikaDiag.log("switcher", "everything off")
      val words = if (NikaSwitcher.hasKeys(this)) R.string.nika_863_all_off else R.string.nika_863_all_off_plain
      return say(getString(words)) { leave() }
    }
    pending = listOf(item.id)
    say(getString(R.string.nika_863_on, item.name)) { turnOn(item, listOf(item.id)) }
  }

  /** Turns on [ids] and stays until they really work: otherwise what was on comes back. */
  private fun turnOn(item: Item?, ids: List<ComponentName>, tries: Int = 0) {
    val mine = NikaAutoStart.myComponent(this)
    if (tries == 0) {
      pending = null
      // The keys and the touches go to the screen reader that comes.
      try {
        serviceInfo = serviceInfo?.apply { flags = 0 }
      } catch (e: RuntimeException) {
        // skip
      }
      NikaSwitcher.setSilent(this, false)
      ids.firstOrNull { it != mine }?.let { if (mine !in ids) NikaReaderSwitch.setOther(this, it) }
      write(off = NikaSwitcher.installed(this).map { it.id }.filter { it !in ids }, on = ids)
    }
    if (works(ids)) {
      NikaDiag.log("switcher", "it works after " + tries * CHECK_MS + " ms")
      return leave()
    }
    if (tries < 24) {
      handler.postDelayed({ turnOn(item, ids, tries + 1) }, CHECK_MS)
      return
    }
    NikaDiag.log("switcher", "it did not start")
    val old = before.filter { it !in ids }
    if (item == null || old.isEmpty()) return say(getString(R.string.nika_863_fail_plain)) { leave() }
    pending = old
    say(getString(R.string.nika_863_fail, item.name)) { turnOn(null, old) }
  }

  /** The list of the services that are bound now, not only written in the settings. */
  private fun works(ids: List<ComponentName>): Boolean {
    val am = getSystemService(AccessibilityManager::class.java) ?: return true
    val on =
      am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).mapNotNull {
        val s = it.resolveInfo?.serviceInfo ?: return@mapNotNull null
        ComponentName(s.packageName, s.name)
      }
    return ids.all { it in on }
  }

  private fun cancel(why: String) {
    if (done) return
    done = true
    handler.removeCallbacks(back)
    NikaDiag.log("switcher", "closed: $why")
    if (!opened || before.isEmpty()) {
      quiet()
      return leave()
    }
    pending = before
    say(getString(R.string.nika_863_back)) { turnOn(null, before) }
  }

  private fun write(off: List<ComponentName>, on: List<ComponentName>?) {
    try {
      var list = NikaReaderSwitch.change(NikaSwitcher.enabled(this), off, null)
      for (o in on.orEmpty()) list = NikaReaderSwitch.change(list, emptyList(), o)
      Settings.Secure.putString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list)
      if (!on.isNullOrEmpty()) Settings.Secure.putInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
    } catch (e: RuntimeException) {
      NikaDiag.log("switcher", "the list was not written: " + e.javaClass.simpleName)
    }
  }

  /**
   * Nika 867: from the moment when the old screen reader is off to the moment when the new one works, a touch would press what
   * is under the finger. A clear window takes the touches; it goes away together with the switcher.
   */
  private fun coverScreen() {
    if (cover != null) return
    try {
      val v = android.view.View(this)
      v.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
      v.setOnTouchListener { _, e ->
        if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) buzz()
        true
      }
      val p =
        android.view.WindowManager.LayoutParams(
          android.view.WindowManager.LayoutParams.MATCH_PARENT,
          android.view.WindowManager.LayoutParams.MATCH_PARENT,
          android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
          android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
          android.graphics.PixelFormat.TRANSLUCENT,
        )
      getSystemService(android.view.WindowManager::class.java)?.addView(v, p)
      cover = v
    } catch (e: RuntimeException) {
      NikaDiag.log("switcher", "the screen is not covered: " + e.javaClass.simpleName)
    }
  }

  private fun uncoverScreen() {
    val v = cover ?: return
    cover = null
    try {
      getSystemService(android.view.WindowManager::class.java)?.removeViewImmediate(v)
    } catch (e: RuntimeException) {
      // it is gone already
    }
  }

  private fun leave() {
    uncoverScreen()
    try {
      disableSelf()
    } catch (e: RuntimeException) {
      NikaDiag.log("switcher", "did not close: " + e.javaClass.simpleName)
    }
  }

  // ------------------------------------------------------------------ the keys and the touches

  /** SmartKey: the arrows, 2, 4, 6 and 8 move, the middle key and 5 choose, Back goes back to what was on. */
  private fun phoneKey(event: KeyEvent): Boolean {
    val act: () -> Unit =
      when (event.keyCode) {
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_6 -> {
          {
            keys.move(true)
            speakItem()
          }
        }
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_4 -> {
          {
            keys.move(false)
            speakItem()
          }
        }
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_5 -> {
          { choose() }
        }
        KeyEvent.KEYCODE_BACK -> {
          { cancel("the key Back") }
        }
        else -> return false
      }
    if (!opened || done) return true
    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) act()
    return true
  }

  override fun onKeyEvent(event: KeyEvent): Boolean {
    val code = event.keyCode
    if (phoneKey(event)) return true
    if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
    if (event.action == KeyEvent.ACTION_DOWN) {
      if (event.repeatCount > 0) return true
      down.add(code)
      // Both together belong to the phone: held, they close the switcher.
      if (down.size > 1 || !opened || done) return true
      if (keys.press(code == KeyEvent.KEYCODE_VOLUME_UP, event.eventTime)) choose() else speakItem()
      return true
    }
    down.remove(code)
    return true
  }

  @Deprecated("Deprecated in Java")
  override fun onGesture(gestureId: Int): Boolean {
    if (!opened || done) return true
    when (gestureId) {
      GESTURE_SWIPE_RIGHT, GESTURE_SWIPE_DOWN -> keys.move(true)
      GESTURE_SWIPE_LEFT, GESTURE_SWIPE_UP -> keys.move(false)
      GESTURE_DOUBLE_TAP -> {
        choose()
        return true
      }
      else -> return true
    }
    speakItem()
    return true
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

  override fun onInterrupt() {}

  // ------------------------------------------------------------------ the voice

  private fun say(text: String, then: (() -> Unit)? = null) {
    val id = "s" + ++said
    after = then?.let { id to it }
    val r = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
    if (then == null) return
    // A voice that does not tell that it has finished must not stop the switching.
    handler.postDelayed({ finished(id) }, if (r == TextToSpeech.SUCCESS) 9000L else 100L)
  }

  private fun quiet() {
    after = null
    try {
      tts?.stop()
    } catch (e: RuntimeException) {
      // skip
    }
  }

  private fun finished(id: String?) {
    handler.post {
      val a = after
      if (a != null && a.first == id) {
        after = null
        a.second()
      }
    }
  }

  private fun buzz() {
    try {
      val v = getSystemService(Vibrator::class.java) ?: return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
    } catch (e: RuntimeException) {
      // skip
    }
  }

  /** Also when the phone turns the switcher off itself (both keys held again): what was on must come back. */
  override fun onDestroy() {
    uncoverScreen()
    handler.removeCallbacksAndMessages(null)
    val on = pending ?: if (opened && !done) before else null
    pending = null
    if (on != null) {
      done = true
      NikaDiag.log("switcher", "closed by the phone")
      if (on.isNotEmpty()) {
        NikaSwitcher.setSilent(this, false)
        write(off = emptyList(), on = on)
      }
    }
    try {
      tts?.shutdown()
    } catch (e: RuntimeException) {
      // skip
    }
    tts = null
    super.onDestroy()
  }

  companion object {
    @Volatile internal var starts = 0
    private const val CHECK_MS = 300L
  }
}
