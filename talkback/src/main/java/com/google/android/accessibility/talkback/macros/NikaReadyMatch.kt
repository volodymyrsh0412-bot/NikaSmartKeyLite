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
 * Nika 836: chooses what a said phrase means: a command of the person, a ready command, "call ..." or "open ...".
 * The commands of the person win over the ready ones. Nika 847: the ready ones have their own [readyScore]. It has nothing of Android, so it can be tested alone.
 */
object NikaReadyMatch {
  enum class Kind { OWN, READY, CALL, OPEN, NONE }

  /** [index] is the command in its list; [own] is the command of the person to run if the program is not found. */
  class Choice(val kind: Kind, val index: Int = -1, val own: Int = -1)

  private const val SAID = 1.5
  private const val OWN_SURE = 0.88
  private const val OWN_LIKE = 0.78
  private const val READY_LIKE = 0.82

  /**
   * [said] and all the phrases are normalized. [openTarget] is what follows the word "open", or null; [openable] are the
   * ready commands that can be said with it ("open notifications").
   */
  fun choose(
    said: String,
    own: List<List<String>>,
    ready: List<List<String>>,
    isCall: () -> Boolean,
    openTarget: String?,
    openable: Set<Int>,
    score: (String, String) -> Double,
    readyScore: (String, String) -> Double,
    ownCalls: List<Boolean>,
  ): Choice {
    if (said.isEmpty()) return Choice(Kind.NONE)
    val call = isCall()
    var ownAt = -1
    var ownScore = 0.0
    own.forEachIndexed { i, phrases ->
      // "Call mother" is not the command "mother".
      if (call && !ownCalls[i]) return@forEachIndexed
      for (p in phrases) {
        if (p.isEmpty()) continue
        val s = score(said, p)
        if (s > ownScore) {
          ownScore = s
          ownAt = i
        }
      }
    }
    if (ownScore >= SAID) return Choice(Kind.OWN, ownAt)
    // "Call a volunteer" is not a call to a contact, "open the menu" is not a program.
    ready.forEachIndexed { i, phrases -> if (said in phrases) return Choice(Kind.READY, i) }
    if (call) return if (ownScore >= OWN_SURE) Choice(Kind.OWN, ownAt) else Choice(Kind.CALL)
    if (openTarget != null) {
      ready.forEachIndexed { i, phrases -> if (i in openable && openTarget in phrases) return Choice(Kind.READY, i) }
      if (ownScore >= OWN_SURE) return Choice(Kind.OWN, ownAt)
      return Choice(Kind.OPEN, own = if (ownScore >= OWN_LIKE) ownAt else -1)
    }
    var readyAt = -1
    var readyBest = 0.0
    val words = said.count { it == ' ' } + 1
    ready.forEachIndexed { i, phrases ->
      for (p in phrases) {
        // A short ready word inside a long sentence is not a command.
        if (p.isEmpty() || words > p.count { it == ' ' } + 5) continue
        val s = readyScore(said, p)
        if (s > readyBest) {
          readyBest = s
          readyAt = i
        }
      }
    }
    if (readyBest >= SAID) return Choice(Kind.READY, readyAt)
    if (ownScore >= OWN_LIKE) return Choice(Kind.OWN, ownAt)
    if (readyBest >= READY_LIKE) return Choice(Kind.READY, readyAt)
    return Choice(Kind.NONE)
  }
}
