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
package com.google.android.accessibility.talkback.macros

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * SmartKey 125: when a call is placed or answered, the focus goes once to the button of the speaker, so the center key
 * turns the speaker on. In the phone, Nika Phone, Viber, Telegram, WhatsApp and WhatsApp Business. Never while a call
 * only rings, never again later in the same call, never when the person has already moved. Where the call has no such
 * button, the center key turns the speaker on and off by itself, only during the talk and only while nothing in the window
 * of the call has the focus.
 */
object NikaSpeakerFocus {
  const val PREF = "nika_sk_call_speaker_focus"

  private val APPS = setOf("com.viber.voip", "org.telegram.messenger", "org.telegram.messenger.web", "com.whatsapp", "com.whatsapp.w4b")
  private val STEMS =
    listOf("динамик", "динамік", "дынамік", "громкая связь", "громкую связь", "гучний зв", "гучномов", "гучная сувязь", "speaker", "głośnik", "głośnomów")

  private val handler = Handler(Looper.getMainLooper())

  // The talk now: when it began, whether the focus was given (or given up) and whether the person moved.
  private var talkSince = 0L
  private var done = false
  private var moved = false
  private var callApp: String? = null
  private var centerDown = false

  private fun on(service: TalkBackService): Boolean = SharedPreferencesUtils.getSharedPreferences(service).getBoolean(PREF, true)

  private fun isCallApp(pkg: String): Boolean =
    pkg in APPS || pkg.contains("incallui") || pkg.contains("dialer") || pkg == "com.android.phone" || pkg.contains("telecom") ||
      (pkg.startsWith("ua.nika.") && (pkg.contains("phone") || pkg.contains("telefon")))

  /** The talk: the call of the phone is placed or answered, or a messenger talks. Not while it only rings. */
  private fun talking(service: TalkBackService): Boolean {
    val mode = service.getSystemService(AudioManager::class.java)?.mode ?: return false
    return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
  }

  /** The person pressed a key or touched the screen: Nika does not take the focus after that. */
  @JvmStatic
  fun userMoved() {
    if (talkSince != 0L) moved = true
  }

  @JvmStatic
  fun onEvent(service: TalkBackService, event: AccessibilityEvent) {
    try {
      if (event.eventType == AccessibilityEvent.TYPE_TOUCH_INTERACTION_START) userMoved()
      val talk = talking(service)
      if (!talk) {
        if (talkSince != 0L) {
          talkSince = 0L
          done = false
          moved = false
          callApp = null
        }
        return
      }
      if (talkSince == 0L) {
        talkSince = SystemClock.uptimeMillis()
        done = false
        moved = false
      }
      val pkg = event.packageName?.toString() ?: return
      if (!isCallApp(pkg)) return
      callApp = pkg
      if (done || !on(service)) return
      if (moved || SystemClock.uptimeMillis() - talkSince > 15_000L) {
        done = true
        NikaDiag.log("speaker", "no focus in $pkg: " + (if (moved) "the person has already moved" else "the button did not show up in time"))
        return
      }
      val type = event.eventType
      if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return
      val root = rootOf(service, pkg) ?: return
      val (button, how) = find(root) ?: return
      done = true
      val ok = button.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
      NikaDiag.log("speaker", "$pkg: the speaker button is found $how, the focus is put on it: $ok")
    } catch (e: Throwable) {
      if (e is VirtualMachineError && e !is StackOverflowError) throw e
      // the calls are never broken by this
    }
  }

  private fun rootOf(service: TalkBackService, pkg: String): AccessibilityNodeInfo? {
    for (w in service.windows) {
      val r = w.root ?: continue
      if (r.packageName?.toString() == pkg) return r
    }
    return null
  }

  private fun text(n: AccessibilityNodeInfo): String = (n.contentDescription ?: n.text ?: "").toString().trim().lowercase()

