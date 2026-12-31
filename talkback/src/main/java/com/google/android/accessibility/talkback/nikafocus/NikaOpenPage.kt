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

import android.app.AppOpsManager
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.utils.NikaDiag

/**
 * Nika 867: some phones (Xiaomi first of all) do not let a program open its own window from the background: the menu closes and
 * the person is on the home screen again. Nika looks whether her settings have opened, tries once more and says what is wrong.
 */
object NikaOpenPage {
  private const val LOOK_MS = 1_800L
  private val handler = Handler(Looper.getMainLooper())
  private var turn = 0

  @JvmStatic
  fun start(service: TalkBackService, intent: Intent) {
    val mine = ++turn
    launch(service, intent)
    handler.postDelayed({ look(service, intent, mine, 0) }, LOOK_MS)
  }

  private fun launch(service: TalkBackService, intent: Intent) {
    try {
      service.startActivity(intent)
    } catch (e: RuntimeException) {
      NikaDiag.log("open", "the settings: " + e.javaClass.simpleName)
    }
  }

  private fun look(service: TalkBackService, intent: Intent, mine: Int, tries: Int) {
    if (mine != turn || TalkBackService.getInstance() !== service) return
    if (shown(service)) return
    NikaDiag.log("open", "the settings are not on the screen, try $tries, background windows " + allowed(service))
    if (tries == 0) {
      launch(service, intent)
      handler.postDelayed({ look(service, intent, mine, 1) }, LOOK_MS)
      return
    }
    NikaQuickActions.say(service, service.getString(if (xiaomi()) R.string.nika_867_noopen_x else R.string.nika_867_noopen))
    if (xiaomi()) permissions(service)
  }

  /** Whether a window of Nika is on the screen. When the phone does not tell, it is taken as opened. */
  private fun shown(service: TalkBackService): Boolean =
    try {
      val roots = service.windows.mapNotNull { it.root?.packageName?.toString() }
      roots.isEmpty() || service.packageName in roots
    } catch (e: RuntimeException) {
      true
    }

  private fun xiaomi() = Build.MANUFACTURER.lowercase().let { it.contains("xiaomi") || it.contains("redmi") || it.contains("poco") }

  /** The permission of Xiaomi "open new windows while running in the background"; "?" on other phones. */
  private fun allowed(service: TalkBackService): String =
    try {
      val ops = service.getSystemService(AppOpsManager::class.java)
      val m = AppOpsManager::class.java.getMethod("checkOpNoThrow", Integer.TYPE, Integer.TYPE, String::class.java)
      (m.invoke(ops, 10021, Process.myUid(), service.packageName) as Int).toString()
    } catch (e: Exception) {
      "?"
    }

  private fun permissions(service: TalkBackService) {
    try {
      service.startActivity(
        Intent("miui.intent.action.APP_PERM_EDITOR")
          .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
          .putExtra("extra_pkgname", service.packageName)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      )
    } catch (e: RuntimeException) {
      NikaDiag.log("open", "the permissions: " + e.javaClass.simpleName)
    }
  }
}
