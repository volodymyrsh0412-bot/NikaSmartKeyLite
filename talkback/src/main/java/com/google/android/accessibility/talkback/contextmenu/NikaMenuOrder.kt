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

package com.google.android.accessibility.talkback.contextmenu

import android.content.Context
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.macros.NikaMyMenus
import com.google.android.accessibility.talkback.nikafocus.NikaDescribe
import com.google.android.accessibility.talkback.scripting.Scripts
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * Nika: the order of the items of the Nika menu, and which items are hidden, chosen by the person.
 * An item is known by the name of its id (for example "i:read_from_top") or, when it has none, by
 * its title ("t:..."). The list also holds the items that are switched on in the menu settings but
 * were not shown yet, so the screen is never empty.
 *
 * Nika 848: every item has one switch, its check box in the settings of the menu. For a usual item it is the setting of
 * TalkBack; for a function of Nika or a command of a script it is the list itself: the item is in [ORDER_KEY] and not in
 * [DELETED_KEY]. An item deleted from the list loses its check mark too.
 */
object NikaMenuOrder {
  const val ORDER_KEY = "nika_menu_order"
  const val HIDDEN_KEY = "nika_menu_hidden"
  const val DELETED_KEY = "nika_menu_deleted"
  const val TITLES_KEY = "nika_menu_titles"
  const val CUSTOM_KEY = "nika_menu_custom"
  private const val SEP = "\n"

  /** Menu settings check box key, its default, the title and the id name of the menu item. */
  private val SEEDS: List<Array<String>> =
    listOf(
      arrayOf("pref_show_context_menu_typo_suggestions_setting_key", "pref_show_context_menu_typo_suggestions_default", "title_edittext_typo_suggestions", "typo_suggestions_menu"),
      arrayOf("pref_show_context_menu_custom_action_setting_key", "pref_show_context_menu_custom_action_default", "title_custom_action", "custom_action_menu"),
      arrayOf("pref_show_context_menu_text_formatting_setting_key", "pref_show_context_menu_text_formatting_default", "title_text_formatting_menu", "text_formatting"),
      arrayOf("pref_show_context_menu_page_navigation_setting_key", "pref_show_context_menu_page_navigation_default", "title_viewpager_controls", "viewpager_menu"),
      arrayOf("pref_show_context_menu_labeling_setting_key", "pref_show_context_menu_labeling_default", "title_labeling_controls", "labeling_breakout_add_label"),
      arrayOf("pref_show_context_menu_granularity_setting_key", "pref_show_context_menu_granularity_default", "title_granularity", "granularity_menu"),
      arrayOf("pref_show_context_menu_read_from_top_setting_key", "pref_show_context_menu_read_from_top_default", "title_read_from_top", "read_from_top"),
      arrayOf("pref_show_context_menu_read_from_current_setting_key", "pref_show_context_menu_read_from_current_default", "shortcut_read_from_current", "read_from_current"),
      arrayOf("pref_show_context_menu_copy_last_spoken_phrase_setting_key", "pref_show_context_menu_copy_last_spoken_phrase_default", "title_copy_last_spoken_phrase", "copy_last_utterance_to_clipboard"),
      arrayOf("pref_show_context_menu_append_last_spoken_phrase_setting_key", "pref_show_context_menu_append_last_spoken_phrase_default", "title_append_last_spoken_phrase", "append_last_utterance_to_clipboard"),
      arrayOf("pref_show_context_menu_spell_last_spoken_phrase_setting_key", "pref_show_context_menu_spell_last_spoken_phrase_default", "title_spell_last_spoken_phrase", "spell_last_utterance"),
      arrayOf("pref_show_context_menu_repeat_last_spoken_phrase_setting_key", "pref_show_context_menu_repeat_last_spoken_phrase_default", "title_repeat_last_spoken_phrase", "repeat_last_utterance"),
      arrayOf("pref_show_context_menu_find_on_screen_setting_key", "pref_show_context_menu_find_on_screen_default", "title_show_screen_search", "screen_search"),
      arrayOf("pref_show_context_menu_voice_commands_setting_key", "pref_show_context_menu_voice_commands_default", "title_show_voice_commands", "voice_commands"),
      arrayOf("pref_show_context_menu_show_keyboard_shortcuts_setting_key", "pref_show_context_menu_show_keyboard_shortcuts_default", "title_show_keyboard_shortcuts", "show_keyboard_shortcuts"),
      arrayOf("pref_show_context_menu_talkback_settings_setting_key", "pref_show_context_menu_talkback_settings_default", "talkback_show_talkback_settings", "talkback_settings"),
      arrayOf("pref_show_context_menu_tts_settings_setting_key", "pref_show_context_menu_tts_settings_default", "tts_preferences_title", "tts_settings"),
      arrayOf("pref_show_context_menu_braille_display_settings_setting_key", "pref_show_context_menu_braille_display_settings_default", "title_show_braille_display_settings", "braille_display_settings"),
      arrayOf("pref_show_context_menu_pause_backtalk_setting_key", "pref_show_context_menu_pause_backtalk_default", "title_pause_backtalk", "pause_backtalk"),
      arrayOf("pref_show_context_menu_verbosity_setting_key", "pref_show_context_menu_verbosity_default", "title_pref_selector_verbosity", "verbosity"),
      arrayOf("pref_show_context_menu_inspect_item_setting_key", "pref_show_context_menu_inspect_item_default", "shortcut_inspect_item", "inspect_item"),
      arrayOf("pref_show_context_menu_copy_screen_tree_setting_key", "pref_show_context_menu_copy_screen_tree_default", "shortcut_copy_screen_tree", "copy_screen_tree"),
    )

