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

import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.Performance
import com.google.android.accessibility.utils.output.FeedbackItem
import com.google.android.accessibility.utils.output.SpeechController

/** Nika SmartKey 122: helpers for the descriptions: the item in focus, a press, a picture for another app. */
object NikaQuickActions {
  private const val MAX_NODES = 3000

  internal fun say(service: TalkBackService, text: String) {
    service.speechController.speak(
      text,
      SpeechController.QUEUE_MODE_FLUSH_ALL,
      FeedbackItem.FLAG_NO_HISTORY or FeedbackItem.FLAG_FORCE_FEEDBACK_ALL,
      null,
      Performance.EVENT_ID_UNTRACKED,
    )
  }

  /** The visible nodes of [root]. */
  internal fun nodes(root: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> {
    val result = ArrayList<AccessibilityNodeInfo>()
    val stack = ArrayDeque<AccessibilityNodeInfo>()
    if (root != null) stack.add(root)
    var seen = 0
    while (stack.isNotEmpty() && seen < MAX_NODES) {
      val n = stack.removeLast()
      seen++
      if (n.isVisibleToUser) result.add(n)
      for (i in n.childCount - 1 downTo 0) n.getChild(i)?.let { stack.add(it) }
    }
    return result
  }

  /** The press of the node itself, of its parent, or a touch on its middle. */
  internal fun press(service: TalkBackService, node: AccessibilityNodeInfo): Boolean {
    var target: AccessibilityNodeInfo? = node
    var up = 0
    while (target != null && !target.isClickable && up < 4) {
      target = target.parent
      up++
    }
    if (target != null && target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
    if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
    val r = Rect()
    node.getBoundsInScreen(r)
    if (r.isEmpty) return false
    val path = Path()
    path.moveTo(r.exactCenterX(), r.exactCenterY())
    val stroke = GestureDescription.StrokeDescription(path, 0L, 50L)
    return NikaV129Actions.dispatchOwn(service, GestureDescription.Builder().addStroke(stroke).build(), null, null)
  }

  internal fun focused(service: TalkBackService): AccessibilityNodeInfo? {
    for (w in service.windows) {
      w.root?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.let { return it }
    }
    return null
  }

  /** Gives the picture to [app], or shows the list "Share" when it is empty. */
  internal fun share(service: TalkBackService, picture: android.graphics.Bitmap, app: String): Boolean {
    try {
      val folder = service.externalCacheDir ?: return false
      val dir = java.io.File(folder, "nika-share")
      dir.mkdirs()
      val file = java.io.File(dir, "nika-item.png")
      java.io.FileOutputStream(file).use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
      val uri = androidx.core.content.FileProvider.getUriForFile(service, service.packageName + ".providers.FileProvider", file)
      val send =
        Intent(Intent.ACTION_SEND)
          .setType("image/png")
          .putExtra(Intent.EXTRA_STREAM, uri)
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      send.clipData = android.content.ClipData.newRawUri("", uri)
      NikaShareShot.send(service, send, app)
      return true
    } catch (e: Exception) {
      NikaDiag.log("quick", "the picture was not shared: $e")
      return false
    }
  }
}
