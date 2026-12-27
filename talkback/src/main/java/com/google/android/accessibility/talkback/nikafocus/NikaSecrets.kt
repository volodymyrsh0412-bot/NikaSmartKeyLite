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

/**
 * Nika 847: finds passwords, logins and codes in the text of a message by the words before them, in the five languages of
 * Nika. There is nothing of Android in this file, so it can be tested alone.
 */
object NikaSecrets {
  enum class Kind { PASSWORD, LOGIN, CODE }

  class Found(val kind: Kind, val value: String)

  private const val START = "(?<![\\p{L}\\p{N}_])"
  private const val END = "(?![\\p{L}\\p{N}_])"
  private const val PASSWORDS = "парол[ьяюі]|паролем|password|passwd|passcode|pass|pwd|hasło|hasła"
  private const val LOGINS = "логін|логин|лагін|login|username|user name|ім.я користувача|имя пользователя|імя карыстальніка|nazwa użytkownika|користувач|пользователь|user"
  private const val CODES = "пін[ -]?код|пин[ -]?код|pin[ -]?code|пін|пин|pin|код|code|kod|otp"

  // "Password for the mail: qwerty", "password - qwerty".
  private fun marked(words: String) =
    Regex("$START(?:$words)$END(?:[ \u00A0]+[\\p{L}\\p{N}.@-]+){0,3}?\\s*[:=]\\s*(\\S+)|$START(?:$words)$END\\s*[–—-]\\s+(\\S+)", RegexOption.IGNORE_CASE)

  // Nika 848: "Code for the entrance to the application: 593021": more words before the colon, so the value has a digit.
  private fun far(words: String) =
    Regex("$START(?:$words)$END(?:[ \u00A0]+[\\p{L}\\p{N}.@-]+){4,7}?[ \u00A0]*[:=]\\s*(\\S*\\d\\S*)", RegexOption.IGNORE_CASE)

  // Nika 848: "the password from the wifi home2020".
  private val PASSWORD_FROM =
    Regex("$START(?:$PASSWORDS)$END[ \u00A0]+(?:від|для|до|от|к|ад|да|for|of|to|do|od)(?:[ \u00A0]+[\\p{L}-]+){1,3}?[ \u00A0]+(\\S*\\d\\S*)", RegexOption.IGNORE_CASE)

  // "Password qwerty123", "the code is 4821".
  private fun plain(words: String, between: String = "") =
    Regex("$START(?:$words)$END$between\\s+(?:(?:is|це|это|гэта|to)\\s+)?" + (if (between.isEmpty()) "(\\S+)" else "(\\S*\\d\\S*)"), RegexOption.IGNORE_CASE)

  // Nika 848: "The user Ivan2 has left the group" is not a login: after these words a colon is needed.
  private const val USERS = "|користувач|пользователь|user"

  private val RULES = listOf(Kind.PASSWORD to PASSWORDS, Kind.LOGIN to LOGINS, Kind.CODE to CODES).map { (k, w) -> Triple(k, marked(w), plain(w.removeSuffix(USERS), if (k == Kind.CODE) "(?:\\s+\\p{L}+){0,2}?" else "")) }

  // "4821 is your code", "4821 — ваш код".
  private val BEFORE =
    Regex("(?<![\\p{L}\\p{N}+])((?:[A-Z]-)?\\d{4,8}|\\d{3}[ \u00A0-]\\d{3})(?!\\d)\\s*(?:[-–—:]\\s*)?(?:is\\s+|це\\s+|это\\s+|гэта\\s+|to\\s+)?(?:your|ваш|твій|твой|twój)\\s[^\\n\\d]{0,40}?(?:$CODES)$END", RegexOption.IGNORE_CASE)

