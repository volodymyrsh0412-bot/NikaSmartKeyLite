/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.utils.output

import android.os.SystemClock
import com.google.android.accessibility.utils.NikaDiag
import java.util.concurrent.ConcurrentHashMap

/**
 * Nika 859: "Quick start of speech". The silence that engines put before the first word is left out, and the short phrases
 * that are said again and again ("button", "back", the names of apps) are played from the memory, without the engine. The
 * phrases are only in the memory and only for some minutes. Also the diary gets how long the first sound took, without texts.
 */
object NikaFastSpeech {
  /** The name begins as those of "Bluetooth does not fall asleep", so a change of it is noticed there too. */
  const val PREF = "nika_pl_bt_fast_start"

  @Volatile @JvmField var on = false

  // ------------------------------------------------------------------ the silence before the first word

  /** Quieter than this is silence. */
  private const val QUIET = 0.004f

  /**
   * How many of the [frames] of stereo sound to leave out: the silence at the beginning, but not more than [most], and
   * [before] frames stay before the first sound so that it is not cut.
   */
  @JvmStatic
  fun leadingSilence(frames: FloatArray, most: Int, before: Int): Int {
    val n = frames.size / 2
    var i = 0
    while (i < n && i < most && Math.abs(frames[2 * i]) < QUIET && Math.abs(frames[2 * i + 1]) < QUIET) i++
    return if (i == n || i == most) i else Math.max(0, i - before)
  }

  // ------------------------------------------------------------------ the prepared phrases

  /** The phrases in the memory: the least used one goes first. */
  class Store(private val most: Int, private val life: Long) {
    private class Sound(val frames: FloatArray, val at: Long)

    private val sounds = LinkedHashMap<String, Sound>(32, 0.75f, true)
    private val said = object : LinkedHashMap<String, Int>(64, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?) = size > 300
    }
    private var size = 0

    @Synchronized
    fun get(key: String, now: Long): FloatArray? {
      val s = sounds[key] ?: return null
      if (now - s.at > life) {
        size -= s.frames.size
        sounds.remove(key)
        return null
      }
      return s.frames
    }

    /** Whether the phrase was said before, so that it is worth keeping. */
    @Synchronized
    fun again(key: String): Boolean {
      val n = (said[key] ?: 0) + 1
      said[key] = n
      return n >= 2
    }

    @Synchronized
    fun put(key: String, frames: FloatArray, now: Long) {
      if (frames.isEmpty() || frames.size > most / 4) return
      sounds.remove(key)?.let { size -= it.frames.size }
      sounds[key] = Sound(frames, now)
      size += frames.size
      val i = sounds.entries.iterator()
      while (size > most && i.hasNext()) {
        size -= i.next().value.frames.size
        i.remove()
      }
    }

    @Synchronized
    fun clear() {
      sounds.clear()
      said.clear()
      size = 0
    }
  }

  /** 3 million numbers are 12 MB, about 30 seconds of speech. */
  @JvmField val store = Store(3_000_000, 15 * 60_000L)

  /** Only short phrases without numbers: the time or the charge would never be the same. One letter may be typing. */
  @JvmStatic
  fun worth(text: CharSequence): Boolean = text.length in 2..40 && text.none { it.isDigit() }

  // ------------------------------------------------------------------ how long the first sound took

  private class Asked(val at: Long, val way: String)

  private val asked = ConcurrentHashMap<String, Asked>()

  @JvmStatic
  fun asked(id: String?, way: String) {
    if (id == null) return
    if (asked.size > 50) asked.clear()
    asked[id] = Asked(SystemClock.uptimeMillis(), way)
  }

  @JvmStatic
  fun heard(id: String?) {
    val a = asked.remove(id ?: return) ?: return
    NikaDiag.log("tts", "the first sound after " + (SystemClock.uptimeMillis() - a.at) + " ms, " + a.way)
  }

  // ------------------------------------------------------------------ the quick way after a trouble

  private var until = 0L
  private var times = 0

  /** The quick way of the sound is off for a while; each next time for longer. Before 859 it was off until Nika started anew. */
  @JvmStatic
  @Synchronized
  fun trouble(why: String) {
    times++
    val rest = Math.min(30_000L shl Math.min(times - 1, 5), 10 * 60_000L)
    until = SystemClock.uptimeMillis() + rest
    NikaDiag.log("tts", "the quick way of the sound is off for " + rest / 1000 + " s: " + why)
  }

  /** Whether the quick way may be tried again. An engine that never manages it is left alone until Nika starts anew. */
  @JvmStatic @Synchronized fun rested(): Boolean = times < 6 && SystemClock.uptimeMillis() >= until
}
