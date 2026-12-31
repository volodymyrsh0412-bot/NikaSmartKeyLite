/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */

package com.google.android.accessibility.talkback.macros

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * Nika: own voice, synthesizer and volume for the notifications and for the talking clock. If nothing
 * was changed in the settings, the text goes to the normal speech of Nika.
 */
object NikaSideVoice {
  const val NOTIF = "notif"
  const val CLOCK = "clock"

  private val handler = Handler(Looper.getMainLooper())

  private class Slot(val engine: String, val voice: String) {
    var tts: TextToSpeech? = null
    var ready = false
    val texts = ArrayDeque<String>()
    /** Nika 867: the text that is read now, its id, since when the first one waits, how many times it was begun anew. */
    var now: String? = null
    var id = ""
    var waits = 0L
    var again = 0
    var starts = 0
  }

  /** Nika 867: the last touch or key of the person, and the last moment when the main voice spoke. */
  @Volatile private var personAt = 0L
  private var mainAt = 0L

  private val slots = HashMap<String, Slot>()
  private val failed = HashSet<String>()
  private var counter = 0

  private fun prefs(context: Context) = SharedPreferencesUtils.getSharedPreferences(context)

  @JvmStatic fun engine(context: Context, src: String): String = prefs(context).getString("nika_side_${src}_engine", "") ?: ""

  @JvmStatic fun voice(context: Context, src: String): String = prefs(context).getString("nika_side_${src}_voice", "") ?: ""

  @JvmStatic fun volume(context: Context, src: String): Int = prefs(context).getInt("nika_side_${src}_vol", 100).coerceIn(0, 100)

  @JvmStatic
  fun set(context: Context, src: String, engine: String?, voice: String?, volume: Int?) {
    val e = prefs(context).edit()
    if (engine != null) e.putString("nika_side_${src}_engine", engine)
    if (voice != null) e.putString("nika_side_${src}_voice", voice)
    if (volume != null) e.putInt("nika_side_${src}_vol", volume)
    e.apply()
    failed.remove(src)
  }

  @JvmStatic
  fun isCustom(context: Context, src: String): Boolean =
    engine(context, src).isNotEmpty() || voice(context, src).isNotEmpty() || volume(context, src) < 100

  /**
   * Version 144: an app records from the microphone now (the voice typing of the keyboard, a voice message, a call).
   * Then the notifications and the talking clock wait: they would get into the recording and mix with it.
   */
  @JvmStatic
  fun recordingNow(context: Context): Boolean =
    try {
      val am = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
      am.activeRecordingConfigurations.isNotEmpty() ||
        com.google.android.accessibility.utils.NikaSilence.dictating
    } catch (e: RuntimeException) {
      false
    }

  /** Speaks the text with the own voice. Returns false if the normal speech must do it. */
  @JvmStatic
  fun speak(context: Context, src: String, text: String, flush: Boolean): Boolean {
    try {
      if ((src == NOTIF || src == CLOCK) && text.isNotBlank() && recordingNow(context)) {
        com.google.android.accessibility.utils.NikaDiag.log("sidevoice", "silent while recording: " + src)
        return true
      }
      if (text.isBlank() || src in failed || !isCustom(context, src)) return false
      val app = context.applicationContext
      handler.post {
        try {
          speakNow(app, src, text, flush)
        } catch (e: Throwable) {
          failed.add(src)
        }
      }
      return true
    } catch (e: Throwable) {
      return false
    }
  }

  /** The person touched the screen or pressed a key: what the own voice reads now is over. */
  @JvmStatic
  fun person(context: Context) {
    personAt = SystemClock.uptimeMillis()
    if (slots.isEmpty()) return
    handler.post {
      if (NikaTurn.mode(context) != NikaTurn.WAIT) return@post
      for ((src, slot) in slots.entries.toList()) if (slot.now != null) drop(context.applicationContext, src, slot)
    }
  }

  private fun main() = com.google.android.accessibility.talkback.TalkBackService.getInstance()?.speechController

  /** How long the main voice has been silent; 0 while it speaks. */
  private fun mainQuietFor(): Long {
    val at = SystemClock.uptimeMillis()
    if (main()?.isSpeakingOrSpeechQueued == true) mainAt = at
    return at - mainAt
  }

  private fun speakNow(app: Context, src: String, text: String, flush: Boolean) {
    val engine = engine(app, src)
    val voice = voice(app, src)
    var slot = slots[src]
    if (slot == null || slot.engine != engine || slot.voice != voice) {
      slot?.tts?.shutdown()
      slot = Slot(engine, voice)
      slots[src] = slot
      slot.texts.add(text)
      open(app, src, slot)
      return
    }
    if (flush) {
      slot.texts.clear()
      slot.now = null
      slot.tts?.stop()
    }
    slot.texts.add(text)
    next(app, src, slot)
  }

