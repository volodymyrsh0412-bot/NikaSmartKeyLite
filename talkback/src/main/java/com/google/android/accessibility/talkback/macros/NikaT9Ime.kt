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

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.Performance
import com.google.android.accessibility.utils.output.FeedbackItem
import com.google.android.accessibility.utils.output.SpeechController

/**
 * Nika SmartKey: a keyboard without any screen. The letters are typed with the number buttons of the phone,
 * as on old phones: press "2" once for the first letter, again and again for the next ones.
 * Version 98 (SmartKey): star — one press changes the language (Ukrainian, English, digits), a hold gives a new line.
 * Pound — one press deletes the character before the cursor, two quick presses change the size of the letters, a hold
 * (about a second) deletes all the text of the field.
 * Version 101 (SmartKey): typing with the dictionary (the setting "Typing with the dictionary (T9)" in the settings
 * for button phones). One press for each letter; the word is found in the dictionary (NikaT9Dict). Up and down: the
 * other words; 0: the word and a space; the center key: the word without a space; pound: the last key back. After a
 * space at the end of the text the right arrow offers the next word (up, down, right: the other next words; left on
 * the first one: away; 0 or the center: typed). Star: Ukrainian with the dictionary, Ukrainian letter by letter,
 * English with the dictionary, English letter by letter, digits. The words typed letter by letter and the chosen
 * words are remembered on the phone (not in the fields of passwords).
 */
class NikaT9Ime : InputMethodService() {
  private val handler = Handler(Looper.getMainLooper())
  private val commit = Runnable { finish() }
  private var mode = -1
  private val pseq = StringBuilder()
  private var pcands: List<String> = emptyList()
  private var pidx = 0
  private var pactive = false
  private var pprev: String? = null
  private var pcap = 0
  private var scands: List<String> = emptyList()
  private var sidx = 0
  private var sactive = false
  private var sprev: String? = null
  private var secret = false
  private var learnOk = true
  private var preloaded = false
  private val eaten = HashSet<Int>()
  private var shift = 0
  private var capNow = false
  private var lastKey = -1
  private var tap = 0
  private var lastTime = 0L
  private var composing = false
  private var poundTime = 0L
  private var poundHeld = false
  private var starHeld = false
  private val poundSingle = Runnable { poundTime = 0L; deleteOne() }
  private val poundHold = Runnable { poundHeld = true; handler.removeCallbacks(poundSingle); poundTime = 0L; deleteAll() }
  private val starHold = Runnable { starHeld = true }
  // Version 16 (Lite) / 119: the new scheme of the keys.
  private var phoneField = false
  private var zeroTime = 0L
  private var starTime = 0L
  private var letterMode = 0

  override fun onEvaluateInputViewShown(): Boolean = false

  override fun onEvaluateFullscreenMode(): Boolean = false