  /** Nika 843: the item for links, numbers and cards. Its title in the menu changes, in the settings it is always the same. */
  private const val LINKS = "i:nika_links_item"
  private const val OLD_LINKS = "i:nika_link_item"

  /** Nika 848: the other items of the menu that have a check box: the id of the item, and the middle of the name of its setting. */
  private val MORE_CHECKS =
    mapOf(
      "labeling_breakout_edit_label" to "labeling",
      "language_menu" to "language",
      "emoji_menu" to "emoji",
      "voice_profile_menu" to "voice_profile",
      "audio_ducking" to "audio_ducking",
      "sound_feedback" to "sound_feedback",
      "vibration_feedback" to "vibration_feedback",
      "enable_dimming" to "dim_or_brighten",
      "disable_dimming" to "dim_or_brighten",
      "enable_telling_time" to "control_telling_time",
      "disable_telling_time" to "control_telling_time",
      "window_menu" to "system_action",
    )

  /** The key of an item: the names of its setting and of the default. */
  private val CHECKS: Map<String, Pair<String, String>> =
    SEEDS.associate { "i:" + it[3] to Pair(it[0], it[1]) } +
      (MORE_CHECKS + mapOf("image_caption_menu" to "image_caption", "summarize_view_menu" to "summarize_view"))
        .map { (id, name) -> "i:$id" to Pair("pref_show_context_menu_${name}_setting_key", "pref_show_context_menu_${name}_default") }

  /** Nika 847: one item for the descriptions; what it describes is chosen in the settings of the AI. */
  private const val DESCRIBE = "i:nika_describe"
  private val PICTURES = listOf("i:nika_link_item", "i:image_caption_menu")
  private val DESCRIBE_BEFORE = PICTURES + listOf("i:nika_describe_screen", "i:summarize_view_menu")

  /** Nika 844, 848: these are not in the menu any more; on the gestures and the keys they work as before. */
  private val OLD = DESCRIBE_BEFORE + listOf("i:nika_bme_item", "i:nika_bme_screen", "t:Скасувати створення плагіна", "t:Примусово зупинити агента")
  private const val CLEAN = "nika_menu_clean847"

  // SmartKey: the help on the keys.
  private const val GESTURE_HELP = "i:nika_help_item"
  private const val LIVE = "i:nika_gv_toggle"

  /** The functions of Nika that are in the menu of a new phone. */
  private val USUAL = setOf(DESCRIBE, GESTURE_HELP, LIVE)

  /** Nika 848: the functions that come into the menu only with their check mark. */
  private val FUNCTIONS =
    linkedMapOf(
      "i:nika_bme_call" to R.string.nika_act_bme_call,
      "i:nika_share_screen" to R.string.nika_act_share_screen,
    )

