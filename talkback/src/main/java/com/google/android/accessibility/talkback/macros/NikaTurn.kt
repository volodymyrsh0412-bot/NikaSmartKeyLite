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

import android.content.Context
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * Nika 867: the own voice of the notifications and of the clock is not the voice that reads the screen, so both could speak at
 * once. Pure rules: when the own voice may begin, what happens when the main one begins in the middle, and which
 * notification is the second one about the same thing.
 */
object NikaTurn {
  const val PREF = "nika_867_turn"
  const val WAIT = "wait"
  const val LOW = "low"
  const val BOTH = "both"

  private const val GAP_MS = 350L
  private const val LONGEST_MS = 20_000L
  private const val BY_PERSON_MS = 1_500L
  private const val TWIN_MS = 1_500L
  private const val MOST_AGAIN = 3

  enum class Do {
    SPEAK,
    SPEAK_LOW,
    WAIT,
  }

  enum class Cut {
    GO_ON,
    DROP,
    AGAIN,
  }

  @JvmStatic
  fun mode(c: Context): String = SharedPreferencesUtils.getSharedPreferences(c).getString(PREF, WAIT) ?: WAIT

  /** [quietFor]: how long the main voice has been silent, 0 while it speaks; [waited]: how long the text has waited. */
  fun begin(mode: String, quietFor: Long, waited: Long): Do =
    when {
      mode == BOTH -> Do.SPEAK
      mode == LOW -> if (quietFor > 0L) Do.SPEAK else Do.SPEAK_LOW
      quietFor >= GAP_MS || waited >= LONGEST_MS -> Do.SPEAK
      else -> Do.WAIT
    }

  /** The main voice speaks while the own one reads. A person who does something wants to hear that; else the text comes again. */
  fun cut(mode: String, mainSpeaks: Boolean, sincePerson: Long, again: Int): Cut =
    when {
      mode != WAIT || !mainSpeaks -> Cut.GO_ON
      sincePerson <= BY_PERSON_MS || again >= MOST_AGAIN -> Cut.DROP
      else -> Cut.AGAIN
    }

  private var lastApp = ""
  private var lastText = ""
  private var lastAt = 0L

  /** Telegram sends a message and right after it "a new message from ...": the second one is not read. */
  @JvmStatic
  @Synchronized
  fun twin(app: String, text: String, at: Long): Boolean {
    val words = plain(text)
    if (words.isEmpty()) return false
    val same = app == lastApp && at - lastAt in 0..TWIN_MS && (lastText.contains(words) || most(words, lastText))
    if (!same) {
      lastApp = app
      lastText = words
      lastAt = at
    }
    return same
  }

  private fun plain(t: String) = t.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ")

  /** Nearly all the words of the second one were already said. */
  private fun most(now: String, before: String): Boolean {
    val said = before.split(' ').toSet()
    val words = now.split(' ')
    return words.size >= 3 && words.count { it in said } * 5 >= words.size * 4
  }
}
