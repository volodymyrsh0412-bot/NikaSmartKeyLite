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

/**
 * Nika 853: the hints for a face in the picture. No Android here, so all the turns of the phone are tested.
 *
 * The places are in the "view": the picture as the person sees it, upright by gravity, from 0 to 1, x to the right and y
 * down. The front camera shows a mirror, so the view of the front camera is mirrored too: then left in the view is left for
 * the person holding the phone. The phone goes where the face is: a face on the left of the view means "phone to the left".
 */
object FaceLogic {
  const val NONE = ""
  const val DARK = "dark"
  const val NO_FACE = "noface"
  const val COUNT = "count"
  const val LEFT = "left"
  const val RIGHT = "right"
  const val UP = "up"
  const val DOWN = "down"
  // Nika 853: a face off in both ways gets one hint for both, so the sides are heard too.
  const val UP_LEFT = "up_left"
  const val UP_RIGHT = "up_right"
  const val DOWN_LEFT = "down_left"
  const val DOWN_RIGHT = "down_right"
  const val CLOSER = "closer"
  const val FARTHER = "farther"
  const val LEVEL = "level"
  const val GOOD = "good"

  /** A face: its middle in the view and its width in parts of the width of the view. */
  class Face(val x: Float, val y: Float, val size: Float)

  /** Turns a point of a picture clockwise by [deg] (0, 90, 180, 270), as the picture itself is turned. */
  fun turnCw(x: Float, y: Float, deg: Int): FloatArray =
    when (((deg % 360) + 360) % 360) {
      90 -> floatArrayOf(1 - y, x)
      180 -> floatArrayOf(1 - x, 1 - y)
      270 -> floatArrayOf(y, 1 - x)
      else -> floatArrayOf(x, y)
    }

  /** The angle of the phone from the sensor of orientation (0, 90, 180, 270), or -1 when it lies flat. */
  fun nearest(orientation: Int): Int = if (orientation < 0) -1 else ((orientation + 45) / 90 * 90) % 360

  /**
   * How much the picture of a camera's sensor is turned clockwise to be upright, as the usual formula of Android for the
   * photos: the back camera adds the turn of the phone, the front one takes it away.
   */
  fun sensorTurn(sensorDeg: Int, front: Boolean, phoneDeg: Int): Int {
    val o = if (phoneDeg < 0) 0 else phoneDeg
    return if (front) ((sensorDeg - o) % 360 + 360) % 360 else (sensorDeg + o) % 360
  }

  /** A point of the picture of the sensor in the view. The front camera's view is a mirror. */
  fun sensorToView(u: Float, v: Float, sensorDeg: Int, front: Boolean, phoneDeg: Int): FloatArray {
    val p = turnCw(u, v, sensorTurn(sensorDeg, front, phoneDeg))
    if (front) p[0] = 1 - p[0]
    return p
  }

  /** Nika 856: the other way: a point of the view in the picture of the sensor. */
  fun viewToSensor(x: Float, y: Float, sensorDeg: Int, front: Boolean, phoneDeg: Int): FloatArray =
    turnCw(if (front) 1 - x else x, y, 360 - sensorTurn(sensorDeg, front, phoneDeg))

  /**
   * A point of the screen as it is drawn now (the screenshot) in the view, upright by gravity. [displayDeg] is how the
   * screen is turned (Surface rotation times 90), [phoneDeg] how the phone is turned by the sensor (-1 when flat). When the
   * screen turns with the phone they cancel out; with a locked screen the top of the screen may point to a side.
   */
  fun screenToView(x: Float, y: Float, displayDeg: Int, phoneDeg: Int): FloatArray {
    if (phoneDeg < 0) return floatArrayOf(x, y)
    return turnCw(x, y, (phoneDeg + displayDeg) % 360)
  }

  /** Limits of the size of one face in a selfie, in parts of the width of the view. */
  const val SMALL = 0.26f
  const val BIG = 0.62f
  const val OFF = 0.14f
  /** The sides are said sooner than up and down: they were heard too seldom. */
  const val OFF_X = 0.10f