  /** Nika 848: what was checked while the person had not changed the order: these are at the bottom of the menu. */
  private const val BOTTOM_KEY = "nika_menu_bottom"

  /** A row of the settings of the menu: an item, its text and whether it is in the menu. */
  class Row(val key: String, val title: String, val checked: Boolean)

  /** True for the functions of Nika and for the commands of scripts; the usual items of the menu come and go by themselves. */
  private fun isNew(key: String): Boolean = key != LINKS && key !in USUAL && (key.startsWith("t:") || key.startsWith("i:nika_"))

  /** Whether the check box of a usual item is on; null for an item that has none. */
  private fun isOn(context: Context, key: String): Boolean? {
    val names = CHECKS[key] ?: return null
    val keyRes = res(context, names.first, "string")
    if (keyRes == 0) return null
    val defRes = res(context, names.second, "bool")
    return prefs(context).getBoolean(context.getString(keyRes), if (defRes != 0) context.resources.getBoolean(defRes) else true)
  }

  private fun switchOff(context: Context, key: String) {
    val keyRes = res(context, CHECKS.getValue(key).first, "string")
    prefs(context).edit().putBoolean(context.getString(keyRes), false).apply()
  }

  private fun menuKeys(context: Context): Map<String, String> =
    NikaMyMenus.load(context).map { it.name.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }.associateBy { "t:$it" }

  /** The commands of the scripts that run now; null when the scripts are not running, so nothing is known about them. */
  private fun scriptKeys(): Map<String, String>? =
    Scripts.menuItems().map { it.title.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }.associateBy { "t:$it" }.ifEmpty { null }

  /**
   * Nika 848: the old descriptions leave the menu. "Describe" comes to the place of the first of them, if the person had
   * them there, and describes the same.
   */
  private fun dropOld(context: Context, order: MutableList<String>, gone: MutableList<String>): Boolean {
    val had = order.filter { it in DESCRIBE_BEFORE && it !in gone && isOn(context, it) != false }
    if (had.isNotEmpty() && (DESCRIBE !in order || DESCRIBE in gone)) {
      if (had.none { it in PICTURES }) NikaDescribe.setWhat(context, NikaDescribe.SCREEN)
      order.remove(DESCRIBE)
      gone.remove(DESCRIBE)
      order.add(order.indexOf(had[0]), DESCRIBE)
    }
    val a = order.removeAll(OLD)
    val b = gone.removeAll(OLD)
    if (prefs(context).getBoolean(CLEAN, false)) return a || b
    // The first start after a version before 847, or a new phone.
    prefs(context).edit().putBoolean(CLEAN, true).apply()
    if (DESCRIBE !in order && DESCRIBE !in gone) {
      // On a new phone it is in the menu; who had taken all the descriptions away does not get it.
      if (order.none { it != LINKS } && gone.isEmpty()) order.add(0, DESCRIBE) else gone.add(DESCRIBE)
    }
    return true
  }

  /** Nika 848: a usual item that was deleted from the list loses its check mark instead: the check box brings it back. */
  private fun moveToChecks(context: Context, order: List<String>, gone: MutableList<String>): Boolean {
    var changed = false
    for (key in gone.toList()) {
      val on = isOn(context, key) ?: continue
      // "Hide the screen" and "Show the screen" have one check box: while one of them is in the menu, it stays checked.
      val twin = CHECKS.any { (k, names) -> k != key && names == CHECKS[key] && k in order && k !in gone }
      if (on && twin) continue
      if (on) switchOff(context, key)
      gone.remove(key)
      changed = true
    }
    return changed
  }

