/*
 * Copyright 2026 Backtalk contributors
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

package com.google.android.accessibility.talkback.backup

import android.content.Context
import android.content.SharedPreferences
import com.google.android.accessibility.talkback.actor.gemini.GeminiApiKey
import com.google.android.accessibility.talkback.update.Updater
import com.google.android.accessibility.utils.SharedPreferencesUtils
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Exports every setting to one JSON file, and restores them from it. Each preferences file is a
 * store in the file. A setting is whatever is in a store, apart from what [isPortable] rules out:
 * secrets, one-time state, and anything tied to this device, so that a new setting is covered
 * without being registered anywhere.
 */
object SettingsBackup {
  const val FILE_NAME = "backtalk_settings.json"

  const val STORE_MAIN = "main"
  // These are the names of the braille preferences files, which only the phone build can reach.
  const val STORE_BRAILLE_KEYBOARD = "braille_keyboard"
  const val STORE_BRAILLE_DISPLAY = "braille_display"

  private const val FORMAT = 1

  /** What an import did. */
  enum class ImportResult {
    /** The file is not a backup, and nothing changed. */
    FAILED,
    RESTORED,
    /** Restored, but a setting that is only read when Backtalk starts changed. */
    RESTORED_NEEDS_RESTART,
  }

  /**
   * Settings that only take effect when Backtalk is turned off and on, with the value they have
   * when nothing is stored. Add a setting here when the service reads it only as it starts.
   */
  private val RESTART_KEYS =
    mapOf(
      // "Handle gestures in Backtalk": the service registers gesture detection as it starts.
      "pref_talkback_gesture_detection_key" to true,
    )

  private val EXCLUDED_KEYS =
    setOf(
      GeminiApiKey.PREF_KEY,
      Updater.PREF_LAST_CHECK_TIME,
      Updater.PREF_LAST_NOTIFIED_BUILD,
      "pref_developer_version_code",
      "brailleime_shared_prefs_version",
      // Which apps may speak is consent given on this device, so it is asked for again.
      "pref_speech_control_allowed_apps",
      "pref_speech_control_denied_apps",
      // Paired displays are tied to this phone's Bluetooth and USB.
      "remembered_devices_with_addresses",
    )

  private val EXCLUDED_FRAGMENTS =
    listOf(
      "api_key",
      "_shown",
      "_installed",
      "_uninstalled",
      "install_lib",
      "first_update",
      "first_time",
      "opt_in_count",
    )

  /** Whether the setting stored under [key] goes into a backup, and is changed by a restore. */
  fun isPortable(key: String): Boolean =
    key !in EXCLUDED_KEYS && EXCLUDED_FRAGMENTS.none { key.contains(it) }

  // Nika 847: what is about the person: keys, names, addresses, own commands, macros, the history of the clipboard.
  private val PERSONAL_PARTS =
    listOf(
      "api_key", "token", "nika_smv_key", "nika_vc_key_", "nika_gpt_key", "nika_nvr_", "nika_tr_nvdacn", "pref_ai_service_", "history", "nika_notif_dict",
      "nika_notif_block", "nika_vc_list", "nika_vc_name", "nika_vc_word", "nika_vc_ready_words_", "nika_vc_greet_text", "nika_ask_name", "nika_ask_address",
      "nika_ask_extra", "nika_ask_loc", "nika_ask_subs", "nika_macro", "nika_my_menus", "nika_remembered_buttons", "nika_autolabel_mem", "nika_smv_server", "nika_last_app",
      "nika_tr_last", "nika_tr_auto_last", "nika_tr_custom_base", "nika_dw_words", "nika_gesture_profiles",
    )
  private val TRANSLATOR_KEY = Regex("nika_tr_[a-z]+_key")
  private val CLIPS = Regex("nika_clip[a-z]*")
  // Nika 848: the lists of the menu keep the names of the own menus and scripts, their lines begin with "t:".
  private const val MENU_LISTS = "nika_menu_"

  private fun withoutNames(value: String): String = value.split("\n").filter { !it.startsWith("t:") }.joinToString("\n")

  // What a gesture does can be a macro, an own command or an own menu: another person has none of them.
  private val PERSONAL_VALUES = listOf("nika_macro:", "nika_vc:", "nika_menu:")

  /** Whether [key] is about the person. It is not in the copy for another person, and a restore never deletes it. */
  fun isPersonal(key: String): Boolean =
    PERSONAL_PARTS.any { key.contains(it) } || TRANSLATOR_KEY.matches(key) || CLIPS.matches(key)

  private fun isPersonalValue(value: Any?): Boolean = value is String && PERSONAL_VALUES.any { value.startsWith(it) }

  /** The keys of the AI services: only in the full copy, in a part of their own. */
  fun isApiKey(key: String): Boolean = key.startsWith("nika_ai_api_key_") || key == GeminiApiKey.PREF_KEY || key == "pref_ai_service_api_key"

