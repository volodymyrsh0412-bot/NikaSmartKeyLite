/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.macros

/**
 * Nika 847: how the words of the voice commands are compared. The recognizer listens in one language, so a word of a
 * near language is written in its letters: "главный экран" comes as "главній екран". Such letters are the same here.
 * There is nothing of Android in this file, so it can be tested alone.
 */
object NikaVoiceWords {
  /** Small letters without signs; the letters that sound alike in the near languages are one letter. */
  fun fold(s: String): String {
    val sb = StringBuilder()
    // "Ввімкни" and "вимкни" must stay different, they are the opposite.
    for (ch in s.lowercase().replace("вв", "ув")) {
      val c =
        when (ch) {
          'и', 'і', 'ї', 'ы', 'й' -> 'и'
          'е', 'є', 'э', 'ё' -> 'е'
          'ґ' -> 'г'
          'ў' -> 'у'
          'ь', 'ъ' -> continue
          'ą' -> 'a'
          'ć' -> 'c'
          'ę' -> 'e'
          'ł' -> 'l'
          'ń' -> 'n'
          'ó' -> 'o'
          'ś' -> 's'
          'ź', 'ż' -> 'z'
          else -> if (ch.isLetterOrDigit()) ch else ' '
        }
      if (c.isLetter() && sb.isNotEmpty() && sb.last() == c) continue
      if (c == ' ' && (sb.isEmpty() || sb.last() == ' ')) continue
      sb.append(c)
    }
    return sb.toString().trim()
  }

  private fun words(s: String): List<String> = s.split(' ').filter { it.isNotEmpty() }

  // Polite words and the name of Nika are not a part of a command.
  private val POLITE =
    listOf("будь ласка", "будь-ласка", "пожалуйста", "калі ласка", "proszę", "please", "ніка", "ника", "ніко", "nika", "hey", "слухай", "слушай", "послухай", "можеш", "можешь", "давай", "ану")
      .map { fold(it) }

  /** What was said without the polite words, in its own letters. */
  fun clean(said: String): String {
    val list = said.replace(Regex("[.,!?;]+"), " ").split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
    for (p in POLITE) {
      val n = words(p).size
      var i = 0
      while (i + n <= list.size) {
        if (list.subList(i, i + n).joinToString(" ") { fold(it) } == p && list.size > n) {
          repeat(n) { list.removeAt(i) }
        } else {
          i++
        }
      }
    }
    return list.joinToString(" ")
  }

  /** One form for the words that were said and for the phrases of the commands. */
  fun key(s: String): String = fold(clean(s))

  // Words that do not change a command: "turn on the next song".
  private val NEUTRAL =
    ("увімкни ввімкни включи включити вмикай уключы постав поставь зроби сделай зрабі перейди перемкни переключи переключы відкрий открой адкрый покажи пакажы " +
        "włącz zrób przejdź pokaż otwórz turn on make go to open show the a my на в у до к мне мені зараз сейчас now і и na do w " +
        "музика музику музыка музыку muzyka muzykę music пісня пісню песня песню песню трек трэк відео видео відэа video ролик song track utwór piosenka film")
      .split(' ')
      .map { fold(it) }
      .toSet()

  private fun similarity(a: String, b: String): Double {
    if (a.isEmpty() || b.isEmpty()) return 0.0
    var prev = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
      val cur = IntArray(b.length + 1)
      cur[0] = i
      for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
      prev = cur
    }
    return 1.0 - prev[b.length].toDouble() / maxOf(a.length, b.length)
  }

  /**
   * How well [said] fits a phrase of a ready command, both folded: 2 and more — the same words; 1.6 — the phrase and words
   * that do not matter; 1.5 — a phrase of several words inside a longer one; less than 1 — only looks like it.
   */
  fun score(said: String, phrase: String): Double {
    if (said.isEmpty() || phrase.isEmpty()) return 0.0
    if (said == phrase) return 2.0 + phrase.length / 1000.0
    val p = words(phrase)
    if (" $said ".contains(" $phrase ")) {
      val rest = words(said).toMutableList()
      p.forEach { rest.remove(it) }
      if (rest.all { it in NEUTRAL }) return 1.6 + phrase.length / 1000.0
      // "Next heading" is not "next".
      return if (p.size > 1) 1.5 + phrase.length / 1000.0 else 0.0
    }
    val bare = words(said).filter { it !in NEUTRAL }.joinToString(" ")
    val like = maxOf(similarity(said, phrase), similarity(bare, phrase) * 0.99)
    // A short word is easily taken for another one.
    return if (phrase.length <= 5 && like < 0.8) 0.0 else like
  }
}