  /** One hint for a face off to [left] or right and [up] or down. */
  fun both(up: Boolean, left: Boolean): String = if (up) (if (left) UP_LEFT else UP_RIGHT) else if (left) DOWN_LEFT else DOWN_RIGHT

  /**
   * The most important hint now. [light] is the middle brightness from 0 to 255, or a negative number when unknown;
   * [tilt] is how far the phone leans to a side, in degrees, or null. [group] asks for all faces in the picture (the back
   * camera, several people): then the size of a face does not matter, only that all of them are inside.
   */
  fun hint(faces: List<Face>, light: Float, tilt: Float?, group: Boolean = false): String {
    if (light in 0f..40f) return DARK
    if (faces.isEmpty()) return NO_FACE
    val l = faces.minOf { it.x - it.size / 2 }
    val r = faces.maxOf { it.x + it.size / 2 }
    val t = faces.minOf { it.y - it.size * 0.65f }
    val b = faces.maxOf { it.y + it.size * 0.65f }
    if (group || faces.size > 1) {
      // A face cut by an edge: the phone goes to that edge.
      val cutL = l < 0.01f
      val cutR = r > 0.99f
      val cutT = t < 0.01f
      val cutB = b > 0.99f
      if ((cutL && cutR) || (cutT && cutB)) return FARTHER
      if ((cutL || cutR) && (cutT || cutB)) return both(cutT, cutL)
      if (cutL || cutR || cutT || cutB) {
        val sx = if (cutL || cutR) 1f else 0f
        val sy = if (cutT || cutB) 1f else 0f
        return if (sx >= sy) (if (cutL) LEFT else RIGHT) else if (cutT) UP else DOWN
      }
    }
    val cx = (l + r) / 2
    val cy = (t + b) / 2
    val dx = cx - 0.5f
    val dy = cy - 0.5f
    val offX = Math.abs(dx) > OFF_X
    val offY = Math.abs(dy) > OFF
    if (offX && offY) return both(dy < 0, dx < 0)
    if (offX) return if (dx < 0) LEFT else RIGHT
    if (offY) return if (dy < 0) UP else DOWN
    if (!group && faces.size == 1) {
      val s = faces[0].size
      if (s < SMALL) return CLOSER
      if (s > BIG) return FARTHER
    }
    if (tilt != null && Math.abs(tilt) > 12f) return LEVEL
    return NONE
  }

  /** What to say: a hint and, for [COUNT], the number of faces. */
  class Say(val what: String, val count: Int = 0)

  /**
   * One hint at a time: not more often than once in 1.5 seconds, the same one again only after 4. A new hint replaces the
   * old one (it is said with the old one cut off), so nothing waits in a queue. "Good" comes when the face is in the middle,
   * of the right size and nearly still for about a second.
   */
  class Talker(private val gap: Long = 1500L, private val same: Long = 4000L, private val still: Long = 1000L) {
    private var last = NONE
    private var at = -100_000L
    private var count = -1
    private var seenCount = -1
    private var seenTimes = 0
    private var goodFrom = -1L
    private var gx = 0f
    private var gy = 0f
    private var told = false

    /** Whether "Good" was said and the face is still good. */
    var ready = false
      private set

    fun reset() {
      last = NONE
      at = -100_000L
      count = -1
      seenCount = -1
      seenTimes = 0
      goodFrom = -1L
      told = false
      ready = false
    }

    /** Not to say anything for a while, for example after "no" to the photo. */
    fun hush(now: Long, ms: Long) {
      at = now + ms - gap
      goodFrom = -1L
      told = false
      ready = false
    }