  /** The stores of [context], by their names in the file. */
  fun stores(context: Context): Map<String, SharedPreferences> =
    mapOf(
      STORE_MAIN to SharedPreferencesUtils.getSharedPreferences(context),
      STORE_BRAILLE_KEYBOARD to
        SharedPreferencesUtils.getSharedPreferences(context, STORE_BRAILLE_KEYBOARD),
      STORE_BRAILLE_DISPLAY to
        SharedPreferencesUtils.getSharedPreferences(context, STORE_BRAILLE_DISPLAY),
    )

  /** The full copy of the person: the settings and the keys of the AI services. */
  fun exportFull(stores: Map<String, SharedPreferences>): String {
    val json = JSONObject(export(stores))
    val keys = JSONObject()
    for ((key, value) in stores[STORE_MAIN]?.all.orEmpty()) {
      if (value != null && isApiKey(key)) keys.put(key, encode(value) ?: continue)
    }
    return json.put(KEYS, keys).toString()
  }

  const val KEYS = "keys"
  const val SHARED = "shared"

  @JvmOverloads
  fun export(stores: Map<String, SharedPreferences>, shared: Boolean = false): String {
    val storesJson = JSONObject()
    for ((name, prefs) in stores) {
      val entries = JSONObject()
      for ((key, value) in prefs.all) {
        if (value != null && isPortable(key) && !(shared && (isPersonal(key) || isPersonalValue(value)))) {
          val own = if (shared && value is String && key.startsWith(MENU_LISTS)) withoutNames(value) else value
          entries.put(key, encode(own) ?: continue)
        }
      }
      storesJson.put(name, entries)
    }
    val json = JSONObject().put("format", FORMAT).put("stores", storesJson)
    if (shared) json.put(SHARED, true)
    return json.toString()
  }

  /**
   * Replaces the settings in [stores] with those in [json], which [export] made. A setting that is
   * not in the file goes back to its default. Returns [ImportResult.FAILED] and changes nothing if
   * [json] is not a backup, and [ImportResult.RESTORED_NEEDS_RESTART] if a setting in [RESTART_KEYS]
   * changed. A store that is not in the file is left alone, and so is one the file has but [stores]
   * does not.
   */
  fun import(stores: Map<String, SharedPreferences>, json: String): ImportResult {
    val parsed: Map<String, Map<String, Any>>
    try {
      val backup = JSONObject(json)
      if (backup.getInt("format") != FORMAT) {
        return ImportResult.FAILED
      }
      val storesJson = backup.getJSONObject("stores")
      parsed =
        storesJson.keys().asSequence().associateWith { name ->
          val entries = storesJson.getJSONObject(name)
          entries.keys().asSequence().associateWith { decode(entries.getJSONObject(it)) }
        }
    } catch (_: JSONException) {
      return ImportResult.FAILED
    }
    var needsRestart = false
    for ((name, prefs) in stores) {
      val entries = parsed[name] ?: continue
      val before = prefs.all
      val editor = prefs.edit()
      prefs.all.keys.filter { isPortable(it) && !isPersonal(it) && it !in entries }.forEach { editor.remove(it) }
      for ((key, value) in entries) {
        if (isPortable(key)) {
          put(editor, key, value)
        }
      }
      editor.apply()
      needsRestart =
        needsRestart ||
          RESTART_KEYS.any { (key, default) -> (before[key] ?: default) != (entries[key] ?: default) }
    }
    return if (needsRestart) ImportResult.RESTORED_NEEDS_RESTART else ImportResult.RESTORED
  }

  private fun encode(value: Any): JSONObject? {
    val (type, json) =
      when (value) {
        is Boolean -> "bool" to value
        is Int -> "int" to value
        is Long -> "long" to value
        is Float -> "float" to value.toDouble()
        is String -> "string" to value
        is Set<*> -> "set" to JSONArray(value.filterIsInstance<String>().sorted())
        else -> return null
      }
    return JSONObject().put("t", type).put("v", json)
  }

  private fun decode(entry: JSONObject): Any =
    when (entry.getString("t")) {
      "bool" -> entry.getBoolean("v")
      "int" -> entry.getInt("v")
      "long" -> entry.getLong("v")
      "float" -> entry.getDouble("v").toFloat()
      "string" -> entry.getString("v")
      "set" -> {
        val array = entry.getJSONArray("v")
        (0 until array.length()).map { array.getString(it) }.toSet()
      }
      else -> throw JSONException("Unknown type ${entry.getString("t")}")
    }

  @Suppress("UNCHECKED_CAST")
  private fun put(editor: SharedPreferences.Editor, key: String, value: Any) {
    when (value) {
      is Boolean -> editor.putBoolean(key, value)
      is Int -> editor.putInt(key, value)
      is Long -> editor.putLong(key, value)
      is Float -> editor.putFloat(key, value)
      is String -> editor.putString(key, value)
      is Set<*> -> editor.putStringSet(key, value as Set<String>)
    }
  }
}