  /** Brings the lists of the earlier versions up to date; what is in the menu stays in its place. */
  private fun prepare(context: Context) {
    val order = load(context, ORDER_KEY)
    val gone = load(context, DELETED_KEY)
    val hidden = load(context, HIDDEN_KEY)
    val titles = loadTitles(context)
    var changed = false
    if (hidden.isNotEmpty()) {
      // The items hidden by the early versions are simply not in the menu.
      for (key in hidden) if (key !in gone) gone.add(key)
      hidden.clear()
      save(context, HIDDEN_KEY, hidden)
      changed = true
    }
    // Nika 846: the command of the script Nika AI has become an action of Nika: it stays in its place, or waits as before.
    val oldShare = "t:Поділитися знімком екрана"
    val newShare = "i:nika_share_screen"
    val shareAt = order.indexOf(oldShare)
    if (shareAt >= 0) {
      if (newShare in order || oldShare in gone) order.removeAt(shareAt) else order[shareAt] = newShare
      changed = true
    }
    if (gone.remove(oldShare)) changed = true
    if (titles.remove(oldShare) != null) changed = true
    if (LINKS !in order && LINKS !in gone) {
      // Links were one item with the pictures: they stay where it was; if it was taken away, the links wait too.
      val at = order.indexOf(OLD_LINKS)
      if (OLD_LINKS in gone) gone.add(LINKS) else if (at >= 0) order.add(at + 1, LINKS) else order.add(LINKS)
      changed = true
    }
    if (dropOld(context, order, gone)) changed = true
    if (moveToChecks(context, order, gone)) changed = true
    if (titles.keys.removeAll(OLD.toSet())) changed = true
    for ((key, text) in FUNCTIONS.mapValues { context.getString(it.value) } + (DESCRIBE to NikaDescribe.menuTitle(context))) {
      if (titles[key] != text) {
        titles[key] = text
        changed = true
      }
    }
    val links = context.getString(R.string.nika_links_title)
    if (titles[LINKS] != links) {
      titles[LINKS] = links
      changed = true
    }
    if (!changed) return
    save(context, ORDER_KEY, order)
    save(context, DELETED_KEY, gone)
    saveTitles(context, titles)
  }

  private fun prefs(context: Context) = SharedPreferencesUtils.getSharedPreferences(context)

  @JvmStatic
  fun load(context: Context, key: String): MutableList<String> {
    val raw =
      try {
        prefs(context).getString(key, "") ?: ""
      } catch (e: RuntimeException) {
        ""
      }
    // Only real keys ("i:..." or "t:...") are kept: a piece of a title that has several lines is not a key.
    return if (raw.isEmpty()) mutableListOf() else raw.split(SEP).filter { it.startsWith("i:") || it.startsWith("t:") }.toMutableList()
  }

  @JvmStatic
  fun save(context: Context, key: String, list: List<String>) {
    try {
      prefs(context).edit().putString(key, list.joinToString(SEP)).apply()
    } catch (e: RuntimeException) {
      // skip
    }
  }

  @JvmStatic
  fun isCustom(context: Context): Boolean =
    try {
      prefs(context).getBoolean(CUSTOM_KEY, false)
    } catch (e: RuntimeException) {
      false
    }

  @JvmStatic
  fun setCustom(context: Context) {
    try {
      prefs(context).edit().putBoolean(CUSTOM_KEY, true).apply()
    } catch (e: RuntimeException) {
      // skip
    }
  }

  private fun loadTitles(context: Context): MutableMap<String, String> {
    val map = LinkedHashMap<String, String>()
    for (line in load(context, TITLES_KEY)) {
      val i = line.indexOf('\t')
      if (i > 0) map[line.substring(0, i)] = line.substring(i + 1)
    }
    return map
  }

  private fun saveTitles(context: Context, map: Map<String, String>) =
    save(context, TITLES_KEY, map.map { it.key + "\t" + it.value.replace('\n', ' ') })

  private fun titleOfItem(item: ContextMenuItem): String = (item.title?.toString() ?: "").replace('\n', ' ').trim()

  private fun keyOf(context: Context, item: ContextMenuItem): String {
    val title = titleOfItem(item)
    return try {
      val id = item.itemId
      val name = if (id > 0) context.resources.getResourceEntryName(id) else ""
      // Commands of scripts share one id, so each of them is known by its title.
      if (id > 0 && name != "script_command") "i:$name" else "t:$title"
    } catch (e: Exception) {
      "t:$title"
    }
  }

  private fun res(context: Context, name: String, type: String): Int =
    context.resources.getIdentifier(name, type, context.packageName)