  private fun open(app: Context, src: String, slot: Slot) {
    val listener =
      TextToSpeech.OnInitListener { status ->
        handler.post {
          if (slots[src] !== slot) return@post
          val tts = slot.tts
          if (status != TextToSpeech.SUCCESS || tts == null) {
            slot.tts?.shutdown()
            slot.tts = null
            // A phone that is just waking up refuses at once and answers a moment later.
            if (slot.starts++ < 2) {
              handler.postDelayed({ if (slots[src] === slot) open(app, src, slot) }, 700L * slot.starts)
              return@post
            }
            com.google.android.accessibility.utils.NikaDiag.log("sidevoice", "the own voice of " + src + " did not start")
            slots.remove(src)
            // It is asked again a minute later; until then the main voice speaks.
            failed.add(src)
            handler.postDelayed({ failed.remove(src) }, 60_000L)
            val service = com.google.android.accessibility.talkback.TalkBackService.getInstance() ?: return@post
            for (t in slot.texts) NikaVoiceCmds.say(service, t)
            return@post
          }
          try {
            tts.setAudioAttributes(
              AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            )
            if (slot.voice.isNotEmpty()) {
              tts.voices?.firstOrNull { it.name == slot.voice }?.let { tts.voice = it }
            } else if (slot.engine.isEmpty()) {
              // Only the volume is its own: it is the voice of Nika.
              main()?.failoverTts?.engineInstance?.voice?.let { tts.voice = it }
            }
          } catch (e: Throwable) {
            // the engine default stays
          }
          tts.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
              override fun onStart(id: String?) {}

              override fun onDone(id: String?) = ended(app, src, slot, id)

              @Deprecated("Deprecated in Java") override fun onError(id: String?) = ended(app, src, slot, id)
            }
          )
          slot.ready = true
          next(app, src, slot)
        }
      }
    val engine = slot.engine.ifEmpty { com.google.android.accessibility.utils.output.FailoverTextToSpeech.getSelectedEngine(app).orEmpty() }
    slot.tts = if (engine.isEmpty()) TextToSpeech(app, listener) else TextToSpeech(app, listener, engine)
  }

  private fun ended(app: Context, src: String, slot: Slot, id: String?) {
    handler.post {
      if (slot.now == null || slot.id != id) return@post
      slot.now = null
      slot.again = 0
      next(app, src, slot)
    }
  }

  private fun drop(app: Context, src: String, slot: Slot) {
    slot.now = null
    slot.again = 0
    try { slot.tts?.stop() } catch (e: RuntimeException) { /* skip */ }
    next(app, src, slot)
  }

  private fun next(app: Context, src: String, slot: Slot) {
    val tts = slot.tts ?: return
    if (!slot.ready || slot.now != null || slot.texts.isEmpty()) return
    // The main voice ends what it says first.
    val at = SystemClock.uptimeMillis()
    if (slot.waits == 0L) slot.waits = at
    val turn = NikaTurn.begin(NikaTurn.mode(app), mainQuietFor(), at - slot.waits)
    if (turn == NikaTurn.Do.WAIT) {
      handler.postDelayed({ if (slots[src] === slot) next(app, src, slot) }, 150L)
      return
    }
    slot.waits = 0L
    val text = slot.texts.removeFirst()
    counter++
    val id = "nika_side_" + counter
    slot.now = text
    slot.id = id
    val params = Bundle()
    params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume(app, src) / 100f * (if (turn == NikaTurn.Do.SPEAK_LOW) 0.35f else 1f))
    try {
      // The rate and the pitch are those of Nika.
      main()?.let {
        if (it.speechRate > 0f) tts.setSpeechRate(it.speechRate)
        if (it.speechPitch > 0f) tts.setPitch(it.speechPitch)
      }
      if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, id) != TextToSpeech.SUCCESS) return ended(app, src, slot, id)
    } catch (e: RuntimeException) {
      return ended(app, src, slot, id)
    }
    handler.postDelayed({ guard(app, src, slot, id) }, 120L)
    // A synthesizer that does not tell that it has finished must not stop the next texts.
    handler.postDelayed({ ended(app, src, slot, id) }, 15_000L + text.length * 150L)
  }

  /** While the own voice reads, looks whether the main one has begun. */
  private fun guard(app: Context, src: String, slot: Slot, id: String) {
    val text = slot.now
    if (slots[src] !== slot || text == null || slot.id != id) return
    when (NikaTurn.cut(NikaTurn.mode(app), mainQuietFor() == 0L, SystemClock.uptimeMillis() - personAt, slot.again)) {
      NikaTurn.Cut.GO_ON -> handler.postDelayed({ guard(app, src, slot, id) }, 120L)
      NikaTurn.Cut.DROP -> drop(app, src, slot)
      NikaTurn.Cut.AGAIN -> {
        slot.now = null
        slot.texts.addFirst(text)
        slot.again++
        try { slot.tts?.stop() } catch (e: RuntimeException) { /* skip */ }
        next(app, src, slot)
      }
    }
  }
}