    fun next(faces: List<Face>, hint: String, now: Long): Say? {
      // The number of faces is said when it changed and stayed so in two pictures.
      val n = faces.size
      if (n == seenCount) seenTimes++ else {
        seenCount = n
        seenTimes = 1
      }
      var say: Say? = null
      if (n != count && seenTimes >= 2 && n > 0 && hint != DARK) {
        if (now - at >= gap) {
          count = n
          last = COUNT
          at = now
          say = Say(COUNT, n)
        }
      } else if (n == 0 && seenTimes >= 2) count = 0
      if (hint != NONE) {
        goodFrom = -1L
        told = false
        ready = false
        if (say != null) return say
        if (now - at < gap) return null
        if (hint == last && now - at < same) return null
        last = hint
        at = now
        return Say(hint)
      }
      if (say != null) return say
      val cx = if (faces.isEmpty()) 0.5f else faces.sumOf { it.x.toDouble() }.toFloat() / faces.size
      val cy = if (faces.isEmpty()) 0.5f else faces.sumOf { it.y.toDouble() }.toFloat() / faces.size
      if (goodFrom < 0 || Math.abs(cx - gx) > 0.05f || Math.abs(cy - gy) > 0.05f) {
        goodFrom = now
        gx = cx
        gy = cy
        return null
      }
      if (!told && now - goodFrom >= still && now - at >= gap) {
        told = true
        ready = true
        last = GOOD
        at = now
        return Say(GOOD)
      }
      return null
    }
  }

  /**
   * In a video call the own picture is the small one at an edge. It is taken only when it is clearly smaller than the
   * other face and near an edge; otherwise nothing, because a wrong hint is worse than silence.
   */
  fun ownInCall(faces: List<Face>): Face? {
    if (faces.size < 2) return null
    val big = faces.maxByOrNull { it.size } ?: return null
    val small = faces.filter { it !== big }.minByOrNull { it.size } ?: return null
    if (small.size > big.size * 0.5f) return null
    val nearEdge = small.x < 0.3f || small.x > 0.7f || small.y < 0.3f || small.y > 0.7f
    return if (nearEdge) small else null
  }

  /** The words "yes" and "no" in the languages of Nika and the usual short ones. Null: not understood. */
  /**
   * Nika 853: which camera the person named: true for the front one, false for the back one, null when neither. The words
   * of the 15 languages; a word counts when it starts with one of the stems. The last camera word decides.
   */
  fun cameraWord(heard: String): Boolean? {
    val w = heard.lowercase().replace(Regex("[^\\p{L}\\s]"), " ").split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (w.isEmpty()) return null
    val frontStems =
      listOf(
        "передн", "фронтал", "селф", "пярэдн", "франтал", "front", "selfi", "przedn", "vorder", "vorne", "წინა", "სელფ", "priekin",
        "priekšēj", "priekse", "eesmi", "esikaam", "față", "fata", "frontal", "առջև", "սելֆ", "алдыңғ", "селфи",
      )
    val frontExact = setOf("ön", "öndeki", "önü")
    val backStems =
      listOf(
        "задн", "основн", "асноўн", "back", "rear", "main", "tyln", "główn", "glown", "hinter", "rück", "ruck", "haupt", "arka",
        "უკანა", "მთავარ", "galin", "pagrindin", "aizmugur", "galven", "tagum", "taga", "põhi", "pohi", "spate", "princip", "հետև",
        "հիմնակ", "arxa", "əsas", "esas", "артқ", "негізг",
      )
    val backExact = setOf("ana")
    for (x in w.reversed()) {
      if (x in frontExact || frontStems.any { x.startsWith(it) }) return true
      if (x in backExact || backStems.any { x.startsWith(it) }) return false
    }
    return null
  }

  fun yesNo(heard: String): Boolean? {
    val w = heard.lowercase().replace(Regex("[^\\p{L}\\s]"), " ").split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (w.isEmpty()) return null
    val yes = setOf("так", "да", "yes", "yeah", "yep", "ok", "okay", "окей", "tak", "ja", "evet", "დიახ", "კი", "taip", "jā", "jah", "da", "այո", "hə", "bəli", "иә")
    val no = setOf("ні", "нет", "не", "no", "nope", "nie", "nein", "hayır", "hayir", "არა", "ne", "nē", "ei", "nu", "ոչ", "yox", "жоқ", "жок")
    // The last word decides: "no, yes" means yes.
    for (x in w.reversed()) {
      if (x in yes) return true
      if (x in no) return false
    }
    return null
  }
}
