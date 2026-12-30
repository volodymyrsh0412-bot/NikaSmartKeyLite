/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.plus

import android.app.AlertDialog
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.text.InputType
import android.util.DisplayMetrics
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.widget.DialogUtils

/** Nika 852: the windows of the new functions over any app. */
internal object NikaPlusUi {
  fun context(service: TalkBackService): Context = ContextThemeWrapper(service, android.R.style.Theme_DeviceDefault_Dialog_Alert)

  fun show(d: AlertDialog): Boolean =
    try {
      d.window?.let { DialogUtils.setWindowTypeToDialog(it) }
      DialogUtils.nikaHide(d.window)
      d.show()
      true
    } catch (e: RuntimeException) {
      NikaDiag.log("plus", "the window was not shown: " + e.javaClass.simpleName)
      false
    }

  fun list(service: TalkBackService, title: String, names: List<String>, pick: (Int) -> Unit) =
    show(
      AlertDialog.Builder(context(service))
        .setTitle(title)
        .setItems(names.toTypedArray<CharSequence>()) { _, i -> pick(i) }
        .setNegativeButton(android.R.string.cancel, null)
        .create()
    )

  fun ask(service: TalkBackService, title: String, text: String?, yes: () -> Unit, no: (() -> Unit)? = null, yesText: Int = R.string.nika_pl_yes, noText: Int = R.string.nika_pl_no): AlertDialog {
    var done = false
    val d =
      AlertDialog.Builder(context(service))
        .setTitle(title)
        .setMessage(text)
        .setPositiveButton(yesText) { _, _ -> done = true; yes() }
        .setNegativeButton(noText) { _, _ -> done = true; no?.invoke() }
        .setOnDismissListener { if (!done) no?.invoke() }
        .create()
    show(d)
    return d
  }

  fun input(service: TalkBackService, title: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT, ok: (String) -> Unit) {
    val e = EditText(context(service))
    e.inputType = type
    e.setText(value)
    e.setSelection(e.text.length)
    show(
      AlertDialog.Builder(context(service))
        .setTitle(title)
        .setView(e)
        .setPositiveButton(android.R.string.ok) { _, _ -> ok(e.text.toString()) }
        .setNegativeButton(android.R.string.cancel, null)
        .create()
    )
  }

  @Suppress("DEPRECATION")
  fun screen(c: Context): Rect {
    val wm = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return Rect(wm.maximumWindowMetrics.bounds)
    val dm = DisplayMetrics()
    wm.defaultDisplay.getRealMetrics(dm)
    return Rect(0, 0, dm.widthPixels, dm.heightPixels)
  }

  /** A clear layer over the whole screen. */
  fun layer(service: TalkBackService, root: FrameLayout, focusable: Boolean = true) {
    val lp =
      WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
          (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE),
        PixelFormat.TRANSLUCENT,
      )
    lp.gravity = Gravity.TOP or Gravity.START
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }
    (service.getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(root, lp)
  }

  fun remove(service: Context, v: View) {
    try {
      (service.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeViewImmediate(v)
    } catch (e: RuntimeException) {
      // it is gone already
    }
  }
}