  /** Items that are switched on in the menu settings, as (key, title) in the settings order. */
  private fun switchedOn(context: Context): List<Pair<String, String>> {
    val result = ArrayList<Pair<String, String>>()
    val p = prefs(context)
    for (row in SEEDS) {
      try {
        val keyRes = res(context, row[0], "string")
        val defRes = res(context, row[1], "bool")
        val titleRes = res(context, row[2], "string")
        if (keyRes == 0 || titleRes == 0) continue
        val default = if (defRes != 0) context.resources.getBoolean(defRes) else true
        if (!p.getBoolean(context.getString(keyRes), default)) continue
        result.add(Pair("i:" + row[3], context.getString(titleRes)))
      } catch (e: Exception) {
        // skip this row
      }
    }
    return result
  }

  /** The list for the settings screen: only what is in the menu now, in its order. One row for one title. */
  @JvmStatic
  fun listForScreen(context: Context): List<Pair<String, String>> {
    prepare(context)
    val order = load(context, ORDER_KEY)
    val titles = loadTitles(context)
    val old = "i:script_command"
    var changed = order.remove(old)
    val gone = load(context, DELETED_KEY)
    if (gone.remove(old)) save(context, DELETED_KEY, gone)
    if (order.removeAll(gone)) changed = true
    for ((key, title) in switchedOn(context)) {
      if (gone.contains(key)) continue
      if (!order.contains(key)) {
        order.add(key)
        changed = true
      }
      if (!titles.containsKey(key)) {
        titles[key] = title
        saveTitles(context, titles)
      }
    }
    val seen = HashSet<String>()
    if (order.removeAll { !isNew(it) && it != DESCRIBE && !seen.add(titles[it] ?: it.substringAfter(":")) }) changed = true
    if (changed) save(context, ORDER_KEY, order)
    // The place of an item that is switched off, or whose script is off, is kept, but it is not in the menu now.
    val scripts = scriptKeys()
    val menus = menuKeys(context)
    return order
      .filter { isOn(context, it) != false && (!it.startsWith("t:") || scripts == null || it in scripts || it in menus) }
      .map { Pair(it, titles[it] ?: it.substringAfter(":")) }
  }

  /** Nika 848: a check box of a usual item has changed: an item deleted by an earlier version can come back. */
  @JvmStatic
  fun refresh(context: Context) {
    try {
      prepare(context)
    } catch (e: RuntimeException) {
      // the lists stay as they are
    }
  }

  /** Nika 848: puts the items of the list into the new order [keys]; the items that are not in the list keep their places. */
  @JvmStatic
  fun arrange(context: Context, keys: List<String>) {
    save(context, ORDER_KEY, inPlaces(load(context, ORDER_KEY), keys))
    setCustom(context)
  }

  private fun inPlaces(order: List<String>, keys: List<String>): List<String> {
    val moved = keys.filter { it in order }.distinct()
    val next = moved.iterator()
    return order.distinct().map { if (it in moved) next.next() else it }
  }

  /** Nika 848: the check box of a function or of a script: with the mark the item is at the bottom of the menu. */
  @JvmStatic
  fun check(context: Context, key: String, title: String, on: Boolean) {
    prepare(context)
    val order = load(context, ORDER_KEY)
    val gone = load(context, DELETED_KEY)
    val bottom = load(context, BOTTOM_KEY)
    order.remove(key)
    gone.remove(key)
    bottom.remove(key)
    if (on) {
      order.add(key)
      bottom.add(key)
      val titles = loadTitles(context)
      if (titles[key] == null) {
        titles[key] = title
        saveTitles(context, titles)
      }
    } else {
      gone.add(key)
    }
    save(context, ORDER_KEY, order)
    save(context, DELETED_KEY, gone)
    save(context, BOTTOM_KEY, bottom)
  }

  /** Nika 848: "Delete" in the list: the item leaves the menu, and its check box has no mark. */
  @JvmStatic
  fun remove(context: Context, key: String) {
    if (isOn(context, key) == null) check(context, key, "", false) else switchOff(context, key)
  }

