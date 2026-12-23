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
package com.google.android.accessibility.utils

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech

/**
 * Nika: some speech engines do not let Nika connect (Android: "Not allowed to bind to service"). Before, Nika fell at
 * every start and the phone was left without speech. Now the engine is created through here: if Android refuses it,
 * Nika takes another engine of the phone (Google, RHVoice, any other) and writes it into the diary.
 */
object NikaTtsGuard {
  private val PREFERRED =
    listOf("com.google.android.tts", "com.github.olga_yakovleva.rhvoice.android",
      "com.gitverse.kvark128.rhvoice.android", "org.gozaltech.fontts", "com.samsung.SMT")

  @JvmStatic
  fun create(context: Context, listener: TextToSpeech.OnInitListener, engine: String?): TextToSpeech {
    try {
      return TextToSpeech(context, listener, engine)
    } catch (e: SecurityException) {
      NikaDiag.log("voice", "Android does not let Nika connect to the engine " + engine + ": " + e.message)
    }
    for (other in others(context, engine)) {
      try {
        val t = TextToSpeech(context, listener, other)
        NikaDiag.log("voice", "Nika speaks with the engine " + other + " instead of " + engine)
        return t
      } catch (e: SecurityException) {
        NikaDiag.log("voice", "the engine " + other + " refused too")
      }
    }
    // Nothing else: an engine that never connects (Nika stays alive, the failover of TalkBack goes on).
    return TextToSpeech(context, listener, context.packageName)
  }

  /** The engines of the phone, the known good ones first, without the one that refused. */
  private fun others(context: Context, bad: String?): List<String> {
    val all =
      try {
        context.packageManager
          .queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)
          .mapNotNull { it.serviceInfo?.packageName }
          .distinct()
      } catch (e: Exception) {
        emptyList()
      }
    val list = all.filter { it != bad && it != context.packageName }
    return list.sortedBy { p -> PREFERRED.indexOf(p).let { if (it < 0) 99 else it } }
  }
}
