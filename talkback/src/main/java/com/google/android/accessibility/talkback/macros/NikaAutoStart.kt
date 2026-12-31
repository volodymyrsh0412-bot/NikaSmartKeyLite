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

import android.content.ComponentName
import android.content.Context
import com.google.android.accessibility.utils.SharedPreferencesUtils

/** What the switcher of screen readers (Nika 863) asks about Nika herself. On SmartKey only [NikaSelfEnable] turns her on again. */
object NikaAutoStart {
  /** The service in the manifest, not the class of the code. */
  const val OLD_CLASS = "com.google.android.marvin.talkback.TalkBackService"

  @JvmStatic fun myComponent(c: Context) = ComponentName(c.packageName, OLD_CLASS)

  private const val PREF_BY_PERSON = "nika_864_off_by_person"

  private fun set(c: Context, on: Boolean) = SharedPreferencesUtils.getSharedPreferences(c).edit().putBoolean(PREF_BY_PERSON, on).apply()

  /** The person turned Nika off: she stays off until she is turned on or the phone starts again. */
  @JvmStatic fun userTurnedOff(c: Context) = set(c, true)

  @JvmStatic fun stayedOn(c: Context) = set(c, false)

  @JvmStatic fun offByPerson(c: Context): Boolean = SharedPreferencesUtils.getSharedPreferences(c).getBoolean(PREF_BY_PERSON, false)
}