  /** Nika 848: the rows of the group "Functions of Nika"; an item without a check box of its own is there when it was taken away. */
  @JvmStatic
  fun functionRows(context: Context): List<Row> {
    prepare(context)
    val order = load(context, ORDER_KEY)
    val gone = load(context, DELETED_KEY)
    val titles = loadTitles(context)
    val rows = ArrayList<Row>()
    for ((key, title) in FUNCTIONS) {
      // SmartKey: Be My Eyes is offered only on a phone that has it.
      if (key == "i:nika_bme_call" && !NikaDescribe.hasEyes(context)) continue
      rows.add(Row(key, context.getString(title), key in order && key !in gone))
    }
    val taken =
      linkedMapOf(
        DESCRIBE to NikaDescribe.menuTitle(context),
        LINKS to context.getString(R.string.nika_links_title),
        GESTURE_HELP to (titles[GESTURE_HELP] ?: context.getString(R.string.nika_act_help)),
        LIVE to context.getString(R.string.nika_act_gem_visual),
      )
    for ((key, title) in taken) if (key in gone) rows.add(Row(key, title, false))
    for ((key, title) in menuKeys(context)) if (key !in order || key in gone) rows.add(Row(key, title, false))
    return rows
  }

  /** Nika 848: the rows of the group "Scripts": the commands of all the scripts that are switched on. */
  @JvmStatic
  fun scriptRows(context: Context): List<Row> {
    prepare(context)
    val order = load(context, ORDER_KEY)
    val gone = load(context, DELETED_KEY)
    val menus = menuKeys(context)
    return scriptKeys().orEmpty().filter { it.key !in menus }.map { Row(it.key, it.value, it.key in order && it.key !in gone) }
  }

  /**
   * Remembers the items of the menu and, once the person has changed the order, puts the items in
   * that order. Until then the saved order follows the menu. Hidden items are removed. Never throws.
   */
  @JvmStatic
  fun apply(context: Context, items: MutableList<ContextMenuItem>) {
    try {
      prepare(context)
      val stored = load(context, ORDER_KEY)
      val gone = load(context, DELETED_KEY)
      var goneChanged = false
      val hidden = load(context, HIDDEN_KEY).toHashSet()
      hidden.addAll(load(context, DELETED_KEY))
      val titles = loadTitles(context)
      val known = LinkedHashSet<String>()
      known.addAll(stored)
      known.addAll(hidden)
      // An item that is known under another key but has the same title is the same item.
      val keys =
        items.map { item ->
          val k = keyOf(context, item)
          val title = titleOfItem(item)
          // Nika 848: but a command of a script is never another item, even with the same title.
          if (known.contains(k) || title.isEmpty() || k == LINKS || isNew(k)) k else (known.firstOrNull { it != k && !isNew(it) && titles[it] == title } ?: k)
        }
      var titlesChanged = false
      var changed = false
      for ((i, k) in keys.withIndex()) {
        val t = titleOfItem(items[i])
        if (t.isNotEmpty() && titles[k] != t && k != LINKS) {
          titles[k] = t
          titlesChanged = true
        }
        if (stored.contains(k) || hidden.contains(k)) continue
        if (isNew(k)) {
          // Nika 843: a new function or a new script does not go into the menu by itself: its check box has no mark.
          gone.add(k)
          hidden.add(k)
          goneChanged = true
          continue
        }
        var at = -1
        for (j in i + 1 until keys.size) {
          val idx = stored.indexOf(keys[j])
          if (idx >= 0) {
            at = idx
            break
          }
        }
        if (at >= 0) stored.add(at, k) else stored.add(k)
        changed = true
      }
      if (titlesChanged) saveTitles(context, titles)
      if (goneChanged) save(context, DELETED_KEY, gone)
      val custom = isCustom(context)
      val pairs = items.indices.map { Pair(items[it], keys[it]) }
      val byOrder = { key: String -> stored.indexOf(key).let { if (it < 0) Int.MAX_VALUE else it } }
      val bottom = if (custom) emptyList() else load(context, BOTTOM_KEY)
      val sorted =
        if (custom) pairs.sortedBy { byOrder(it.second) }
        else pairs.filter { it.second !in bottom } + pairs.filter { it.second in bottom }.sortedBy { byOrder(it.second) }
      // Nika 848: so the list in the settings is as the menu, and the first change in it moves nothing else.
      val saved = if (custom) stored else inPlaces(stored, sorted.map { it.second })
      if (changed || saved != stored) save(context, ORDER_KEY, saved)
      val result = sorted.filter { !hidden.contains(it.second) }.map { it.first }
      if (result.isEmpty()) return
      items.clear()
      items.addAll(result)
    } catch (e: RuntimeException) {
      // the menu keeps its normal order
    }
  }
}
