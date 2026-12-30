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

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.FaceDetector
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.OrientationEventListener
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.ask.NikaAskBeep
import com.google.android.accessibility.talkback.ask.NikaAskCamera
import com.google.android.accessibility.talkback.ask.NikaAskSpeak
import com.google.android.accessibility.talkback.ask.NikaAskStore
import java.util.concurrent.Executors

/**
 * SmartKey Lite 43: a light photo with hints. The camera says when it is dark, where the face is, nearer or farther, and
 * when the phone leans. No video, no objects and no internet, so it stays light. Everything works from the keys: the
 * center key takes the photo, 3 changes the camera when there are two, 0 says the keys.
 */
class NikaLitePhoto : Activity() {

  companion object {
    /** The value of the action for the gestures and the keys. It must never change once released. */
    const val ACTION = "nika_lite_photo"

    private const val PREFS = "nika_lite_photo"
    private const val PREF_FRONT = "front"
    private const val PREF_TOLD = "keys_told"

    private const val FRONT = 1
    private const val BACK = 2

    @Volatile private var keysOn = false
    @Volatile private var lensCache = -1

    /** Which cameras the phone has: [FRONT] and [BACK] as bits, 0 for none. */
    @JvmStatic
    fun lenses(c: Context): Int {
      if (lensCache >= 0) return lensCache
      var bits = 0
      try {
        val m = c.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
        for (id in m.cameraIdList) {
          bits =
            bits or
              when (m.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.LENS_FACING)) {
                android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT -> FRONT
                else -> BACK
              }
        }
      } catch (e: Exception) {
        return 0
      }
      lensCache = bits
      return bits
    }

    /** A phone without a camera does not show the action at all. */
    @JvmStatic fun hasCamera(c: Context): Boolean = lenses(c) != 0