  private fun walk(node: AccessibilityNodeInfo, depth: Int, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
    if (depth > 40) return null
    if (node.isVisibleToUser && test(node)) return node
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      walk(child, depth + 1, test)?.let { return it }
    }
    return null
  }

  /** The button of the speaker: first by its id, then by its name. The second value says how it was found. */
  private fun find(root: AccessibilityNodeInfo): Pair<AccessibilityNodeInfo, String>? {
    walk(root, 0) { n -> (n.viewIdResourceName ?: "").substringAfter('/').lowercase().let { it.contains("speaker") || it.contains("loudspeaker") } }
      ?.let { return Pair(it, "by its id " + (it.viewIdResourceName ?: "").substringAfter('/')) }
    walk(root, 0) { n -> text(n).let { t -> t.isNotEmpty() && (t in NikaCallActions.SPEAKER_NAMES || (t.length <= 40 && STEMS.any { t.contains(it) })) } }
      ?.let { return Pair(it, "by its name") }
    return null
  }

  private fun speakerOn(service: TalkBackService): Boolean? {
    val audio = service.getSystemService(AudioManager::class.java) ?: return null
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audio.communicationDevice?.let { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
      else @Suppress("DEPRECATION") audio.isSpeakerphoneOn
    } catch (e: RuntimeException) {
      null
    }
  }

  private fun setSpeaker(service: TalkBackService, want: Boolean): Boolean {
    val audio = service.getSystemService(AudioManager::class.java) ?: return false
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (want) {
          val d = audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } ?: return false
          audio.setCommunicationDevice(d)
        } else {
          audio.clearCommunicationDevice()
          true
        }
      } else {
        @Suppress("DEPRECATION")
        audio.isSpeakerphoneOn = want
        true
      }
    } catch (e: RuntimeException) {
      false
    }
  }

  private fun sayState(service: TalkBackService, delay: Long) {
    handler.postDelayed(
      {
        val now = speakerOn(service) ?: return@postDelayed
        NikaVoiceCmds.say(service, service.getString(if (now) R.string.nika_cc_speaker_on else R.string.nika_cc_speaker_off))
      },
      delay,
    )
  }

  /**
   * The center key during the talk. On the button of the speaker it is pressed and the real state is said. With nothing
   * in focus in the window of a call that has no such button, the speaker is turned on or off by itself. True: the key is used.
   */
  @JvmStatic
  fun onKey(service: TalkBackService, event: KeyEvent): Boolean {
    val code = event.keyCode
    if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER && code != KeyEvent.KEYCODE_NUMPAD_ENTER) {
      // The volume keys only change the volume: they are not a move of the person.
      if (event.action == KeyEvent.ACTION_DOWN && code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) userMoved()
      return false
    }
    try {
      if (event.action == KeyEvent.ACTION_UP) {
        val was = centerDown
        centerDown = false
        return was
      }
      if (event.action != KeyEvent.ACTION_DOWN) return false
      if (event.repeatCount > 0) return centerDown
      if (!on(service) || !talking(service)) return false
      val pkg = callApp ?: return false
      val root = rootOf(service, pkg) ?: return false
      val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
      val found = find(root)
      if (focused != null) {
        // The focus is on the speaker: it is pressed and Nika says what is now.
        if (found == null || focused != found.first) return false
        centerDown = true
        val ok = NikaCallActions.click(service, focused)
        NikaDiag.log("speaker", "$pkg: the center key pressed the speaker button: $ok")
        sayState(service, 700L)
        return true
      }
      if (found != null) return false
      // No button of the speaker and no focus: the speaker itself.
      val now = speakerOn(service) ?: return false
      if (!setSpeaker(service, !now)) return false
      centerDown = true
      NikaDiag.log("speaker", "$pkg: no speaker button, the center key turned the speaker " + (if (now) "off" else "on"))
      sayState(service, 400L)
      return true
    } catch (e: Throwable) {
      if (e is VirtualMachineError && e !is StackOverflowError) throw e
      centerDown = false
      return false
    }
  }
}
