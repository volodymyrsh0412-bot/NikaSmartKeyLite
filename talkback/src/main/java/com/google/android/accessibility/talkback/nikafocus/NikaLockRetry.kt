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
package com.google.android.accessibility.talkback.nikafocus

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.preference.Preference
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * SmartKey 125: with the touch screen locked, some apps do not take an action of a key (a press, a scroll). Then the lock
 * is taken off for a moment, the action is done once more and the lock comes back. When this helped, the app is
 * remembered and next time the lock is taken off for the moment at once. Never repeated: a call, an answer, a send, a
 * delete, a payment, an install, a sign-in, the buttons of a bank, anything in doubt. The lock always comes back: after an
 * error, when the window changes, when the screen goes off, at the latest after a second and a half.
 */
object NikaLockRetry {
  const val PREF_APPS = "nika_sk_lock_apps"

  private val handler = Handler(Looper.getMainLooper())

  // The actions that act on the app; only they are watched and may be repeated.
  private val ACTS =
    setOf(
      "PERFORM_CLICK_ACTION", "PERFORM_LONG_CLICK_ACTION", "PERFORM_DOUBLE_CLICK_ACTION",
      "SCROLL_BACK", "SCROLL_FORWARD", "SCROLL_UP", "SCROLL_DOWN", "SCROLL_LEFT", "SCROLL_RIGHT",
    )
  private val PRESSES = setOf("PERFORM_CLICK_ACTION", "PERFORM_LONG_CLICK_ACTION", "PERFORM_DOUBLE_CLICK_ACTION")

  // The words of the buttons that are never pressed twice by Nika.
  private val RISKY =
    listOf(
      "дзвон", "дзвін", "викли", "звон", "вызов", "call", "dzwo", "połącz", "званок", "выклік",
      "відпов", "прийня", "ответ", "принят", "answer", "accept", "odbier", "адказ", "прыня",
      "надісл", "відправ", "отправ", "send", "wyślij", "адпраў", "даслаць", "submit",
      "видал", "удал", "delete", "remove", "usuń", "выдал", "стерт", "очист", "clear",
      "оплат", "плат", "pay", "купи", "buy", "order", "замов", "заказ", "zamów", "kup", "переказ", "перевод", "transfer", "przelew",
      "встанов", "установ", "install", "instaluj", "усталяв", "оновит", "update",
      "увійти", "войти", "вхід", "вход", "login", "log in", "sign in", "zaloguj", "увайсці", "пароль", "password",
      "підтверд", "подтверд", "confirm", "potwierd", "пацвер", "так", "yes", "ok", "ок",
    )
  private val BANK_PKG =
    listOf("bank", "privat", "mono", "ftband", "oschad", "raiffeisen", "pumb", "abank", "sense", "izibank", "revolut", "paypal", "wise",
      "binance", "crypto", "wallet", "trading", "broker", "finance", "pay", "money", "credit", "payoneer", "western", "moneygram")
  private val NEVER_PKG = listOf("packageinstaller", "com.android.vending", "dialer", "incallui", "telecom", "com.android.phone", "com.whatsapp", "org.telegram", "com.viber")

  // The watch of one action.
  private var watchPkg: String? = null
  private var seen = false
  private var open = false
  private var openedAt = 0L

