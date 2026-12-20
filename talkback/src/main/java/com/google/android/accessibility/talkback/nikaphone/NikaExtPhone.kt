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
package com.google.android.accessibility.talkback.nikaphone

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.google.android.accessibility.utils.NikaDiag

/**
 * SmartKey 117: the separate app «Ніка Телефон» (ua.nika.phone) is another program, so SmartKey does not see its
 * flags «dialer open» and «call». The digits, star and pound go to that app (not to the commands of the keys) when
 * its window is on the screen and the cursor is in a text field (the number or the search), and during a call.
 */
object NikaExtPhone {
  const val PKG = "ua.nika.phone"

  @JvmStatic
  fun passKey(service: AccessibilityService, event: KeyEvent): Boolean {
    if (!NikaPhone.isDigitKey(event.keyCode)) return false
    return try {
      val root = service.rootInActiveWindow ?: return false
      if (root.packageName?.toString() != PKG) return false
      val pass = inCall(service) || (root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isEditable == true)
      if (pass && event.action == KeyEvent.ACTION_DOWN) {
        NikaDiag.log("key", "Ніка Телефон: " + KeyEvent.keyCodeToString(event.keyCode) + " goes to the app")
      }
      pass
    } catch (e: RuntimeException) {
      false
    }
  }

  private fun inCall(c: Context): Boolean {
    val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
    val m = am.mode
    return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION
  }
}