    @JvmStatic
    fun open(c: Context) {
      if (!hasCamera(c)) {
        NikaAskSpeak.say(c, R.string.nika_lite43_no_cam)
        return
      }
      try {
        c.startActivity(Intent(c, NikaLitePhoto::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      } catch (e: RuntimeException) {
        NikaAskSpeak.say(c, R.string.nika_lite43_no_cam)
      }
    }

    private fun passes(code: Int): Boolean =
      code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER ||
        code == KeyEvent.KEYCODE_CAMERA || code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_0 ||
        code == KeyEvent.KEYCODE_3

    /** While the photo is open, its keys go to it and not to the actions that the keys have in Nika. */
    @JvmStatic fun passKey(e: KeyEvent): Boolean = keysOn && passes(e.keyCode)
  }

  private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "nika-lite-photo").apply { isDaemon = true } }
  private lateinit var status: TextView
  private var other: Button? = null
  private var camera: NikaAskCamera? = null
  private var turn: OrientationEventListener? = null
  private val talker = FaceLogic.Talker()
  @Volatile private var phone = -1
  @Volatile private var tilt: Float? = null
  @Volatile private var front = false
  @Volatile private var busy = false
  @Volatile private var looking = false
  @Volatile private var lookedAt = 0L
  private var noFaceAt = -100_000L

  private fun prefs() = getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  override fun onCreate(saved: Bundle?) {
    super.onCreate(saved)
    val box = LinearLayout(this)
    box.orientation = LinearLayout.VERTICAL
    box.gravity = Gravity.CENTER_HORIZONTAL
    val pad = (16 * resources.displayMetrics.density).toInt()
    box.setPadding(pad, pad, pad, pad)
    status = TextView(this)
    status.textSize = 20f
    status.isFocusable = true
    status.text = getString(R.string.nika_lite43_photo_title)
    box.addView(status)
    val shot = Button(this)
    shot.text = getString(R.string.nika_lite43_take)
    shot.setOnClickListener { take() }
    box.addView(shot)
    if (lenses(this) == (FRONT or BACK)) {
      val b = Button(this)
      b.text = getString(R.string.nika_lite43_other)
      b.setOnClickListener { switch() }
      box.addView(b)
      other = b
    }
    setContentView(box)
    turn =
      object : OrientationEventListener(this) {
        override fun onOrientationChanged(o: Int) {
          if (o < 0) {
            tilt = null
            return
          }
          val n = FaceLogic.nearest(o)
          phone = n
          var d = (o - n).toFloat()
          if (d > 180) d -= 360f
          if (d < -180) d += 360f
          tilt = d
          camera?.held = n
        }
      }
    front =
      when (lenses(this)) {
        FRONT -> true
        BACK -> false
        else -> prefs().getBoolean(PREF_FRONT, false)
      }
    if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
    } else {
      start()
    }
  }

  override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) start()
    else {
      NikaAskSpeak.say(this, R.string.nika_lite43_cam_denied)
      finish()
    }
  }

  override fun onResume() {
    super.onResume()
    try {
      turn?.enable()
    } catch (e: RuntimeException) {
      // no sensor: no hint about leaning
    }
    if (camera == null && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) start()
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    keysOn = hasFocus
    if (hasFocus && !prefs().getBoolean(PREF_TOLD, false)) {
      prefs().edit().putBoolean(PREF_TOLD, true).apply()
      status.postDelayed({ if (!isFinishing) tell(keysText()) }, 1200L)
    }
  }

  override fun onPause() {
    keysOn = false
    turn?.disable()
    stop()
    super.onPause()
  }

  override fun onDestroy() {
    keysOn = false
    stop()
    worker.shutdown()
    super.onDestroy()
  }

  override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
    if (passes(keyCode)) {
      if (event == null || event.repeatCount == 0) {
        when (keyCode) {
          KeyEvent.KEYCODE_0 -> tell(keysText())
          KeyEvent.KEYCODE_3 -> if (other != null) switch() else tell(getString(R.string.nika_lite43_one_cam))
          else -> take()
        }
      }
      return true
    }
    return super.onKeyDown(keyCode, event)
  }

  override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean = if (passes(keyCode)) true else super.onKeyUp(keyCode, event)

  private fun keysText(): String =
    getString(if (other != null) R.string.nika_lite43_keys_two else R.string.nika_lite43_keys_one)

  // ------------------------------------------------------------------ the camera

  private fun start() {
    if (camera != null) return
    val c =
      NikaAskCamera(
        applicationContext,
        object : NikaAskCamera.Listener {
          override fun onFrame(jpeg: ByteArray) {}

          override fun onDark() {}

          override fun onProblem(message: String) {
            // The text of the problem stays out of the log and the speech: it may name the camera of the phone.
            runOnUiThread { if (camera != null) tell(getString(R.string.nika_lite43_cam_fail)) }
          }
        },
      )
    c.front = front
    c.held = phone
    c.onLuma = { y, w, h, sensor -> look(c, y, w, h, sensor) }
    camera = c
    talker.reset()
    c.open { ok ->
      runOnUiThread {
        if (camera !== c) return@runOnUiThread
        if (!ok) {
          tell(getString(R.string.nika_lite43_cam_fail))
          stop()
        } else {
          status.text = getString(if (c.isFront) R.string.nika_lite43_front else R.string.nika_lite43_back)
        }
      }
    }
  }

  private fun stop() {
    val c = camera ?: return
    camera = null
    c.onLuma = null
    try {
      c.close()
    } catch (e: RuntimeException) {
      // already closed
    }
  }

  private fun switch() {
    if (busy) return
    front = !front
    prefs().edit().putBoolean(PREF_FRONT, front).apply()
    stop()
    noFaceAt = -100_000L
    start()
    tell(getString(if (front) R.string.nika_lite43_front else R.string.nika_lite43_back))
  }

  /** On the thread of the camera, a few times a second: one small gray picture. A weak phone looks twice a second. */
  private fun look(c: NikaAskCamera, y: ByteArray, w: Int, h: Int, sensor: Int) {
    val now = SystemClock.elapsedRealtime()
    if (busy || looking || camera !== c || now - lookedAt < 450L) return
    looking = true
    lookedAt = now
    worker.execute {
      try {
        val k = Math.max(1, w / 320)
        val (g, gw, gh) = turnGray(y, w, h, FaceLogic.sensorTurn(sensor, c.isFront, if (phone < 0) 0 else phone), k)
        val faces = find(g, gw, gh).map { f -> FaceLogic.Face(if (c.isFront) 1 - f[0] else f[0], f[1], f[2]) }
        val hint = FaceLogic.hint(faces, light(y), tilt, !c.isFront)
        runOnUiThread { if (camera === c && !busy) judge(faces, hint) }
      } catch (e: RuntimeException) {
        // one picture less
      } catch (e: OutOfMemoryError) {
        // a weak phone: no hint this time, Nika goes on
      } finally {
        looking = false
      }
    }
  }

  private fun judge(faces: List<FaceLogic.Face>, hint: String) {
    val now = SystemClock.elapsedRealtime()
    val say = talker.next(faces, hint, now) ?: return
    if (say.what == FaceLogic.NO_FACE) {
      // Not every photo is of a person: "no face" is said once, and again only after a while.
      if (now - noFaceAt < 20_000L) return
      noFaceAt = now
    } else noFaceAt = -100_000L
    val text = word(say)
    if (text.isEmpty()) return
    status.text = text
    tell(text)
  }

  private fun word(s: FaceLogic.Say): String =
    when (s.what) {
      FaceLogic.COUNT -> if (s.count == 1) getString(R.string.nika_853_face_one) else getString(R.string.nika_853_face_count, s.count)
      FaceLogic.NO_FACE -> getString(R.string.nika_853_face_none)
      FaceLogic.LEFT -> getString(R.string.nika_853_face_left)
      FaceLogic.RIGHT -> getString(R.string.nika_853_face_right)
      FaceLogic.UP -> getString(R.string.nika_853_face_up)
      FaceLogic.DOWN -> getString(R.string.nika_853_face_down)
      FaceLogic.UP_LEFT -> getString(R.string.nika_8533_face_up_left)
      FaceLogic.UP_RIGHT -> getString(R.string.nika_8533_face_up_right)
      FaceLogic.DOWN_LEFT -> getString(R.string.nika_8533_face_down_left)
      FaceLogic.DOWN_RIGHT -> getString(R.string.nika_8533_face_down_right)
      FaceLogic.CLOSER -> getString(R.string.nika_853_face_closer)
      FaceLogic.FARTHER -> getString(R.string.nika_853_face_farther)
      FaceLogic.LEVEL -> getString(R.string.nika_853_face_level)
      FaceLogic.DARK -> getString(R.string.nika_853_face_dark)
      FaceLogic.GOOD -> getString(R.string.nika_853_face_good)
      else -> ""
    }

  // ------------------------------------------------------------------ the photo

  private fun take() {
    val c = camera
    if (c == null || busy) {
      if (c == null) tell(getString(R.string.nika_lite43_cam_fail))
      return
    }
    busy = true
    NikaAskBeep.play(3)
    status.text = getString(R.string.nika_lite43_taking)
    worker.execute {
      val bytes = try { c.photo(3000L) } catch (e: RuntimeException) { null }
      val where = if (bytes == null) null else NikaAskStore.saveImage(applicationContext, bytes, "image/jpeg", "photo")
      runOnUiThread {
        busy = false
        talker.hush(SystemClock.elapsedRealtime(), 2500L)
        // Android 10 and newer keep the photo in the gallery; older ones in the own folder of Nika, without new permissions.
        val text =
          when {
            where == null -> getString(R.string.nika_lite43_not_saved)
            where.startsWith("Pictures/") -> getString(R.string.nika_lite43_saved)
            else -> getString(R.string.nika_lite43_saved_old)
          }
        status.text = text
        if (where != null) NikaAskBeep.play(1)
        tell(text)
      }
    }
  }

  private fun tell(text: String) {
    NikaAskSpeak.say(text)
  }

  // ------------------------------------------------------------------ faces, with the finder that Android has

  /** The gray picture turned clockwise by [deg] and made smaller by [k]. Gives the picture with its width and height. */
  private fun turnGray(y: ByteArray, w: Int, h: Int, deg: Int, k: Int): Triple<ByteArray, Int, Int> {
    val sw = w / k
    val sh = h / k
    val d = ((deg % 360) + 360) % 360
    val ow = if (d == 90 || d == 270) sh else sw
    val oh = if (d == 90 || d == 270) sw else sh
    val out = ByteArray(ow * oh)
    for (yy in 0 until sh) for (xx in 0 until sw) {
      val i = (yy * k) * w + xx * k
      if (i >= y.size) continue
      val (nx, ny) =
        when (d) {
          90 -> Pair(sh - 1 - yy, xx)
          180 -> Pair(sw - 1 - xx, sh - 1 - yy)
          270 -> Pair(yy, sw - 1 - xx)
          else -> Pair(xx, yy)
        }
      out[ny * ow + nx] = y[i]
    }
    return Triple(out, ow, oh)
  }

  /** Faces in an upright gray picture: the middle and the width, in parts of the picture. Nothing is kept. */
  private fun find(gray: ByteArray, w: Int, h: Int): List<FloatArray> {
    val ew = w and 1.inv()
    if (ew < 40 || h < 40) return emptyList()
    val px = IntArray(ew * h)
    for (yy in 0 until h) for (xx in 0 until ew) {
      val g = gray[yy * w + xx].toInt() and 255
      px[yy * ew + xx] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
    }
    val argb = Bitmap.createBitmap(px, ew, h, Bitmap.Config.ARGB_8888)
    val bmp = argb.copy(Bitmap.Config.RGB_565, false)
    argb.recycle()
    try {
      val found = arrayOfNulls<FaceDetector.Face>(5)
      val n = FaceDetector(bmp.width, bmp.height, 5).findFaces(bmp, found)
      val out = ArrayList<FloatArray>()
      val p = android.graphics.PointF()
      for (i in 0 until n) {
        val f = found[i] ?: continue
        if (f.confidence() < FaceDetector.Face.CONFIDENCE_THRESHOLD) continue
        f.getMidPoint(p)
        out.add(floatArrayOf(p.x / bmp.width, p.y / bmp.height, (f.eyesDistance() * 2.5f) / bmp.width))
      }
      return out
    } finally {
      bmp.recycle()
    }
  }

  /** The middle brightness of a gray picture, every 8th point. */
  private fun light(y: ByteArray): Float {
    var s = 0L
    var n = 0
    var i = 0
    while (i < y.size) {
      s += y[i].toInt() and 255
      n++
      i += 8
    }
    return if (n == 0) 0f else s.toFloat() / n
  }
}