  override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
    super.onStartInput(attribute, restarting)
    phoneField = false
    typing = attribute != null && (attribute.inputType and android.text.InputType.TYPE_MASK_CLASS) != 0
    if (!restarting) {
      eaten.clear()
      pactive = false
      sactive = false
      pseq.setLength(0)
    }
    if (attribute != null) {
      val t = attribute.inputType
      val cls = t and android.text.InputType.TYPE_MASK_CLASS
      // A field of a phone number or of a number: the digits, * and # type themselves.
      phoneField = cls == android.text.InputType.TYPE_CLASS_PHONE || cls == android.text.InputType.TYPE_CLASS_NUMBER
      val v = t and android.text.InputType.TYPE_MASK_VARIATION
      secret =
        (cls == android.text.InputType.TYPE_CLASS_TEXT &&
          (v == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            v == android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            v == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
          (cls == android.text.InputType.TYPE_CLASS_NUMBER && v == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD)
      learnOk = !secret && (t and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) == 0
    }
    if (typing && !preloaded && predictOn()) {
      preloaded = true
      NikaT9Dict.preload(this)
    }
    if (typing && !restarting && attribute != null) {
      try {
        val hint = attribute.hintText?.toString().orEmpty()
        speak(getString(R.string.nika_t9_field) + if (hint.isNotEmpty()) ". " + hint else "", false)
      } catch (e: RuntimeException) {
        // skip
      }
    }
  }

  override fun onFinishInput() {
    typing = false
    finish()
    val c = applicationContext
    Thread { NikaT9Dict.save(c) }.start()
    super.onFinishInput()
  }

  private fun predictOn(): Boolean =
    try {
      com.google.android.accessibility.utils.SharedPreferencesUtils.getSharedPreferences(this).getBoolean(PREF_PREDICT, false)
    } catch (e: RuntimeException) {
      false
    }

  /** The mode at the first key; without the dictionary the modes of the dictionary become the letter modes. */
  private fun ensureMode() {
    val on = predictOn()
    if (mode < 0) mode = if (on) 3 else 0
    if (!on && (mode == 3 || mode == 4)) mode -= 3
  }

  private fun isDict(): Boolean = (mode == 3 || mode == 4) && !secret

  private fun lang(): Int = if (mode == 1 || mode == 4) NikaT9Dict.EN else NikaT9Dict.UK

  private fun digitOf(code: Int): Int =
    when {
      code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_0
      code in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> code - KeyEvent.KEYCODE_NUMPAD_0
      else -> -1
    }

  override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
    val ic = currentInputConnection ?: return super.onKeyDown(keyCode, event)
    NikaDiag.log("t9", "key down " + keyCode + " repeat " + event.repeatCount)
    // Lite 15: the field of the activation key (our own screen) always types, so the key can be entered after the trial.
    val ownField = currentInputEditorInfo?.packageName == packageName
    if (!ownField && !com.google.android.accessibility.talkback.preference.base.NikaLicense.allowed(this)) {
      // The trial is over: the keys of the arrows work as they did, but nothing is typed until the activation.
      val typing = digitOf(keyCode) >= 0 || keyCode == KeyEvent.KEYCODE_STAR || keyCode == KeyEvent.KEYCODE_POUND || keyCode == KeyEvent.KEYCODE_DEL
      if (typing) {
        if (event.repeatCount == 0) {
          speak(com.google.android.accessibility.talkback.preference.base.NikaLicense.t(this, "blocked"))
        }
        return true
      }
      return super.onKeyDown(keyCode, event)
    }
    if (phoneField && phoneKeyDown(keyCode, event)) return true
    ensureMode()
    val d = digitOf(keyCode)
    if (d >= 0) {
      // Holding 1-9 types the digit (0, * and # are never held: the phones use their holds themselves).
      if (d in 1..9 && event.repeatCount == 1 && mode != 2) {
        holdDigit(d)
        return true
      }
      if (event.repeatCount == 0) {
        when {
          d == 0 && mode != 2 -> zero()
          isDict() && d in 2..9 -> pressDict(d)
          else -> press(d)
        }
      }
      return true
    }
    when (keyCode) {
      KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP -> {
        val delta = if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) 1 else -1
        if (pactive) {
          if (event.repeatCount == 0) cycle(delta)
          eaten.add(keyCode)
          return true
        }
        if (sactive) {
          if (event.repeatCount == 0) cycleNext(delta)
          eaten.add(keyCode)
          return true
        }
      }
      KeyEvent.KEYCODE_DPAD_RIGHT -> {
        if (sactive) {
          if (event.repeatCount == 0) cycleNext(1)
          eaten.add(keyCode)
          return true
        }
        if (pactive) finish()
        if (isDict() && event.repeatCount == 0 && startNext()) {
          eaten.add(keyCode)
          return true
        }
      }
      KeyEvent.KEYCODE_DPAD_LEFT -> {
        if (sactive) {
          if (event.repeatCount == 0) {
            if (sidx == 0) {
              dropNext()
              speak(getString(R.string.nika_t9_next_off))
            } else {
              cycleNext(-1)
            }
          }
          eaten.add(keyCode)
          return true
        }
        if (pactive) finish()
      }
      KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
        if (pactive || sactive) {
          if (event.repeatCount == 0) {
            if (pactive) {
              val w = commitPredict()
              if (w != null) speak(w)
            } else {
              acceptNext(false)
            }
          }
          eaten.add(keyCode)
          return true
        }
      }
      KeyEvent.KEYCODE_STAR -> {
        if (event.repeatCount == 0) {
          starHeld = false
          handler.removeCallbacks(starHold)
          handler.postDelayed(starHold, HOLD_MS)
        }
        return true
      }
      KeyEvent.KEYCODE_POUND -> {
        if (event.repeatCount == 0) {
          poundHeld = false
          handler.removeCallbacks(poundHold)
          // Version 16 / 119: the hold of # is left to the phone (sound modes); nothing happens on it.
        }
        return true
      }
      KeyEvent.KEYCODE_DEL -> {
        if (pactive || sactive) {
          if (event.repeatCount == 0) deleteOne()
          return true
        }
        if (composing) {
          handler.removeCallbacks(commit)
          ic.setComposingText("", 1)
          composing = false
          lastKey = -1
        } else {
          ic.deleteSurroundingText(1, 0)
        }
        return true
      }
    }
    return super.onKeyDown(keyCode, event)
  }

  override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
    if (eaten.remove(keyCode)) return true
    if (currentInputConnection == null) return super.onKeyUp(keyCode, event)
    val d = digitOf(keyCode)
    if (d >= 0) return true
    if (keyCode == KeyEvent.KEYCODE_STAR) {
      handler.removeCallbacks(starHold)
      if (!starHeld) switchMode()
      starHeld = false
      return true
    }
    if (keyCode == KeyEvent.KEYCODE_POUND) {
      if (poundHeld) {
        poundHeld = false
        return true
      }
      val now = SystemClock.uptimeMillis()
      if (poundTime != 0L && now - poundTime < DOUBLE_MS) {
        // The second quick press: the size of the letters; the first press deletes nothing.
        handler.removeCallbacks(poundSingle)
        poundTime = 0L
        cycleCase()
      } else {
        poundTime = now
        handler.removeCallbacks(poundSingle)
        handler.postDelayed(poundSingle, DOUBLE_MS)
      }
      return true
    }
    return super.onKeyUp(keyCode, event)
  }

  private fun letters(d: Int): String {
    if (mode == 2) return d.toString()
    if (mode == SYM) return SYMBOLS[d]
    if (d == 0) return " "
    if (d == 1) return ".,?!-'+1"
    return when (mode) {
      0, 3 -> UK[d - 2] + d
      RU -> RUS[d - 2] + d
      else -> EN[d - 2] + d
    }
  }

  private fun press(d: Int) {
    val ic = currentInputConnection ?: return
    if (mode == 2) {
      finish()
      ic.commitText(d.toString(), 1)
      speak(d.toString())
      return
    }
    val chars = letters(d)
    val count = if (mode == SYM) symbolCount(d) else chars.length
    val now = SystemClock.uptimeMillis()
    if (d == lastKey && composing && now - lastTime < 1000L) {
      tap = (tap + 1) % count
    } else {
      finish()
      if ((d == 0 || d == 1) && (mode == 0 || mode == 1)) learnTyped()
      if (mode == SYM) capNow = false
      tap = 0
      capNow = shift != 0
    }
    lastKey = d
    lastTime = now
    var ch = if (mode == SYM) symbolAt(d, tap) else chars[tap].toString()
    if (capNow) ch = ch.uppercase()
    ic.setComposingText(ch, 1)
    composing = true
    speak(if (ch == " ") getString(R.string.nika_t9_space) else symbolName(ch))
    handler.removeCallbacks(commit)
    handler.postDelayed(commit, 1000L)
  }

  private fun finish() {
    if (pactive) commitPredict()
    if (sactive) dropNext()
    handler.removeCallbacks(commit)
    if (composing) {
      currentInputConnection?.finishComposingText()
      composing = false
      if (shift == 1) shift = 0
    }
    lastKey = -1
  }

  private fun newLine() {
    finish()
    currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
    currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
    speak(getString(R.string.nika_t9_newline))
  }

  private fun said(s: String): String =
    when {
      s == " " -> getString(R.string.nika_t9_space)
      s == "\n" -> getString(R.string.nika_t9_newline)
      s.isBlank() -> getString(R.string.nika_t9_space)
      else -> s
    }

  /** Version 98: one press of pound deletes the character before the cursor (or the letter being typed, or a selection). */
  private fun deleteOne() {
    val ic = currentInputConnection ?: return
    if (sactive) {
      dropNext()
      speak(getString(R.string.nika_t9_next_off))
      return
    }
    if (pactive) {
      if (pseq.isNotEmpty()) pseq.setLength(pseq.length - 1)
      if (pseq.isEmpty()) {
        ic.setComposingText("", 1)
        ic.finishComposingText()
        pactive = false
        speak(getString(R.string.nika_t9_deleted, getString(R.string.nika_t9_letter)))
      } else {
        refresh()
      }
      return
    }
    if (composing) {
      handler.removeCallbacks(commit)
      ic.setComposingText("", 1)
      composing = false
      lastKey = -1
      speak(getString(R.string.nika_t9_deleted, getString(R.string.nika_t9_letter)))
      return
    }
    val sel = ic.getSelectedText(0)
    if (!sel.isNullOrEmpty()) {
      ic.commitText("", 1)
      speak(getString(R.string.nika_t9_deleted, if (sel.length > 40) sel.substring(0, 40) + "…" else sel.toString()))
      return
    }
    val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
    if (before.isEmpty()) {
      speak(getString(R.string.nika_t9_nothing))
      return
    }
    val last =
      if (before.length == 2 && Character.isSurrogatePair(before[0], before[1])) before else before.substring(before.length - 1)
    ic.deleteSurroundingText(last.length, 0)
    NikaDiag.log("t9", "deleted " + last.length + " chars")
    speak(getString(R.string.nika_t9_deleted, said(last)))
  }

  /** Version 98: a hold of pound deletes all the text of the field. */
  private fun deleteAll() {
    val ic = currentInputConnection ?: return
    if (pactive || sactive) {
      ic.setComposingText("", 1)
      ic.finishComposingText()
      pactive = false
      sactive = false
      pseq.setLength(0)
    }
    if (composing) {
      handler.removeCallbacks(commit)
      ic.setComposingText("", 1)
      composing = false
      lastKey = -1
    }
    val before = ic.getTextBeforeCursor(100000, 0)?.length ?: 0
    val after = ic.getTextAfterCursor(100000, 0)?.length ?: 0
    if (before + after == 0) {
      speak(getString(R.string.nika_t9_nothing))
      return
    }
    ic.beginBatchEdit()
    ic.deleteSurroundingText(before, after)
    ic.endBatchEdit()
    NikaDiag.log("t9", "all the text is deleted: " + (before + after))
    try {
      val v = getSystemService(android.os.Vibrator::class.java)
      v?.vibrate(android.os.VibrationEffect.createOneShot(60L, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
    } catch (e: RuntimeException) {
      // skip
    }
    speak(getString(R.string.nika_t9_cleared))
  }

  private fun switchMode() {
    finish()
    ensureMode()
    val on = predictOn()
    if (mode == SYM) mode = letterMode
    // Version 16 / 119: the star changes the languages and the digits: Ukrainian, Russian, English, digits.
    val order = if (on) intArrayOf(3, 0, RU, 4, 1, 2) else intArrayOf(0, RU, 1, 2)
    val i = order.indexOf(mode)
    mode = order[(i + 1) % order.size]
    letterMode = mode
    val name =
      if (mode == RU) word("ru")
      else getString(when (mode) { 0, 3 -> R.string.nika_t9_m_uk; 1, 4 -> R.string.nika_t9_m_en; else -> R.string.nika_t9_m_dg })
    speak(
      when {
        mode == 3 || mode == 4 -> name + ", " + getString(R.string.nika_t9_dict)
        on && mode != 2 -> name + ", " + getString(R.string.nika_t9_letters)
        else -> name
      }
    )
  }

  // ---- Version 101: typing with the dictionary ----

  private val wordEnd = Regex("([\\p{L}'’ʼ]+)$")
  private val wordBeforeSpace = Regex("([\\p{L}'’ʼ]+) +$")

  /** The word before the spaces before the cursor (the word that the next one follows), or null. */
  private fun wordBefore(): String? {
    val before = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() ?: return null
    return wordBeforeSpace.find(before)?.groupValues?.get(1)?.lowercase()
  }

  private fun caseOf(w: String, cap: Int): String =
    when (cap) {
      2 -> w.uppercase()
      1 -> if (w.isEmpty()) w else w.substring(0, 1).uppercase() + w.substring(1)
      else -> w
    }

  private fun pressDict(d: Int) {
    val ic = currentInputConnection ?: return
    if (sactive) dropNext()
    if (composing) finish()
    if (!pactive) {
      pseq.setLength(0)
      pprev = wordBefore()
      pcap = shift
      pactive = true
    }
    pseq.append(('0' + d))
    refresh()
    if (pseq.length == 1) NikaDiag.log("t9", "a word with the dictionary, after: " + (pprev ?: "-"))
  }

  /** The words for the keys typed; the first one goes into the field and is spoken. */
  private fun refresh() {
    pcands =
      try {
        NikaT9Dict.candidates(this, lang(), pseq.toString(), pprev)
      } catch (e: RuntimeException) {
        emptyList()
      }
    pidx = 0
    show(true)
  }

  private fun fallback(): String {
    val sb = StringBuilder()
    for (ch in pseq) {
      val d = ch - '0'
      if (d in 2..9) sb.append((if (lang() == NikaT9Dict.EN) EN else UK)[d - 2][0])
    }
    return sb.toString()
  }

  private fun show(say: Boolean) {
    val ic = currentInputConnection ?: return
    val w = if (pcands.isNotEmpty()) caseOf(pcands[pidx], pcap) else caseOf(fallback(), pcap)
    ic.setComposingText(w, 1)
    if (say) speak(if (pcands.isNotEmpty()) w else getString(R.string.nika_t9_noword))
  }

  private fun cycle(delta: Int) {
    if (pcands.size > 1) {
      pidx = (pidx + delta + pcands.size) % pcands.size
      show(true)
    } else {
      show(true)
    }
  }

  /** Puts the chosen word into the field; returns it (null if there was no word: then the keys are dropped). */
  private fun commitPredict(): String? {
    if (!pactive) return null
    pactive = false
    val ic = currentInputConnection
    val raw = if (pcands.isNotEmpty()) pcands[pidx] else null
    val seq = pseq.toString()
    pseq.setLength(0)
    if (ic == null) return null
    if (raw == null) {
      ic.setComposingText("", 1)
      ic.finishComposingText()
      return null
    }
    val w = caseOf(raw, pcap)
    ic.setComposingText(w, 1)
    ic.finishComposingText()
    if (shift == 1) shift = 0
    if (learnOk && NikaT9Dict.code(raw, lang())?.length == seq.length) NikaT9Dict.learn(this, lang(), raw, pprev)
    return w
  }

  /** Version 16 / 119: 0 once is a space, twice quickly a new line. */
  private fun zero() {
    val ic = currentInputConnection ?: return
    val now = SystemClock.uptimeMillis()
    if (zeroTime != 0L && now - zeroTime < 500L) {
      zeroTime = 0L
      val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
      if (before == " ") ic.deleteSurroundingText(1, 0)
      newLine()
      return
    }
    zeroTime = now
    if (isDict()) {
      spaceDict()
      return
    }
    finish()
    if (mode == 0 || mode == 1) learnTyped()
    ic.commitText(" ", 1)
    speak(getString(R.string.nika_t9_space))
  }

  /** Holding 1-9: the letter typed by the first press becomes the digit. */
  private fun holdDigit(d: Int) {
    val ic = currentInputConnection ?: return
    if (pactive) {
      if (pseq.isNotEmpty()) pseq.setLength(pseq.length - 1)
      if (pseq.isEmpty()) {
        ic.setComposingText("", 1)
        ic.finishComposingText()
        pactive = false
      } else {
        refresh()
        commitPredict()
      }
    } else if (composing) {
      handler.removeCallbacks(commit)
      ic.setComposingText("", 1)
      composing = false
      lastKey = -1
    }
    ic.commitText(d.toString(), 1)
    speak(d.toString())
  }

  /** # twice: a capital letter, all capitals, small letters, the symbols, again a capital letter. */
  private fun cycleCase() {
    if (pactive) {
      toggleShift()
      return
    }
    finish()
    if (mode == SYM) {
      mode = letterMode
      if (mode == 2) {
        speak(getString(R.string.nika_t9_m_dg))
      } else {
        shift = 1
        speak(getString(R.string.nika_t9_cap1))
      }
      return
    }
    if (shift == 0 && mode != 2) {
      letterMode = mode
      mode = SYM
      speak(word("sym"))
      return
    }
    if (mode == 2) {
      letterMode = 2
      mode = SYM
      speak(word("sym"))
      return
    }
    shift = (shift + 1) % 3
    speak(getString(when (shift) { 1 -> R.string.nika_t9_cap1; 2 -> R.string.nika_t9_cap2; else -> R.string.nika_t9_cap0 }))
  }

  /** The field of a number: the digits, * (twice quickly: +) and # type themselves; Back deletes. */
  private fun phoneKeyDown(keyCode: Int, event: KeyEvent): Boolean {
    val ic = currentInputConnection ?: return false
    val d = digitOf(keyCode)
    if (d >= 0) {
      if (event.repeatCount == 0) {
        finish()
        ic.commitText(d.toString(), 1)
        speak(d.toString())
      }
      eaten.add(keyCode)
      return true
    }
    when (keyCode) {
      KeyEvent.KEYCODE_STAR -> {
        if (event.repeatCount == 0) {
          val now = SystemClock.uptimeMillis()
          val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
          if (starTime != 0L && now - starTime < 600L && before == "*") {
            starTime = 0L
            ic.deleteSurroundingText(1, 0)
            ic.commitText("+", 1)
            speak(symbolName("+"))
          } else {
            starTime = now
            ic.commitText("*", 1)
            speak(symbolName("*"))
          }
        }
        eaten.add(keyCode)
        return true
      }
      KeyEvent.KEYCODE_POUND -> {
        if (event.repeatCount == 0) {
          ic.commitText("#", 1)
          speak(symbolName("#"))
        }
        eaten.add(keyCode)
        return true
      }
      KeyEvent.KEYCODE_BACK -> {
        val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        val sel = ic.getSelectedText(0)
        if (before.isEmpty() && sel.isNullOrEmpty()) return false
        if (event.repeatCount == 0) deleteOne()
        eaten.add(keyCode)
        return true
      }
    }
    return false
  }

  private fun symbolCount(d: Int): Int = SYMBOL_LISTS[d].size

  private fun symbolAt(d: Int, i: Int): String = SYMBOL_LISTS[d][i % SYMBOL_LISTS[d].size]

  private fun lng(): String {
    val l = java.util.Locale.getDefault().language
    return if (l == "uk" || l == "ru") l else "en"
  }

  private fun word(key: String): String =
    when (key) {
      "ru" -> "Русский"
      "sym" -> when (lng()) { "uk" -> "Символи"; "ru" -> "Символы"; else -> "Symbols" }
      else -> key
    }

  /** The name of a symbol for the speech (the voices often keep silent on the signs). */
  private fun symbolName(ch: String): String {
    val names = when (lng()) { "uk" -> NAMES_UK; "ru" -> NAMES_RU; else -> NAMES_EN }
    return names[ch] ?: ch
  }

  private fun spaceDict() {
    val ic = currentInputConnection ?: return
    if (sactive) {
      acceptNext(true)
      return
    }
    if (composing) finish()
    if (pactive) commitPredict()
    ic.commitText(" ", 1)
    speak(getString(R.string.nika_t9_space))
  }

  /** After a space at the end of the text: the words that may come next. */
  private fun startNext(): Boolean {
    val ic = currentInputConnection ?: return false
    val after = ic.getTextAfterCursor(1, 0)
    if (!after.isNullOrEmpty()) return false
    val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
    if (before != " ") return false
    val prev = wordBefore() ?: return false
    val list =
      try {
        NikaT9Dict.nextWords(this, lang(), prev)
      } catch (e: RuntimeException) {
        emptyList()
      }
    if (list.isEmpty()) {
      speak(getString(R.string.nika_t9_nonext))
      return true
    }
    scands = list
    sidx = 0
    sprev = prev
    sactive = true
    showNext()
    return true
  }

  private fun showNext() {
    val w = caseOf(scands[sidx], shift)
    currentInputConnection?.setComposingText(w, 1)
    speak(w)
  }

  private fun cycleNext(delta: Int) {
    if (scands.isEmpty()) return
    sidx = (sidx + delta + scands.size) % scands.size
    showNext()
  }

  private fun dropNext() {
    if (!sactive) return
    sactive = false
    val ic = currentInputConnection ?: return
    ic.setComposingText("", 1)
    ic.finishComposingText()
  }

  private fun acceptNext(space: Boolean) {
    if (!sactive) return
    sactive = false
    val ic = currentInputConnection ?: return
    val raw = scands[sidx]
    val w = caseOf(raw, shift)
    ic.setComposingText(w, 1)
    ic.finishComposingText()
    if (space) ic.commitText(" ", 1)
    if (shift == 1) shift = 0
    if (learnOk) NikaT9Dict.learn(this, lang(), raw, sprev)
    speak(if (space) w + ", " + getString(R.string.nika_t9_space) else w)
  }

  /** A word typed letter by letter (before a space or a sign) is remembered for the dictionary. */
  private fun learnTyped() {
    if (!learnOk || !predictOn()) return
    try {
      val before = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() ?: return
      val w = wordEnd.find(before)?.groupValues?.get(1) ?: return
      val rest = before.substring(0, before.length - w.length)
      val prev = wordBeforeSpace.find(rest)?.groupValues?.get(1)
      NikaT9Dict.learn(this, if (mode == 1) NikaT9Dict.EN else NikaT9Dict.UK, w, prev)
    } catch (e: RuntimeException) {
      // skip
    }
  }

  private fun toggleShift() {
    if (pactive) {
      // Version 101: the size of the letters of the word being typed changes; the word stays.
      shift = (shift + 1) % 3
      pcap = shift
      show(false)
      speak(getString(when (shift) { 1 -> R.string.nika_t9_cap1; 2 -> R.string.nika_t9_cap2; else -> R.string.nika_t9_cap0 }))
      return
    }
    finish()
    shift = (shift + 1) % 3
    speak(getString(when (shift) { 1 -> R.string.nika_t9_cap1; 2 -> R.string.nika_t9_cap2; else -> R.string.nika_t9_cap0 }))
  }

  private fun speak(text: String, flush: Boolean = true) {
    try {
      TalkBackService.getInstance()
        ?.speechController
        ?.speak(
          text,
          if (flush) SpeechController.QUEUE_MODE_FLUSH_ALL else SpeechController.QUEUE_MODE_QUEUE,
          FeedbackItem.FLAG_NO_HISTORY or FeedbackItem.FLAG_FORCE_FEEDBACK_ALL,
          null,
          Performance.EVENT_ID_UNTRACKED,
        )
    } catch (e: RuntimeException) {
      // skip
    }
  }

  companion object {
    /** True while a text field is being edited with this keyboard: the keys are only keys of the keyboard then. */
    @Volatile @JvmStatic var typing = false

    const val PREF_PREDICT = "nika_t9_predict"
    private const val HOLD_MS = 600L
    private const val CLEAR_MS = 1000L
    private const val DOUBLE_MS = 350L

    private val UK = listOf("абвгґ", "дежєз", "иіїйк", "лмно", "прст", "уфхц", "чшщю", "яь")
    private val RUS = listOf("абвг", "деёжз", "ийкл", "мноп", "рсту", "фхцч", "шщъы", "ьэюя")
    private const val RU = 5
    private const val SYM = 6
    private val SYMBOL_LISTS =
      listOf(
        listOf(" ", "\n"),
        listOf(".", ",", "?", "!", "'", "\""),
        listOf("+", "-", "=", "*", "/", "%"),
        listOf("(", ")", "[", "]", "{", "}"),
        listOf("@", "#", "&", "_", "№", "§"),
        listOf(":", ";", "…", "°"),
        listOf("<", ">", "^", "~", "|", "\\"),
        listOf("₴", "€", "$", "£"),
        listOf("«", "»", "„", "“"),
        listOf(":)", ":(", ";)", ":D", "❤"),
      )
    private val SYMBOLS = SYMBOL_LISTS.map { it.joinToString("") }
    private val NAMES_UK =
      mapOf(
        "." to "крапка", "," to "кома", "?" to "знак питання", "!" to "знак оклику", "-" to "дефіс",
        "'" to "апостроф", "\"" to "лапки", "+" to "плюс", "=" to "дорівнює", "*" to "зірочка",
        "/" to "скісна риска", "%" to "відсоток", "(" to "дужка відкривається", ")" to "дужка закривається",
        "[" to "квадратна дужка відкривається", "]" to "квадратна дужка закривається",
        "{" to "фігурна дужка відкривається", "}" to "фігурна дужка закривається", "@" to "собачка",
        "#" to "решітка", "&" to "амперсанд", "_" to "підкреслення", "№" to "номер", "§" to "параграф",
        ":" to "двокрапка", ";" to "крапка з комою", "…" to "три крапки", "°" to "градус", "<" to "менше",
        ">" to "більше", "^" to "циркумфлекс", "~" to "тильда", "|" to "вертикальна риска",
        "\\" to "зворотна скісна риска", "₴" to "гривня", "€" to "євро", "$" to "долар", "£" to "фунт",
        "«" to "лапки відкриваються", "»" to "лапки закриваються", "„" to "нижні лапки", "“" to "верхні лапки",
        ":)" to "усмішка", ":(" to "сум", ";)" to "підморгування", ":D" to "сміх", "❤" to "серце",
        "\n" to "новий рядок",
      )
    private val NAMES_RU =
      mapOf(
        "." to "точка", "," to "запятая", "?" to "вопросительный знак", "!" to "восклицательный знак",
        "-" to "дефис", "'" to "апостроф", "\"" to "кавычки", "+" to "плюс", "=" to "равно", "*" to "звёздочка",
        "/" to "косая черта", "%" to "процент", "(" to "скобка открывается", ")" to "скобка закрывается",
        "[" to "квадратная скобка открывается", "]" to "квадратная скобка закрывается",
        "{" to "фигурная скобка открывается", "}" to "фигурная скобка закрывается", "@" to "собака",
        "#" to "решётка", "&" to "амперсанд", "_" to "подчёркивание", "№" to "номер", "§" to "параграф",
        ":" to "двоеточие", ";" to "точка с запятой", "…" to "многоточие", "°" to "градус", "<" to "меньше",
        ">" to "больше", "^" to "циркумфлекс", "~" to "тильда", "|" to "вертикальная черта",
        "\\" to "обратная косая черта", "₴" to "гривна", "€" to "евро", "$" to "доллар", "£" to "фунт",
        "«" to "кавычки открываются", "»" to "кавычки закрываются", "„" to "нижние кавычки", "“" to "верхние кавычки",
        ":)" to "улыбка", ":(" to "грусть", ";)" to "подмигивание", ":D" to "смех", "❤" to "сердце",
        "\n" to "новая строка",
      )
    private val NAMES_EN =
      mapOf(
        "." to "dot", "," to "comma", "?" to "question mark", "!" to "exclamation mark", "-" to "dash",
        "'" to "apostrophe", "\"" to "quote", "+" to "plus", "=" to "equals", "*" to "star", "/" to "slash",
        "%" to "percent", "(" to "left paren", ")" to "right paren", "[" to "left bracket", "]" to "right bracket",
        "{" to "left brace", "}" to "right brace", "@" to "at", "#" to "hash", "&" to "and", "_" to "underscore",
        "№" to "number", "§" to "section", ":" to "colon", ";" to "semicolon", "…" to "ellipsis", "°" to "degree",
        "<" to "less than", ">" to "greater than", "^" to "caret", "~" to "tilde", "|" to "bar",
        "\\" to "backslash", "₴" to "hryvnia", "€" to "euro", "$" to "dollar", "£" to "pound",
        "«" to "left quote", "»" to "right quote", "„" to "low quote", "“" to "high quote",
        ":)" to "smile", ":(" to "sad", ";)" to "wink", ":D" to "laugh", "❤" to "heart", "\n" to "new line",
      )
    private val EN = listOf("abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz")
  }
}
