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

import android.Manifest
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.ask.NikaAskActivity
import com.google.android.accessibility.talkback.ask.NikaAskFallback
import com.google.android.accessibility.talkback.ask.NikaAskOnce
import com.google.android.accessibility.talkback.ask.NikaAskPeople
import com.google.android.accessibility.talkback.ask.NikaAskPhone
import com.google.android.accessibility.talkback.ask.NikaAskPrompts
import com.google.android.accessibility.talkback.ask.NikaAskSettings
import com.google.android.accessibility.talkback.ask.NikaGptSettings
import com.google.android.accessibility.talkback.ask.NikaVoiceSample
import com.google.android.accessibility.utils.SharedPreferencesUtils

/** Nika: the settings of the helper "Ask Nika" (live conversation with the camera and the screen). */
class NikaAskFragment : TalkbackBaseFragment() {
  public override fun getTitle(): CharSequence = getText(R.string.nika_ask_title)

  override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
    build()
  }

  override fun onResume() {
    super.onResume()
    build()
  }

  private class Option(val value: String, val label: String)

  private fun build() {
    val context = context ?: return
    val screen = preferenceManager.createPreferenceScreen(context)
    val prefs = NikaAskSettings.prefs(context)
    // Nika 865: the rest of the settings is in three sections.
    val talk = ArrayList<Preference>()
    val camera = ArrayList<Preference>()
    val rights = ArrayList<Preference>()

    // Nika 817: who talks in the conversation: Gemini (free key) or OpenAI GPT-Live (paid, live video).
    val providers =
      listOf(
        Option("gemini", getString(R.string.nika_gpt_prov_gemini)),
        Option("gpt", getString(R.string.nika_gpt_prov_gpt)),
      )
    screen.addPreference(choiceItem(context, R.string.nika_gpt_set_provider, NikaGptSettings.P_PROVIDER, providers, if (NikaGptSettings.gpt(context)) "gpt" else "gemini"))
    if (NikaGptSettings.gpt(context)) {
      // Nika 847: the keys are only in "AI keys".
      screen.addPreference(
        item(context, R.string.nika_gpt_billing, getString(R.string.nika_gpt_billing_summary)) {
          NikaAskPhone.launch(context.applicationContext, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(NikaGptSettings.BILLING_PAGE)))
        }
      )
      val gptVoices = listOf(Option("", getString(R.string.nika_gpt_voice_default))) + NikaGptSettings.VOICES.map { Option(it, it) }
      screen.addPreference(choiceItem(context, R.string.nika_gpt_set_voice, NikaGptSettings.P_VOICE, gptVoices, NikaGptSettings.voice(context)))
      val cams =
        listOf(
          Option("back", getString(R.string.nika_gpt_cam_back_opt)),
          Option("front", getString(R.string.nika_gpt_cam_front_opt)),
          Option("off", getString(R.string.nika_gpt_cam_off_opt)),
        )
      camera.add(choiceItem(context, R.string.nika_gpt_set_camera, NikaGptSettings.P_CAMERA, cams, NikaGptSettings.camera(context)))
      val sizes =
        listOf(
          Option("640x480", getString(R.string.nika_gpt_size_small)),
          Option("1280x720", getString(R.string.nika_gpt_size_mid)),
          Option("1920x1080", getString(R.string.nika_gpt_size_big)),
        )
      camera.add(choiceItem(context, R.string.nika_gpt_set_size, NikaGptSettings.P_VIDEO, sizes, NikaGptSettings.video(context)))
      val fps = listOf(5, 10, 15, 30).map { Option(it.toString(), it.toString()) }
      camera.add(choiceItem(context, R.string.nika_gpt_set_fps, NikaGptSettings.P_FPS, fps, NikaGptSettings.fps(context).toString()))
      val eager =
        listOf(
          Option("low", getString(R.string.nika_gpt_eager_low)),
          Option("medium", getString(R.string.nika_gpt_eager_mid)),
          Option("high", getString(R.string.nika_gpt_eager_high)),
        )
      talk.add(choiceItem(context, R.string.nika_gpt_set_eager, NikaGptSettings.P_EAGER, eager, NikaGptSettings.eagerness(context)))
      talk.add(
        item(context, R.string.nika_gpt_set_model, NikaGptSettings.model(context)) {
          textDialog(R.string.nika_gpt_set_model, NikaGptSettings.model(context), false) {
            NikaAskSettings.prefs(context).edit().putString(NikaGptSettings.P_MODEL, it).apply()
          }
        }
      )
    }


    screen.addPreference(item(context, R.string.nika_ask_set_check, getString(R.string.nika_ask_check_summary)) { NikaAskOnce.checkKey(context.applicationContext) })
    val fallback =
      listOf(
        Option("app", getString(R.string.nika_ask_fb_opt_app)),
        Option("phrases", getString(R.string.nika_ask_fb_opt_phrases)),
        Option("off", getString(R.string.nika_ask_fb_opt_off)),
      )
    talk.add(choiceItem(context, R.string.nika_ask_set_fallback, NikaAskFallback.P_FALLBACK, fallback, NikaAskFallback.setting(context)))
    rights.add(item(context, R.string.nika_ask_set_limits, getString(R.string.nika_ask_limits_summary)) { NikaAskPhone.openLimitsPage(context.applicationContext) })

    val name = NikaAskSettings.personName(context)
    screen.addPreference(
      item(context, R.string.nika_ask_set_name, if (name.isEmpty()) getString(R.string.nika_ask_name_none) else name) {
        textDialog(R.string.nika_ask_set_name, NikaAskSettings.personName(context), false) {
          NikaAskSettings.prefs(context).edit().putString(NikaAskSettings.P_NAME, it).apply()
        }
      }
    )
    val address =
      listOf(
        Option("auto", getString(R.string.nika_ask_addr_auto)),
        Option("male", getString(R.string.nika_ask_addr_male)),
        Option("female", getString(R.string.nika_ask_addr_female)),
        Option("neutral", getString(R.string.nika_ask_addr_neutral)),
      )
    screen.addPreference(choiceItem(context, R.string.nika_ask_set_addr, NikaAskSettings.P_ADDRESS, address, NikaAskSettings.addressSetting(context)))
    rights.add(
      item(context, R.string.nika_ask_set_subs, getString(R.string.nika_ask_subs_summary, NikaAskPeople.load(context).size)) { subsDialog() }
    )
    rights.add(
      item(context, R.string.nika_ask_set_perms, getString(R.string.nika_ask_perms_summary)) {
        val act = activity
        if (act != null) act.requestPermissions(NikaAskActivity.PHONE_PERMISSIONS.toTypedArray(), 79)
      }
    )

    val voices = NikaAskPrompts.VOICES.map { Option(it.name, it.name + (if (it.female) " - " + getString(R.string.nika_ask_female) else " - " + getString(R.string.nika_ask_male))) }
    screen.addPreference(voiceItem(context, voices, NikaAskSettings.voice(context)))

    val extra = NikaAskSettings.extra(context)
    screen.addPreference(
      item(context, R.string.nika_ask_set_extra, if (extra.isEmpty()) getString(R.string.nika_ask_extra_none) else extra) { extraDialog() }
    )
    talk.add(
      item(context, R.string.nika_ask_set_reset, getString(R.string.nika_ask_reset_summary)) {
        prefs.edit().remove(NikaAskSettings.P_EXTRA).remove(NikaAskSettings.P_VOICE).apply()
        build()
      }
    )

    camera.add(switchItem(context, R.string.nika_ask_set_torch, NikaAskSettings.P_TORCH, NikaAskSettings.autoTorch(context)))
    talk.add(switchItem(context, R.string.nika_ask_set_search, NikaAskSettings.P_SEARCH, NikaAskSettings.webSearch(context)))

    val loc =
      listOf(
        Option("never", getString(R.string.nika_ask_loc_never)),
        Option("ask", getString(R.string.nika_ask_loc_ask)),
      )
    rights.add(
      choiceItem(context, R.string.nika_ask_set_loc, NikaAskSettings.P_LOC, loc, NikaAskSettings.location(context)) { value ->
        if (value != "never") {
          val act = activity
          if (act != null) act.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 78)
        }
      }
    )

    val vaudio =
      listOf(
        Option("auto", getString(R.string.nika_ask_vaudio_auto)),
        Option("always", getString(R.string.nika_ask_vaudio_always)),
        Option("never", getString(R.string.nika_ask_vaudio_never)),
      )
    camera.add(choiceItem(context, R.string.nika_ask_set_vaudio, NikaAskSettings.P_VAUDIO, vaudio, NikaAskSettings.videoAudio(context)))

    val limit =
      listOf(
        Option("0", getString(R.string.nika_ask_limit_none)),
        Option("3", getString(R.string.nika_ask_minutes, 3)),
        Option("5", getString(R.string.nika_ask_minutes, 5)),
        Option("10", getString(R.string.nika_ask_minutes, 10)),
        Option("15", getString(R.string.nika_ask_minutes, 15)),
        Option("30", getString(R.string.nika_ask_minutes, 30)),
      )
    rights.add(choiceItem(context, R.string.nika_ask_set_limit, NikaAskSettings.P_LIMIT, limit, NikaAskSettings.limitMinutes(context).toString()))

    val barge =
      listOf(
        Option("auto", getString(R.string.nika_ask_barge_auto)),
        Option("on", getString(R.string.nika_ask_barge_on)),
        Option("off", getString(R.string.nika_ask_barge_off)),
      )
    talk.add(choiceItem(context, R.string.nika_ask_set_barge, NikaAskSettings.P_BARGE, barge, NikaAskSettings.barge(context)))

    val watch = listOf(2, 4, 6, 10).map { Option(it.toString(), getString(R.string.nika_ask_seconds, it)) }
    camera.add(choiceItem(context, R.string.nika_ask_set_watch, NikaAskSettings.P_WATCH_SEC, watch, NikaAskSettings.watchSeconds(context).toString()))

    talk.add(
      item(context, R.string.nika_ask_set_model, NikaAskSettings.liveModel(context)) { modelDialog() }
    )
    preferenceScreen = screen
    for ((key, title, rows) in
      listOf(
        Triple("nika_865_c_ask_talk", R.string.nika_865_ask_talk, talk),
        Triple("nika_865_c_ask_cam", R.string.nika_865_ask_cam, camera),
        Triple("nika_865_c_ask_rights", R.string.nika_865_ask_rights, rights),
      )) {
      val section = addSection(screen, key, getString(title))
      for (p in rows) section.addPreference(p)
    }
    collapseCategories()
  }

  private fun item(context: Context, title: Int, summary: String, onClick: () -> Unit): Preference =
    Preference(context).apply {
      isPersistent = false
      layoutResource = R.layout.listitem_2texts
      setTitle(title)
      setSummary(summary)
      setOnPreferenceClickListener {
        onClick()
        true
      }
    }

  private fun choiceItem(context: Context, title: Int, key: String, options: List<Option>, current: String, after: ((String) -> Unit)? = null): Preference {
    val shown = options.firstOrNull { it.value == current }?.label ?: current
    return item(context, title, shown) {
      val act = activity
      if (act != null) {
        val labels = options.map { it.label }.toTypedArray()
        AlertDialog.Builder(act)
          .setTitle(title)
          .setSingleChoiceItems(labels, options.indexOfFirst { it.value == current }) { d, which ->
            SharedPreferencesUtils.getSharedPreferences(act).edit().putString(key, options[which].value).apply()
            d.dismiss()
            after?.invoke(options[which].value)
            build()
          }
          .setNegativeButton(android.R.string.cancel, null)
          .show()
      }
    }
  }

  /** The voice of the helper: a list with the button "Listen", so the voice is heard before it is chosen. */
  private fun voiceItem(context: Context, options: List<Option>, current: String): Preference {
    val shown = options.firstOrNull { it.value == current }?.label ?: current
    return item(context, R.string.nika_ask_set_voice, shown) {
      val act = activity
      if (act != null) {
        val labels = options.map { it.label }.toTypedArray()
        var picked = Math.max(0, options.indexOfFirst { it.value == current })
        val dialog =
          AlertDialog.Builder(act)
            .setTitle(R.string.nika_ask_set_voice)
            .setSingleChoiceItems(labels, picked) { _, which -> picked = which }
            .setPositiveButton(R.string.nika_ask_voice_choose) { _, _ ->
              SharedPreferencesUtils.getSharedPreferences(act).edit().putString(NikaAskSettings.P_VOICE, options[picked].value).apply()
              NikaVoiceSample.stop()
              build()
            }
            .setNeutralButton(R.string.nika_ask_voice_listen, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener { NikaVoiceSample.stop() }
            .create()
        dialog.show()
        // The button does not close the window: the person can listen to the voices one after another.
        dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).setOnClickListener { NikaVoiceSample.play(act.applicationContext, options[picked].value) }
      }
    }
  }

  private fun switchItem(context: Context, title: Int, key: String, current: Boolean): Preference =
    SwitchPreferenceCompat(context).apply {
      this.key = key
      layoutResource = R.layout.listitem_2texts
      setTitle(title)
      isChecked = current
      setOnPreferenceChangeListener { _, value ->
        SharedPreferencesUtils.getSharedPreferences(context).edit().putBoolean(key, value as Boolean).apply()
        true
      }
    }

  private fun textDialog(title: Int, current: String, multiline: Boolean, hint: Int = 0, onSave: (String) -> Unit) {
    val act = activity ?: return
    val field = EditText(act)
    field.setText(current)
    if (hint != 0) field.setHint(hint)
    field.inputType = InputType.TYPE_CLASS_TEXT or (if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
    AlertDialog.Builder(act)
      .setTitle(title)
      .setView(field)
      .setPositiveButton(android.R.string.ok) { _, _ ->
        onSave(field.text.toString().trim())
        build()
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun extraDialog() {
    val act = activity ?: return
    textDialog(R.string.nika_ask_set_extra, NikaAskSettings.extra(act), true) {
      NikaAskSettings.prefs(act).edit().putString(NikaAskSettings.P_EXTRA, it).apply()
    }
  }

  private fun modelDialog() {
    val act = activity ?: return
    textDialog(R.string.nika_ask_set_model, NikaAskSettings.liveModel(act), false) {
      NikaAskSettings.prefs(act).edit().putString(NikaAskSettings.P_LIVE_MODEL, it).apply()
    }
  }

  // ------------------------------------------------------------------ the list of subscribers

  private fun subsDialog() {
    val act = activity ?: return
    val list = NikaAskPeople.load(act)
    val labels = ArrayList<String>()
    for (sub in list) labels.add((sub.names.firstOrNull() ?: "?") + ", " + NikaAskPeople.kindLabel(act, sub.kind) + ": " + sub.value)
    labels.add(getString(R.string.nika_ask_subs_add))
    AlertDialog.Builder(act)
      .setTitle(R.string.nika_ask_set_subs)
      .setItems(labels.toTypedArray()) { _, which ->
        if (which == list.size) editSub(null) else subActions(which)
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun subActions(index: Int) {
    val act = activity ?: return
    val items = arrayOf(getString(R.string.nika_ask_subs_edit), getString(R.string.nika_ask_subs_delete))
    AlertDialog.Builder(act)
      .setTitle(R.string.nika_ask_set_subs)
      .setItems(items) { _, which ->
        val list = NikaAskPeople.load(act)
        if (index < list.size) {
          if (which == 0) {
            editSub(index)
          } else {
            list.removeAt(index)
            NikaAskPeople.save(act, list)
            build()
          }
        }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun editSub(index: Int?) {
    val act = activity ?: return
    val old = if (index != null) NikaAskPeople.load(act).getOrNull(index) else null
    textDialog(R.string.nika_ask_subs_names, old?.names?.joinToString(", ").orEmpty(), false) { namesText ->
      val names = namesText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
      if (names.isNotEmpty()) {
        val kinds = listOf("phone", "telegram", "viber", "whatsapp")
        val labels = kinds.map { NikaAskPeople.kindLabel(act, it) }.toTypedArray()
        AlertDialog.Builder(act)
          .setTitle(R.string.nika_ask_subs_kind)
          .setSingleChoiceItems(labels, kinds.indexOf(old?.kind ?: "phone")) { d, which ->
            d.dismiss()
            textDialog(R.string.nika_ask_subs_value, old?.value.orEmpty(), false) { value ->
              if (value.isNotEmpty()) {
                val list = NikaAskPeople.load(act)
                val sub = NikaAskPeople.Sub(names, kinds[which], value)
                if (index != null && index < list.size) list[index] = sub else list.add(sub)
                NikaAskPeople.save(act, list)
              }
            }
          }
          .setNegativeButton(android.R.string.cancel, null)
          .show()
      }
    }
  }
}
