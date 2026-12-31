/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.focusmanagement

import android.graphics.Rect
import android.os.SystemClock
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.google.android.accessibility.utils.Filter
import com.google.android.accessibility.utils.NikaDiag

/**
 * Nika 863: what the swipes of one direction have already passed in a list. A message of Telegram is a view with parts (the
 * sender, the buttons) that are gone as soon as they leave the screen. When the swipe that scrolled started from such a part,
 * nothing told where the reading was, and the focus went to the first item on the screen: often the long message that had just
 * been read, still with its end on the screen. Now the search goes on after the last item that was already read.
 */
internal object NikaReadTrail {
  private const val SIZE = 12
  private const val KEEP_MS = 10 * 60 * 1000L

  /** [place]: the edge of the item toward the read side, as it was when the focus left it. */
  class Step(val id: Int, val text: Int, val place: Int, val at: Long)

  private val steps = ArrayDeque<Step>()
  private var direction = 0
  private var window = -1

  /**
   * Pure: whether an item of the screen is the one of [s]. A list uses its views again for new items, so the text must be the
   * same, and the item may only have moved the way the list scrolls: a view used again comes in from the other side.
   */
  fun same(s: Step, id: Int, text: Int, place: Int, forward: Boolean): Boolean =
    s.id == id && s.text == text && (if (forward) place <= s.place else place >= s.place)

  private fun textOf(n: AccessibilityNodeInfoCompat): Int = ((n.unwrap().text?.toString() ?: "") + "|" + (n.unwrap().contentDescription?.toString() ?: "")).hashCode()

  private fun placeOf(n: AccessibilityNodeInfoCompat, forward: Boolean): Int {
    val r = Rect()
    n.getBoundsInScreen(r)
    return if (forward) r.top else r.bottom
  }

  /** A swipe leaves [pivot]. */
  @JvmStatic
  fun leave(pivot: AccessibilityNodeInfoCompat?, searchDirection: Int, forward: Boolean) {
    if (pivot == null) return
    try {
      if (searchDirection != direction || pivot.unwrap().windowId != window) steps.clear()
      direction = searchDirection
      window = pivot.unwrap().windowId
      steps.addLast(Step(pivot.hashCode(), textOf(pivot), placeOf(pivot, forward), SystemClock.uptimeMillis()))
      while (steps.size > SIZE) steps.removeFirst()
    } catch (e: RuntimeException) {
      steps.clear()
    }
  }

  /** The last of the items of the list, in the order of reading, that was already read; null when there is none. */
  @JvmStatic
  fun lastRead(list: AccessibilityNodeInfoCompat, searchDirection: Int, forward: Boolean): AccessibilityNodeInfoCompat? {
    if (searchDirection != direction || list.unwrap().windowId != window || steps.isEmpty()) return null
    return try {
      val now = SystemClock.uptimeMillis()
      var best: AccessibilityNodeInfoCompat? = null
      var newest = -1
      for (i in 0 until list.unwrap().childCount) {
        val n = list.getChild(i) ?: continue
        if (!n.unwrap().isVisibleToUser) continue
        val id = n.hashCode()
        val text = textOf(n)
        val place = placeOf(n, forward)
        val at = steps.indexOfLast { now - it.at < KEEP_MS && same(it, id, text, place, forward) }
        if (at > newest) {
          newest = at
          best = n
        }
      }
      if (best != null) NikaDiag.log("nav", "after the scroll: on from the item that was already read")
      best
    } catch (e: RuntimeException) {
      null
    }
  }

  /** The filter without what these swipes have already passed. */
  @JvmStatic
  fun unread(filter: Filter<AccessibilityNodeInfoCompat>, forward: Boolean): Filter<AccessibilityNodeInfoCompat> {
    val passed = steps.toList()
    return object : Filter<AccessibilityNodeInfoCompat>() {
      override fun accept(node: AccessibilityNodeInfoCompat?): Boolean {
        if (node == null || !filter.accept(node)) return false
        val id = node.hashCode()
        if (passed.none { it.id == id }) return true
        val text = textOf(node)
        val place = placeOf(node, forward)
        return passed.none { same(it, id, text, place, forward) }
      }
    }
  }
}