  private fun apps(c: Context): MutableSet<String> =
    (SharedPreferencesUtils.getSharedPreferences(c).getString(PREF_APPS, "") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()

  private fun saveApps(c: Context, set: Set<String>) {
    SharedPreferencesUtils.getSharedPreferences(c).edit().putString(PREF_APPS, set.sorted().joinToString(",")).apply()
  }

  private fun activeApp(service: TalkBackService): String? = service.rootInActiveWindow?.packageName?.toString()

  private fun focused(service: TalkBackService): AccessibilityNodeInfo? {
    for (w in service.windows) {
      val f = w.root?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
      if (f != null) return f
    }
    return null
  }

  private fun label(n: AccessibilityNodeInfo?): String {
    if (n == null) return ""
    val sb = StringBuilder()
    sb.append(n.contentDescription ?: "").append(' ').append(n.text ?: "")
    if (sb.isBlank()) {
      for (i in 0 until minOf(n.childCount, 6)) {
        val ch = n.getChild(i) ?: continue
        sb.append(' ').append(ch.contentDescription ?: "").append(' ').append(ch.text ?: "")
      }
    }
    return sb.toString().trim().lowercase()
  }

  /** May this action be done once more? Only when nothing in it is risky or unclear. */
  private fun safeToRepeat(service: TalkBackService, action: String, pkg: String): Boolean {
    if (NEVER_PKG.any { pkg.contains(it) }) return false
    if (BANK_PKG.any { pkg.lowercase().contains(it) }) return false
    if (action !in PRESSES) return true
    val node = focused(service) ?: return false
    if (node.isPassword || node.isEditable) return false
    val t = label(node)
    if (t.isEmpty()) return false
    val words = " " + t.replace(Regex("[^\\p{L}\\p{N}]+"), " ") + " "
    return RISKY.none { r -> if (r.length <= 3) words.contains(" $r ") else words.contains(r) }
  }

  /**
   * A key asked for [action]. True: it is done here (the touch screen is locked and the action acts on an app). False: it
   * goes on as usual.
   */
  @JvmStatic
  fun perform(service: TalkBackService, action: String): Boolean {
    try {
      if (action !in ACTS || !NikaV129Actions.touchLocked()) return false
      val pkg = activeApp(service) ?: return false
      if (pkg == service.packageName) return false
      if (pkg in apps(service)) {
        // This app takes the action only without the lock: the lock is off for a moment at once.
        NikaDiag.log("touchlock", "$pkg is in the list: the lock is off for a moment, $action")
        openMoment(service, pkg)
        run(service, action)
        closeLater(service, pkg, 600L)
        return true
      }
      watchPkg = pkg
      seen = false
      run(service, action)
      handler.postDelayed({ check(service, action, pkg) }, 900L)
      return true
    } catch (e: Throwable) {
      if (e is VirtualMachineError && e !is StackOverflowError) throw e
      closeNow(service, "error")
      return false
    }
  }

  private fun run(service: TalkBackService, action: String) = service.performNikaKeyAction(action)

  private fun check(service: TalkBackService, action: String, pkg: String) {
    try {
      val worked = seen
      watchPkg = null
      if (worked) return
      if (!NikaV129Actions.touchLocked() || activeApp(service) != pkg || !interactive(service)) return
      if (!safeToRepeat(service, action, pkg)) {
        NikaDiag.log("touchlock", "$pkg did not take $action; it is not repeated")
        return
      }
      NikaDiag.log("touchlock", "$pkg did not take $action: the lock is off for a moment and it is done once more")
      watchPkg = pkg
      seen = false
      openMoment(service, pkg)
      run(service, action)
      handler.postDelayed(
        {
          val helped = seen
          watchPkg = null
          closeNow(service, "the repeat is over")
          if (helped) {
            val set = apps(service)
            if (set.add(pkg)) saveApps(service, set)
            NikaDiag.log("touchlock", "the repeat helped in $pkg: it is remembered")
          } else {
            NikaDiag.log("touchlock", "the repeat did not help in $pkg")
          }
        },
        900L,
      )
    } catch (e: Throwable) {
      if (e is VirtualMachineError && e !is StackOverflowError) throw e
      watchPkg = null
      closeNow(service, "error")
    }
  }

  private fun interactive(c: Context): Boolean =
    try {
      (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
    } catch (e: RuntimeException) {
      true
    }

  private fun openMoment(service: TalkBackService, pkg: String) {
    if (open) return
    if (!NikaV129Actions.openForMoment(service)) return
    open = true
    openedAt = SystemClock.uptimeMillis()
    // The lock comes back whatever happens: the screen goes off, the window changes, or the time is up.
    val guard =
      object : Runnable {
        override fun run() {
          if (!open) return
          val past = SystemClock.uptimeMillis() - openedAt
          when {
            !interactive(service) -> closeNow(service, "the screen is off")
            activeApp(service).let { it != null && it != pkg } -> closeNow(service, "the window changed")
            past >= 1500L -> closeNow(service, "the time is up")
            else -> handler.postDelayed(this, 150L)
          }
        }
      }
    handler.postDelayed(guard, 150L)
  }

  private fun closeLater(service: TalkBackService, pkg: String, ms: Long) = handler.postDelayed({ closeNow(service, "done in $pkg") }, ms)

  private fun closeNow(service: TalkBackService, why: String) {
    if (!open) return
    open = false
    try {
      NikaV129Actions.closeAfterMoment(service)
      NikaDiag.log("touchlock", "the lock is back: $why")
    } catch (e: Throwable) {
      if (e is VirtualMachineError && e !is StackOverflowError) throw e
      NikaDiag.log("touchlock", "the lock could not come back: " + e.javaClass.simpleName)
    }
  }

  /** Every event: the app did something after the action. */
  @JvmStatic
  fun onEvent(event: AccessibilityEvent) {
    val pkg = watchPkg ?: return
    if (event.packageName?.toString() != pkg) return
    when (event.eventType) {
      AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED, AccessibilityEvent.TYPE_VIEW_SCROLLED,
      AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_VIEW_SELECTED, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> seen = true
    }
  }

  // ------------------------------------------------------------------ the settings

  private fun labelOf(c: Context, pkg: String): String =
    try {
      c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
      pkg
    }

  @JvmStatic
  fun summary(c: Context): String {
    val set = apps(c)
    return if (set.isEmpty()) c.getString(R.string.nika_lr_none) else set.map { labelOf(c, it) }.sorted().joinToString(", ")
  }

  /** "Apps where the lock is taken off for a moment": the remembered ones are ticked; others can be ticked too. */
  @JvmStatic
  fun edit(activity: Activity, pref: Preference) {
    val now = apps(activity)
    val pm = activity.packageManager
    val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val others =
      try {
        pm.queryIntentActivities(launch, 0).map { it.activityInfo.packageName }.distinct().filter { it !in now && it != activity.packageName }
      } catch (e: RuntimeException) {
        emptyList()
      }
    val first = now.map { Pair(it, labelOf(activity, it)) }.sortedBy { it.second.lowercase() }
    val rest = others.map { Pair(it, labelOf(activity, it)) }.sortedBy { it.second.lowercase() }
    val all = first + rest
    val checked = BooleanArray(all.size) { it < first.size }
    AlertDialog.Builder(activity)
      .setTitle(R.string.nika_lr_title)
      .setMultiChoiceItems(all.map { it.second }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
      .setPositiveButton(R.string.nika_lr_save) { _, _ ->
        saveApps(activity, all.filterIndexed { i, _ -> checked[i] }.map { it.first }.toSet())
        pref.summary = summary(activity)
      }
      .setNeutralButton(R.string.nika_lr_clear) { _, _ ->
        saveApps(activity, emptySet())
        pref.summary = summary(activity)
      }
      .setNegativeButton(R.string.nika_kbz_cancel, null)
      .show()
  }
}
