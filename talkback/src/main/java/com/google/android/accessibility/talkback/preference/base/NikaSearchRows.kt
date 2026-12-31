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

import com.google.android.accessibility.talkback.R

/**
 * Nika 864: some pages make their rows in the code and not in a file, so "Search in the settings" did not find them ("Turn the
 * service on by itself" is one). Here are the titles of these rows, by the name of the page.
 */
internal object NikaSearchRows {
  fun of(page: String): IntArray =
    when (page.substringAfterLast('.')) {
      "VoiceRulesFragment" ->
        intArrayOf(
          R.string.nika_vr_detect_title,
          R.string.nika_vr_add,
        )
      "ReadNotifsFragment" ->
        intArrayOf(
          R.string.title_pref_speak_notifications,
          R.string.nika_v173_no_calls_title,
          R.string.nika_v164_new_how,
          R.string.nika_nr_access,
          R.string.nika_nr_app,
          R.string.nika_nr_time,
          R.string.nika_nr_text,
          R.string.nika_nr_links,
          R.string.nika_nr_ongoing,
          R.string.nika_nf_dict,
          R.string.nika_nf_block,
          R.string.nika_nf_allow,
          R.string.nika_nf_nolinks,
          R.string.nika_nf_norepeat,
          R.string.nika_np_on,
          R.string.nika_np_min,
          R.string.nika_np_quiet_on,
          R.string.nika_np_quiet_from,
          R.string.nika_np_quiet_to,
        )
      "NotificationAnnounceFragment" ->
        intArrayOf(
          R.string.nika_notif_template,
          R.string.nika_notif_history,
        )
      "SoundThemesFragment" ->
        intArrayOf(
          R.string.title_pref_new_sound_theme,
          R.string.title_pref_sound_theme_install_file,
          R.string.title_pref_sound_theme_install_link,
          R.string.title_pref_sound_theme_install_source,
        )
      "GestureProfilesFragment" ->
        intArrayOf(
          R.string.nika_prof_save,
        )
      "NikaSwitcherFragment" ->
        intArrayOf(
          R.string.nika_867_perm,
          R.string.nika_861_how,
          R.string.nika_863_hold,
          R.string.nika_863_key,
          R.string.nika_863_list,
          R.string.nika_863_add,
          R.string.nika_863_off_item,
          R.string.nika_863_after,
          R.string.nika_863_try,
        )
      "NikaMlPacksFragment" ->
        intArrayOf(
          R.string.nika_ml_common,
          R.string.nika_ml_more,
        )
      "KeepAliveFragment" ->
        intArrayOf(
          R.string.nika_ka_switch,
          R.string.nika_ka_battery,
          R.string.nika_ka_notif,
        )
      "VoiceCommandsFragment" ->
        intArrayOf(
          R.string.nika_rc_find,
          R.string.nika_rc_add_own,
          R.string.nika_vc_engine,
          R.string.nika_vc_lang,
          R.string.nika_rc_ai,
          R.string.nika_vc_greet_mode,
          R.string.nika_vc_name,
          R.string.nika_vs_level,
          R.string.nika_vs_vibrate,
        )
      "NikaSideVoiceFragment" ->
        intArrayOf(
          R.string.nika_867_turn,
          R.string.nika_sv_engine,
          R.string.nika_sv_voice,
          R.string.nika_sv_volume,
        )
      "NikaAskFragment" ->
        intArrayOf(
          R.string.nika_gpt_set_model,
          R.string.nika_ask_set_check,
          R.string.nika_ask_set_limits,
          R.string.nika_ask_set_name,
          R.string.nika_ask_set_subs,
          R.string.nika_ask_set_perms,
          R.string.nika_ask_set_extra,
          R.string.nika_ask_set_reset,
          R.string.nika_ask_set_torch,
          R.string.nika_ask_set_search,
          R.string.nika_ask_set_model,
          R.string.nika_ask_set_voice,
        )
      "DictWordsFragment" ->
        intArrayOf(
          R.string.nika_dict_silence_title,
          R.string.nika_dw_caps,
        )
      "SmartVoiceFragment" ->
        intArrayOf(
          R.string.nika_smv_provider,
        )
      "NikaAiKeysFragment" ->
        intArrayOf(
          R.string.title_pref_ai_service,
          R.string.nika_tr_custom_base_title,
          R.string.nika_ak_get,
          R.string.nika_ak_check,
        )
      "HelpFeedbackFragment" ->
        intArrayOf(
          R.string.nika_feedback_title,
          R.string.title_pref_category_tutorial,
        )
      "DiagnosticsFragment" ->
        intArrayOf(
          R.string.nika_diag_switch,
          R.string.nika_diag_save,
          R.string.nika_diag_clear,
        )
      "UpdatesFragment" ->
        intArrayOf(
          R.string.title_pref_auto_update_check,
          R.string.title_pref_check_for_updates,
          R.string.nika_up_mode_title,
          R.string.nika_up_step_title,
        )
      else -> IntArray(0)
    }
}
