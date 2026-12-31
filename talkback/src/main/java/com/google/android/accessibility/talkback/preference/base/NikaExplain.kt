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

package com.google.android.accessibility.talkback.preference.base

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.accessibility.material.preference.AccessibilitySuitePreferenceCategory
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.talkback.nikafocus.NikaHold
import com.google.android.accessibility.talkback.nikafocus.NikaQuickActions
import com.google.android.accessibility.talkback.preference.PreferencesActivityUtils
import com.google.android.accessibility.utils.FormFactorUtils
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * Nika 865: double tap and hold on a section or an item of the settings reads what it is for. The section does not
 * expand and no window opens. Nika tells about this only to those who switched it on.
 */
object NikaExplain {
  const val PREF_HINT = "nika_865_hold_hint"
  private const val EXTRA = "nika_865_explain"
  private const val MOST = 12

  /** The lists of the opened pages: a person can come back to the one before, and its rows are not made again. */
  private val lists: MutableSet<RecyclerView> =
    java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(java.util.WeakHashMap()))

  /** The explanation of a row that is made in the code. */
  fun tell(preference: Preference, text: Int) {
    preference.extras.putInt(EXTRA, text)
  }

  @JvmStatic
  fun attach(fragment: PreferenceFragmentCompat) {
    if (FormFactorUtils.isAndroidWear()) return
    val rows = fragment.listView ?: return
    lists.add(rows)
    val hold =
      View.OnLongClickListener { v ->
        val item = itemOf(rows, v)
        if (item != null) say(v, item)
        item != null
      }
    rows.addOnChildAttachStateChangeListener(
      object : RecyclerView.OnChildAttachStateChangeListener {
        override fun onChildViewAttachedToWindow(view: View) = prepare(rows, view, hold)

        override fun onChildViewDetachedFromWindow(view: View) {}
      }
    )
    // Nika 866: a preference takes the hold away from its row each time the row is filled again (a section that was
    // expanded, a changed switch), so it is given back after the layout and right before a touch gets to the row.
    rows.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
      for (i in 0 until rows.childCount) prepare(rows, rows.getChildAt(i), hold)
    }
    rows.addOnItemTouchListener(
      object : RecyclerView.SimpleOnItemTouchListener() {
        override fun onInterceptTouchEvent(list: RecyclerView, e: MotionEvent): Boolean {
          if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            list.findChildViewUnder(e.x, e.y)?.let { prepare(rows, it, hold) }
          }
          return false
        }
      }
    )
  }

  private fun prepare(rows: RecyclerView, view: View, hold: View.OnLongClickListener) {
    // While the list is being changed the item is not known yet; then the row stays as it is.
    val item = itemOf(rows, view) ?: return
    if (view.isClickable || item is PreferenceCategory) {
      if (!view.isLongClickable) view.setOnLongClickListener(hold)
    } else if (view.isLongClickable) {
      view.setOnLongClickListener(null)
      view.isLongClickable = false
    }
  }

  /** Lists of other kinds (the order of the parts, voice profiles) keep their own hold. */
  @SuppressLint("RestrictedApi")
  private fun itemOf(rows: RecyclerView, view: View): Preference? {
    val adapter = rows.adapter as? PreferenceGroupAdapter ?: return null
    val at = rows.getChildAdapterPosition(view)
    return if (at in 0 until adapter.itemCount) adapter.getItem(at) else null
  }

  private fun say(view: View, item: Preference) {
    val text = text(view.context, item)
    // After the sound of the hold itself.
    view.postDelayed(
      {
        NikaDiag.log("explain", "the hold reads about: " + (item.key ?: item.javaClass.simpleName))
        // Nika 866: the finger is still on the screen, and for a held finger the speech is off (voice messages).
        NikaHold.speakNow()
        val service = TalkBackService.getInstance()
        if (service != null && TalkBackService.isServiceActive()) NikaQuickActions.say(service, text)
        else PreferencesActivityUtils.announceText(text, view.context)
      },
      150,
    )
  }

  /** Whether [node] is a row of the settings of Nika, where the hold reads the explanation. */
  @JvmStatic
  fun isRow(node: AccessibilityNodeInfoCompat?): Boolean {
    if (node == null || node.isEditable || !node.isLongClickable) return false
    return synchronized(lists) { lists.any { it.isShown && node.packageName?.toString() == it.context.packageName } }
  }

  @JvmStatic
  fun hintOn(context: Context): Boolean =
    SharedPreferencesUtils.getSharedPreferences(context).getBoolean(PREF_HINT, false)

  internal fun text(context: Context, item: Preference): String {
    val res = item.peekExtras()?.getInt(EXTRA, 0)?.takeIf { it != 0 } ?: textOf(context, item.key)
    val inside =
      if (item is AccessibilitySuitePreferenceCategory) {
        item.shownPreferences().mapNotNull { it.title?.toString() }
      } else {
        emptyList()
      }
    return compose(
      item.title?.toString().orEmpty(),
      if (res == 0) "" else context.getString(res),
      if (item is PreferenceCategory) "" else item.summary?.toString().orEmpty(),
      inside,
      { context.getString(R.string.nika_865_inside, it) },
      { context.getString(R.string.nika_865_more, it) },
      context.getString(R.string.nika_865_none),
    )
  }

  /** The name, then the explanation or the short description of the item, then what is in the section. */
  internal fun compose(
    title: String,
    own: String,
    summary: String,
    items: List<String>,
    inside: (String) -> String,
    more: (Int) -> String,
    none: String,
  ): String {
    val names = items.map { it.trim().trimEnd('.', ':') }.filter { it.isNotEmpty() }
    val parts = ArrayList<String>()
    if (title.isNotBlank()) parts.add(title.trim())
    val about = own.ifBlank { summary }.trim()
    if (about.isNotEmpty()) parts.add(about)
    if (names.isNotEmpty()) {
      val rest = names.size - MOST
      // One more name is shorter than "and 1 more".
      val shown = if (rest > 1) names.take(MOST).joinToString(", ") + " " + more(rest) else names.joinToString(", ")
      parts.add(inside(shown))
    }
    if (about.isEmpty() && names.isEmpty()) parts.add(none)
    return parts.joinToString(" ") { if (it.last() in ".!?։…") it else "$it." }
  }

  private fun textOf(context: Context, key: String?): Int {
    if (key.isNullOrEmpty()) return 0
    BY_NAME[key]?.let { return it }
    for ((id, text) in BY_ID) if (context.getString(id) == key) return text
    return when {
      key.startsWith("nika_app_cat_") || key.startsWith("nika_865_c_appangle") -> R.string.nika_865_x_gest
      key.startsWith("nika_keys_cat_") -> R.string.nika_865_x_btn
      key.startsWith("nika_iph_cat_") || key.startsWith("nika_side_cat_") ->
        if (key.endsWith("_len") || key.endsWith("_announce")) 0 else R.string.nika_865_x_edge
      else -> 0
    }
  }

  private val BY_NAME: Map<String, Int> =
    mapOf(
      "nika_865_c_typing" to R.string.nika_865_x_typing,
      "nika_vcat_keys" to R.string.nika_865_x_vkeys,
      "nika_vcat_screen" to R.string.nika_865_x_vscreen,
      "nika_vcat_symbols" to R.string.nika_865_x_vsym,
      "pref_screen_announcements_screen_off_category" to R.string.nika_865_x_scr,
      "pref_screen_announcements_screen_on_category" to R.string.nika_865_x_scr,
      "pref_screen_announcements_unlock_category" to R.string.nika_865_x_scr,
      "nika_notif_cat_what" to R.string.nika_865_x_nwhat,
      "nika_865_c_nrules" to R.string.nika_865_x_nrules,
      "nika_865_c_notif_new" to R.string.nika_865_x_nnew,
      "nika_865_c_notif_all" to R.string.nika_865_x_nall,
      "nika_865_c_notif_filters" to R.string.nika_865_x_nfilters,
      "nika_865_c_notif_timed" to R.string.nika_865_x_ntimed,
      "nika_865_c_notif_quiet" to R.string.nika_865_x_nquiet,
      "nika_865_c_khead" to R.string.nika_865_x_hw,
      "nika_865_c_ktable" to R.string.nika_865_x_hw,
      "nika_8533_cat_call" to R.string.nika_865_x_btn,
      "nika_865_c_lfocus" to R.string.nika_865_x_lat,
      "nika_865_c_ltype" to R.string.nika_865_x_lat,
      "nika_865_c_ltap" to R.string.nika_865_x_lat,
      "nika_865_c_press" to R.string.nika_865_x_press,
      "nika_865_c_slider" to R.string.nika_865_x_slider,
      "nika_865_c_selspeech" to R.string.nika_865_x_sel,
      "nika_865_c_selhead" to R.string.nika_865_x_sel,
      "nika_865_c_cmspeech" to R.string.nika_865_x_cm,
      "nika_864_c_heads" to R.string.nika_865_x_cm,
      "nika_865_c_anglehold" to R.string.nika_865_x_gest,
      "nika_864_c_desc" to R.string.nika_865_x_desc,
      "nika_864_c_cam" to R.string.nika_865_x_cam,
      "nika_864_c_face" to R.string.nika_865_x_face,
      "nika_865_c_ak_ready" to R.string.nika_865_x_ak,
      "nika_865_c_ak_empty" to R.string.nika_865_x_ak,
      "nika_865_c_ask_rights" to R.string.nika_865_x_rights,
      "nika_864_c_who" to R.string.nika_865_x_who,
      "nika_864_c_answer" to R.string.nika_865_x_answer,
      "nika_864_c_cmds" to R.string.nika_865_x_cmds,
      "nika_864_c_other" to R.string.nika_865_x_second,
      "nika_864_c_web" to R.string.nika_865_x_web,
      "nika_864_c_unl" to R.string.nika_865_x_unl,
      "nika_864_c_focus" to R.string.nika_865_x_focus,
      "nika_864_c_voices" to R.string.nika_865_x_voices,
      "nika_864_c_rate" to R.string.nika_865_x_rate,
      "nika_steps_cat" to R.string.nika_865_x_steps,
      "nika_864_c_read" to R.string.nika_865_x_read,
      "nika_864_c_quiet" to R.string.nika_865_x_quiet,
      "nika_864_c_bt" to R.string.nika_865_x_bt,
      "nika_864_c_locked" to R.string.nika_865_x_locked,
      "nika_864_c_sounds" to R.string.nika_865_x_sounds,
      "nika_864_c_vib" to R.string.nika_865_x_sounds,
      "nika_864_c_out" to R.string.nika_865_x_out,
      "nika_864_c_clip" to R.string.nika_865_x_clip,
      "nika_864_c_words" to R.string.nika_865_x_words,
      "nika_8533_cat_braille" to R.string.nika_865_x_braille,
      "pref_speech_control_screen" to R.string.nika_865_x_p_speech,
    )

  private val BY_ID: Map<Int, Int> =
    mapOf(
      R.string.pref_verbosity_category_preset_settings_key to R.string.nika_865_x_item,
      R.string.pref_text_formatting_option_key to R.string.nika_865_x_fmt,
      R.string.pref_keymap_category_key to R.string.nika_865_x_hw,
      R.string.pref_navigation_actions_category_key to R.string.nika_865_x_hw,
      R.string.pref_global_actions_category_key to R.string.nika_865_x_hw,
      R.string.pref_other_actions_category_key to R.string.nika_865_x_hw,
      R.string.pref_web_navigation_actions_category_key to R.string.nika_865_x_hw,
      R.string.pref_show_selector_menu_reading_control_category_key to R.string.nika_865_x_sel,
      R.string.pref_show_selector_menu_web_navigation_category_key to R.string.nika_865_x_sel,
      R.string.pref_show_selector_menu_special_features_category_key to R.string.nika_865_x_sel,
      R.string.pref_show_context_menu_contextual_actions_category_key to R.string.nika_865_x_cm,
      R.string.pref_show_context_menu_navigation_category_key to R.string.nika_865_x_cm,
      R.string.pref_show_context_menu_reading_control_category_key to R.string.nika_865_x_cm,
      R.string.pref_show_context_menu_special_features_category_key to R.string.nika_865_x_cm,
      R.string.pref_show_context_menu_others_category_key to R.string.nika_865_x_cm,
      R.string.pref_show_context_menu_basic_navigation_category_key to R.string.nika_865_x_cm,
      R.string.pref_show_context_menu_web_navigation_category_key to R.string.nika_865_x_cm,
      R.string.pref_category_1finger_shortcuts_key to R.string.nika_865_x_gest,
      R.string.pref_category_1finger_back_forth_shortcuts_key to R.string.nika_865_x_gest,
      R.string.pref_category_1finger_angle_shortcuts_key to R.string.nika_865_x_gest,
      R.string.pref_category_2finger_shortcuts_key to R.string.nika_865_x_gest,
      R.string.pref_category_3finger_shortcuts_key to R.string.nika_865_x_gest,
      R.string.pref_category_4finger_shortcuts_key to R.string.nika_865_x_gest,
      R.string.pref_category_fingerprint_touch_shortcuts_key to R.string.nika_865_x_gest,
      // The pages.
      R.string.pref_tts_settings_key to R.string.nika_865_x_p_tts,
      R.string.pref_verbosity_key to R.string.nika_865_x_p_verb,
      R.string.pref_sound_and_vibration_key to R.string.nika_865_x_p_sound,
      R.string.pref_category_manage_focus_indicator_key to R.string.nika_865_x_p_ind,
      R.string.pref_category_manage_gestures_key to R.string.nika_865_x_gest,
      R.string.pref_category_manage_context_menu_key to R.string.nika_865_x_cm,
      R.string.pref_category_manage_selector_menu_key to R.string.nika_865_x_sel,
      R.string.pref_touch_activation_key to R.string.nika_865_x_p_touch,
      R.string.pref_navigation_settings_key to R.string.nika_865_x_p_nav,
      R.string.pref_status_readout_key to R.string.nika_865_x_p_status,
      R.string.pref_category_manage_keyboard_shortcut_key to R.string.nika_865_x_hw,
      R.string.pref_on_screen_keyboard_key to R.string.nika_865_x_p_osk,
      R.string.pref_advanced_settings_key to R.string.nika_865_x_p_adv,
      R.string.pref_backup_restore_key to R.string.nika_865_x_p_backup,
    )
}
