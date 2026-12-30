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

import android.content.Context

/**
 * Nika: a line of the list of changes has the texts in many languages, divided by a tab, in the order of
 * [ORDER]. The text of the language of the phone is shown. A line without tabs is shown as it is.
 */
object NikaChangeLine {
  /** The first three places never change: the versions that are already installed read only them. The same order is in .github/nika_texts.py. */
  private val ORDER = listOf("uk", "ru", "en", "be", "pl", "de", "tr", "ka", "lt", "lv", "et", "ro", "hy", "az", "kk")

  // Old lines that still use the old names of the app are hidden.
  private val OLD_NAME = Regex("Нік(?![а-яіїєґ])|Ник(?![а-я])")

  /**
   * The change of the newest version only, in the language of the phone. The lines of the release notes
   * have the texts divided by two paragraph signs. Empty only when the line has no text at all.
   */
  @JvmStatic
  fun changes(context: Context, lines: List<String>): List<String> {
    val first = lines.firstOrNull() ?: return emptyList()
    val text = pick(context, first.replace("\u00A7\u00A7", "\t"))
    return if (text.length > 1) listOf(text) else emptyList()
  }

  /**
   * The text of the language of the phone. Without it the English one, and then the Ukrainian one (Belarusian: first
   * the Ukrainian one, then the English one). If they are missing too, any text there is: the list is never empty.
   */
  @JvmStatic
  fun pick(context: Context, line: String): String {
    val lang =
      try {
        context.resources.configuration.locales.get(0).language
      } catch (e: RuntimeException) {
        "en"
      }
    return choose(lang, line)
  }

  @JvmStatic
  fun choose(lang: String, line: String): String {
    if (!line.contains("	")) return line.trim()
    val texts = line.split("	").map { it.trim() }
    val order = if (lang == "be") listOf("be", "uk", "en") else listOf(lang, "en", "uk")
    val found = (order.map { texts.getOrElse(ORDER.indexOf(it)) { "" } } + texts).filter { it.length > 1 }
    return found.firstOrNull { !OLD_NAME.containsMatchIn(it) } ?: found.firstOrNull() ?: ""
  }
}