  // A postal code, a code of a country or of a mistake, a QR code are not secrets.
  private val NOT_CODE_BEFORE = Regex("(?:поштовий|почтовый|паштовы|postal|zip|qr|штрих|bar|promo|промо)[ -]?$", RegexOption.IGNORE_CASE)
  private val NOT_CODE_AFTER =
    Regex("^\\s+(?:країни|міста|страны|города|краіны|горада|kraju|pocztowy|програм|программ|праграм|program|верс|версі|збірк|сборк|зборк|version|build|помилки|ошибки|памылкі|błędu|товару|товара|тавару|country|area|error)", RegexOption.IGNORE_CASE)

  /** Words that stand near a field and are not a value. */
  private val NOT_VALUES =
    setOf(
      "введіть", "введите", "увядзіце", "впишіть", "впишите", "вкажіть", "укажите", "забули", "забыли", "показати", "показать", "сховати", "скрыть", "змінити",
      "изменить", "невірний", "неверный", "немає", "нет", "enter", "forgot", "show", "hide", "change", "wrong", "required", "wpisz", "pokaż", "ukryj", "zmień",
    )

  private fun trim(token: String): String = token.trim('"', '\'', '«', '»', '“', '”', '„', '`', '(', ')', '[', ']').trimEnd('.', ',', ';')

  private fun isWord(token: String): Boolean = RULES.any { (_, _, p) -> Regex("^(?:$PASSWORDS|$LOGINS|$CODES)$", RegexOption.IGNORE_CASE).matches(token) && p.pattern.isNotEmpty() }

  private fun good(kind: Kind, raw: String, sure: Boolean): String? {
    if (raw.endsWith(":") || raw.contains("://")) return null
    val v = trim(raw)
    if (v.length !in 3..64 || v.lowercase() in NOT_VALUES || isWord(v) || v.none { it.isLetterOrDigit() }) return null
    val digits = v.count { it.isDigit() }
    return when (kind) {
      Kind.CODE -> v.takeIf { digits >= 3 && v.length <= 12 }
      Kind.PASSWORD -> v.takeIf { sure || digits > 0 }
      Kind.LOGIN -> v.takeIf { sure || digits > 0 || '@' in v }
    }
  }

  fun find(text: String): List<Found> {
    val out = LinkedHashMap<String, Pair<Int, Found>>()
    fun add(at: Int, kind: Kind, value: String) {
      if (value !in out) out[value] = Pair(at, Found(kind, value))
    }
    for ((kind, marked, plain) in RULES) {
      val words = when (kind) { Kind.PASSWORD -> PASSWORDS; Kind.LOGIN -> LOGINS; Kind.CODE -> CODES }
      for ((rule, sure) in listOfNotNull(marked to true, plain to false, far(words) to false, (PASSWORD_FROM to false).takeIf { kind == Kind.PASSWORD })) {
        for (m in rule.findAll(text)) {
          val value = m.groups.drop(1).firstOrNull { it != null } ?: continue
          if (kind == Kind.CODE) {
            val word = Regex("$START(?:$CODES)$END", RegexOption.IGNORE_CASE).find(m.value) ?: continue
            if (NOT_CODE_BEFORE.containsMatchIn(text.substring(maxOf(0, m.range.first - 12), m.range.first))) continue
            if (NOT_CODE_AFTER.containsMatchIn(text.substring(m.range.first + word.range.last + 1))) continue
          }
          // A code can be written in two parts: "482 913".
          val two = if (kind == Kind.CODE) Regex("^\\d{3}[ \u00A0-]\\d{3}(?!\\d)").find(text.substring(value.range.first)) else null
          val v = two?.value?.filter { it.isDigit() } ?: good(kind, value.value, sure) ?: continue
          add(m.range.first, kind, v)
        }
      }
    }
    for (m in BEFORE.findAll(text)) add(m.range.first, Kind.CODE, m.groupValues[1].let { v -> if (v.any { it == ' ' || it == '\u00A0' }) v.filter { it.isDigit() } else v })
    return out.values.sortedBy { it.first }.map { it.second }.take(6)
  }
}
