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

import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.talkback.macros.NikaAutoStart
import com.google.android.accessibility.utils.NikaDiag

/**
 * Nika 863: an item that takes only a real touch (the reactions of Telegram) was pressed by its middle, and when the floating
 * button of the accessibility settings lay over it, the button got the touch and turned Nika off. Now the touch goes to a part
 * of the item that is not covered; when all of it is covered, Nika says so.
 */
object NikaCovered {
  private const val SYSTEM = "com.android.systemui"

  /** Pure: a place in [item] outside [cover], in the middle of its widest free side; null when there is none. */
  fun free(item: Rect, cover: Rect, least: Int): Point? {
    val sides =
      listOf(
        Rect(item.left, item.top, minOf(item.right, cover.left), item.bottom),
        Rect(maxOf(item.left, cover.right), item.top, item.right, item.bottom),
        Rect(item.left, item.top, item.right, minOf(item.bottom, cover.top)),
        Rect(item.left, maxOf(item.top, cover.bottom), item.right, item.bottom),
      )
    val best = sides.filter { it.right - it.left >= least && it.bottom - it.top >= least }.maxByOrNull { minOf(it.right - it.left, it.bottom - it.top) } ?: return null
    return Point((best.left + best.right) / 2, (best.top + best.bottom) / 2)
  }

  /** True when the press was done here (or cannot be done), false when nothing lies over the item. */
  @JvmStatic
  fun press(service: TalkBackService?, node: AccessibilityNodeInfo?): Boolean {
    if (service == null || node == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    return try {
      val item = Rect()
      node.getBoundsInScreen(item)
      if (item.isEmpty) return false
      val cover = cover(service, node.windowId, item) ?: return false
      val least = (12 * service.resources.displayMetrics.density).toInt()
      val p = free(item, cover, least)
      NikaDiag.log("click", "the floating button of the phone lies over the item; a free place: " + (p != null))
      if (p == null) NikaQuickActions.say(service, service.getString(R.string.nika_863_covered))
      else NikaScreenTargets.tap(service, p.x.toFloat(), p.y.toFloat())
      true
    } catch (e: RuntimeException) {
      false
    }
  }

  // Nika 864: the same button under the focus of Nika.
  private const val CONFIRM_MS = 8000L
  private const val FEW = 12
  private var warnedAt = 0L

  /**
   * Pure: this is the button of the phone that turns Nika off: a list in a window of the system, or (on phones that draw it
   * otherwise) the only thing in its window, [size] items at most [FEW].
   */
  fun isOffButton(pkg: String?, parents: List<String?>, text: String?, names: List<String>, size: Int = Int.MAX_VALUE): Boolean {
    if (pkg != SYSTEM || text.isNullOrBlank()) return false
    if (parents.none { it?.endsWith("RecyclerView") == true } && size > FEW) return false
    val t = text.trim().lowercase()
    return names.any { n -> n.isNotBlank() && n.trim().lowercase().let { t == it || t.startsWith("$it,") || t.startsWith("$it.") } }
  }

  /** Pure: the press at [now] is the second one, so it goes on. */
  fun confirmed(warned: Long, now: Long): Boolean = warned > 0 && now - warned in 0..CONFIRM_MS

  /** The first double tap on the floating button only warns that it turns Nika off; the second one does it. */
  @JvmStatic
  fun askFirst(service: TalkBackService?, node: AccessibilityNodeInfo?): Boolean {
    if (service == null || node == null || node.packageName?.toString() != SYSTEM) return false
    return try {
      val parents = ArrayList<String?>()
      var p = node.parent
      while (p != null && parents.size < 3) {
        parents.add(p.className?.toString())
        p = p.parent
      }
      val text = node.contentDescription?.toString()?.ifBlank { null } ?: node.text?.toString()
      val size = node.window?.root?.let { size(it, 0) } ?: 0
      if (!isOffButton(SYSTEM, parents, text, names(service), size)) {
        // The names stay out of the diary; the shape is enough to see why it was not taken for the button.
        NikaDiag.log("click", "an item of the system: parents " + parents.joinToString { it?.substringAfterLast('.') ?: "?" } + ", items in the window " + size)
        return false
      }
      val now = android.os.SystemClock.uptimeMillis()
      if (confirmed(warnedAt, now)) {
        warnedAt = 0L
        NikaDiag.log("click", "the floating button: turned off by the second double tap")
        // The person wants it: Nika does not turn herself on again.
        NikaAutoStart.userTurnedOff(service)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (TalkBackService.getInstance() === service) NikaAutoStart.stayedOn(service) }, 6000L)
        return false
      }
      warnedAt = now
      NikaDiag.log("click", "the floating button: asked before turning off")
      NikaQuickActions.say(service, service.getString(R.string.nika_864_off_ask))
      true
    } catch (e: RuntimeException) {
      false
    }
  }

  /** The items of the window, counted up to a few more than [FEW]. */
  private fun size(n: AccessibilityNodeInfo, before: Int): Int {
    var c = before + 1
    for (i in 0 until n.childCount) {
      if (c > FEW) return c
      c = n.getChild(i)?.let { size(it, c) } ?: c
    }
    return c
  }

  private fun names(service: TalkBackService): List<String> {
    val pm = service.packageManager
    val own = try {
      service.serviceInfo?.resolveInfo?.loadLabel(pm)?.toString()
    } catch (e: RuntimeException) {
      null
    }
    return listOfNotNull(own, service.applicationInfo.loadLabel(pm).toString(), "Nika", "Ніка", "Ника")
  }

  private fun cover(service: TalkBackService, window: Int, item: Rect): Rect? {
    val all = service.windows ?: return null
    val layer = all.firstOrNull { it.id == window }?.layer ?: return null
    for (w in all) {
      if (w.layer <= layer || w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD || w.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
      val root = w.root ?: continue
      if (root.packageName?.toString() != SYSTEM) continue
      find(root, item, 0)?.let { return it }
    }
    return null
  }

  /** The floating button is a small list in a window of the system that is as large as the screen. */
  private fun find(n: AccessibilityNodeInfo, item: Rect, depth: Int): Rect? {
    val r = Rect()
    n.getBoundsInScreen(r)
    if (n.className?.toString()?.endsWith("RecyclerView") == true && n.isVisibleToUser && r.contains(item.centerX(), item.centerY())) return r
    if (depth > 6) return null
    for (i in 0 until n.childCount) n.getChild(i)?.let { c -> find(c, item, depth + 1)?.let { return it } }
    return null
  }
}
