/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.watch

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.TelecomManager
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.talkback.macros.NikaOpenApps
import com.google.android.accessibility.talkback.macros.NikaVoiceCmds
import com.google.android.accessibility.talkback.permission.PermissionUtils
import com.google.android.accessibility.utils.NikaBeep
import com.google.android.accessibility.utils.NikaDiag

/**
 * SmartKey 123: the functions of Nika for a watch are not in SmartKey. The shared code
 * asks this class, and the answer is no. "Call ..." and "open ..." of the voice commands are here too, as in Nika.
 */
object NikaWatch {
  @JvmStatic fun isWatch(): Boolean = false

  @JvmStatic fun musicOnPhone(context: Context): Boolean = false

  @JvmStatic fun lockedAloud(service: TalkBackService): Boolean = false

  @JvmStatic fun askMicrophone(service: TalkBackService): Boolean = false

  fun systemSpeech(service: TalkBackService, engine: String, seconds: Int, done: (Boolean, String) -> Unit): Boolean = false

  private val handler = Handler(Looper.getMainLooper())

  private fun granted(context: Context, permission: String) =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

  private fun askPermissions(service: TalkBackService, vararg permissions: String) {
    NikaVoiceCmds.say(service, service.getString(R.string.nika_wa_permission))
    PermissionUtils.requestPermissions(service, *permissions)
  }

  private val CALL =
    // Nika 847: also in Belarusian and Polish.
    Regex("^(?:будь ласка |пожалуйста )?(?:патэлефануй|пазвані|набяры|zadzwoń|dzwoń|wybierz numer|подзвони|подзвонити|дзвони|зателефонуй|зателефонувати|набери|набрати|позвони|позвонить|набрать|call|dial) (?:do |на нумар |да |до |на номер |на |к |номер |to )?(.+)$")
  private val OPEN =
    Regex("^(?:будь ласка |пожалуйста )?(?:адкрый|запусці|otwórz|uruchom|włącz aplikację|відкрий|відкрити|відкрийте|запусти|запустити|открой|открыть|запустить|open|launch) (?:праграму |aplikację |program |програму |додаток |приложение |программу |app |the )?(.+)$")
  private val YES = setOf("так", "да", "ага", "угу", "дзвони", "подзвони", "звони", "позвони", "yes", "ok", "окей", "ок", "добре", "хорошо", "call", "добра", "tak", "dobrze", "dzwoń")

  /** Whether [said] is a request to call: it wins over a command that only looks like it. */
  fun wantsCall(said: String): Boolean = isWatch() && callTarget(said) != null

  /** The name or the number after "call", or null. */
  internal fun callTarget(said: String): String? = CALL.find(NikaVoiceCmds.norm(said))?.groupValues?.get(1)?.trim()

  /** The program after "open", or null. */
  internal fun openTarget(said: String): String? = OPEN.find(NikaVoiceCmds.norm(said))?.groupValues?.get(1)?.trim()

  /** Handles words that no command fits. Returns false if they are not understood. */
  fun understand(service: TalkBackService, said: String): Boolean {
    if (!isWatch()) return false
    callTarget(said)?.let {
      call(service, it, said.contains('+'))
      return true
    }
    openTarget(said)?.let {
      if (!openApp(service, it)) NikaVoiceCmds.say(service, service.getString(R.string.nika_wa_no_app, it))
      return true
    }
    return false
  }

  /** Opens the program with this name. Returns false if there is none. */
  internal fun openApp(service: TalkBackService, name: String): Boolean {
    val best =
      NikaOpenApps.apps(service)
        .map { Pair(it, NikaVoiceCmds.scoreFor(name, NikaVoiceCmds.norm(it.label))) }
        .maxByOrNull { it.second }
    if (best == null || best.second < 0.72) return false
    NikaDiag.log("voice", "open " + best.first.pkg + ", " + best.second)
    service.packageManager.getLaunchIntentForPackage(best.first.pkg)?.let {
      service.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    return true
  }

  class Contact(val name: String, val number: String)

  internal fun call(service: TalkBackService, target: String, plus: Boolean) {
    val digits = target.replace(" ", "")
    if (digits.length >= 3 && digits.all { it.isDigit() }) {
      if (!granted(service, Manifest.permission.CALL_PHONE)) {
        askPermissions(service, Manifest.permission.CALL_PHONE)
        return
      }
      confirm(service, digits.toList().joinToString(" "), (if (plus) "+" else "") + digits)
      return
    }
    if (!granted(service, Manifest.permission.CALL_PHONE) || !granted(service, Manifest.permission.READ_CONTACTS)) {
      askPermissions(service, Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
      return
    }
    Thread {
        val found = NikaContactNames.best(target, contacts(service))
        NikaDiag.log("voice", "contacts that fit: " + found.size)
        handler.post {
          when {
            found.isEmpty() -> NikaVoiceCmds.say(service, service.getString(R.string.nika_wa_no_contact, target))
            found.size > 1 ->
              NikaVoiceCmds.say(service, service.getString(R.string.nika_wa_many_contacts, found.take(4).joinToString(", ") { it.name }))
            else -> confirm(service, found[0].name, found[0].number)
          }
        }
      }
      .start()
  }

  private fun contacts(context: Context): List<Contact> {
    val out = ArrayList<Contact>()
    try {
      context.contentResolver
        .query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, Phone.IS_SUPER_PRIMARY + " DESC")
        ?.use {
          while (it.moveToNext()) {
            out.add(Contact(it.getString(0) ?: continue, it.getString(1) ?: continue))
          }
        }
    } catch (e: RuntimeException) {
      NikaDiag.log("voice", "contacts: $e")
    }
    NikaDiag.log("voice", "numbers in the contacts: " + out.size)
    return out
  }

  /** A call is always confirmed by voice, so that a word heard wrong does not call somebody. */
  private fun confirm(service: TalkBackService, name: String, number: String) {
    val question = service.getString(R.string.nika_wa_call_ask, name)
    NikaVoiceCmds.say(service, question)
    handler.postDelayed(
      {
        NikaBeep.voice(service, NikaBeep.START)
        NikaVoiceCmds.recognize(service, 5) { ok, text ->
          NikaBeep.voice(service, NikaBeep.STOP)
          if (ok && NikaVoiceCmds.norm(text).split(' ').any { it in YES }) {
            place(service, number)
          } else {
            NikaVoiceCmds.say(service, service.getString(R.string.nika_wa_call_no))
          }
        }
      },
      1100L + question.length * 70L,
    )
  }

  private fun place(service: TalkBackService, number: String) {
    val uri = Uri.fromParts("tel", number, null)
    try {
      val telecom = service.getSystemService(TelecomManager::class.java)
      if (telecom != null) {
        telecom.placeCall(uri, Bundle())
        return
      }
    } catch (e: SecurityException) {
      NikaDiag.log("voice", "call: $e")
    } catch (e: IllegalStateException) {
      NikaDiag.log("voice", "call: $e")
    }
    try {
      service.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: RuntimeException) {
      NikaVoiceCmds.say(service, service.getString(R.string.nika_vc_failed))
    }
  }
}
