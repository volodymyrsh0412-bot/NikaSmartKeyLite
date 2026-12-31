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

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.ContactsContract
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.talkback.ask.NikaAiKeys
import com.google.android.accessibility.talkback.macros.NikaKeepAlive
import com.google.android.accessibility.talkback.macros.NikaMacroActions
import com.google.android.accessibility.talkback.macros.NikaMacros
import com.google.android.accessibility.talkback.macros.NikaReadyCmds
import com.google.android.accessibility.talkback.macros.NikaVoiceCmds
import com.google.android.accessibility.talkback.macros.NikaVoiceEngines
import com.google.android.accessibility.talkback.macros.NikaVoiceWords
import com.google.android.accessibility.utils.NikaBeep
import com.google.android.accessibility.utils.SharedPreferencesUtils

/** Nika: voice commands: add a command, the created commands, and the settings of the commands. */
class VoiceCommandsFragment : NikaKeysBaseFragment(R.xml.nika_list_preferences) {
  override val collapseSections: Boolean = false

  override fun getTitle(): CharSequence = getText(R.string.nika_vc_title)

  override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
    super.onCreatePreferences(savedInstanceState, rootKey)
    rebuild()
  }

  override fun onResume() {
    super.onResume()
    rebuild()
  }

  /** Nika 847: the ready commands are in groups, the commands of the person are a group too (before: Nika 843, Nika 844, NikaMediaActions). */
  private fun rebuild() {
    val ctx = context ?: return
    val group: PreferenceGroup = preferenceScreen ?: return
    group.removeAll()
    val note = Preference(group.context)
    note.title = getString(R.string.nika_vc_note)
    note.isPersistent = false
    note.isSelectable = false
    group.addPreference(note)

    val watch = com.google.android.accessibility.talkback.watch.NikaWatch.isWatch()
    val all = if (watch) emptyList() else NikaReadyCmds.all(ctx)
    if (!watch) {
      row(group, getString(R.string.nika_rc_find), null) { find() }
      for (g in NikaReadyCmds.GROUPS) {
        val list = all.filter { it.group == g.id }
        val on = NikaReadyCmds.groupOn(ctx, g)
        val open = g.id in openGroups
        val state = getString(if (on) R.string.nika_rg_on else R.string.nika_rg_off) + ", " + getString(R.string.nika_rg_count, list.size)
        toggle(group, getString(g.titleRes), open, state, R.string.nika_865_x_vc) {
          if (!openGroups.remove(g.id)) openGroups.add(g.id)
          rebuild()
        }
        if (!open) continue
        val sw = androidx.preference.SwitchPreferenceCompat(group.context)
        sw.isPersistent = false
        sw.title = getString(R.string.nika_rg_switch, getString(g.titleRes))
        sw.isChecked = on
        sw.setOnPreferenceChangeListener { _, value ->
          NikaReadyCmds.setGroupOn(ctx, g, value as Boolean)
          // The rows below change after the switch has said its state.
          view?.postDelayed({ if (isAdded) rebuild() }, 700)
          true
        }
        group.addPreference(sw)
        for (r in list) row(group, r.label, summaryOf(r)) { readyMenu(r) }
      }
    }

    val list = NikaVoiceCmds.load(ctx)
    toggle(group, getString(R.string.nika_rg_own), openList, getString(R.string.nika_rg_count, list.size)) {
      openList = !openList
      rebuild()
    }
    if (openList) {
      row(group, getString(R.string.nika_rc_add_own), null) { askPhrases(null) }
      for (c in list) {
        row(group, c.phrases.joinToString("; "), c.label) { commandMenu(c) }
      }
    }

    toggle(group, getString(R.string.nika_vs_title), openSounds) {
      openSounds = !openSounds
      rebuild()
    }
    if (openSounds) sounds(group)

    toggle(group, getString(R.string.nika_vc_settings), openSettings) {
      openSettings = !openSettings
      rebuild()
    }
    if (openSettings) {
      val power = NikaVoiceCmds.power(ctx)
      row(
        group,
        getString(R.string.nika_vc_power),
        getString(
          when (power) {
            NikaVoiceCmds.POWER_DOUBLE -> R.string.nika_vc_power_double
            NikaVoiceCmds.POWER_TRIPLE -> R.string.nika_vc_power_triple
            else -> R.string.nika_vc_power_off
          }
        ) + ". " + getString(R.string.nika_vc_power_warn),
      ) {
        choosePower()
      }

      val engine = NikaVoiceEngines.find(NikaVoiceCmds.engine(ctx))
      row(group, getString(R.string.nika_vc_engine), getString(engine.titleRes) + ". " + getString(engine.noteRes)) {
        chooseEngine()
      }
      row(group, getString(R.string.nika_vc_lang), languageName(NikaVoiceCmds.language(ctx))) { chooseLanguage() }
      if (!watch) {
        val ai = androidx.preference.SwitchPreferenceCompat(group.context)
        ai.isPersistent = false
        ai.title = getString(R.string.nika_rc_ai)
        ai.summary = getString(R.string.nika_rc_ai_note)
        ai.isChecked = pref().getBoolean(NikaReadyCmds.PREF_AI, false)
        ai.setOnPreferenceChangeListener { _, value ->
          pref().edit().putBoolean(NikaReadyCmds.PREF_AI, value as Boolean).apply()
          true
        }
        group.addPreference(ai)
      }
    }
  }

  // ---------------------------------------------------------------- Nika 847: the greeting and the signals

  private val greets =
    listOf(
      NikaVoiceCmds.GREET_NAME to R.string.nika_vc_greet_mode_name,
      NikaVoiceCmds.GREET_HELLO to R.string.nika_vc_greet_mode_hello,
      NikaVoiceCmds.GREET_SPEAK to R.string.nika_vs_greet_speak,
      NikaVoiceCmds.GREET_OWN to R.string.nika_vs_greet_own,
      NikaVoiceCmds.GREET_BEEP to R.string.nika_vc_greet_mode_beep,
    )

  private fun soundName(id: String): String =
    getString(
      when (id) {
        NikaBeep.SOFT -> R.string.nika_vs_soft
        NikaBeep.DOUBLE -> R.string.nika_vs_double
        NikaBeep.RISING -> R.string.nika_vs_rising
        NikaBeep.FALLING -> R.string.nika_vs_falling
        NikaBeep.CLICK -> R.string.nika_vs_click
        else -> R.string.nika_vs_short
      }
    )

  private fun levelName(id: String): String =
    getString(
      when (id) {
        NikaBeep.QUIET -> R.string.nika_vs_quiet
        NikaBeep.LOUD -> R.string.nika_vs_loud
        else -> R.string.nika_vs_medium
      }
    )

  private fun sounds(group: PreferenceGroup) {
    val ctx = context ?: return
    val mode = NikaVoiceCmds.greetMode(ctx)
    row(group, getString(R.string.nika_vc_greet_mode), getString((greets.firstOrNull { it.first == mode } ?: greets[0]).second)) { chooseGreet() }
    if (mode == NikaVoiceCmds.GREET_NAME) {
      row(group, getString(R.string.nika_vc_name), NikaVoiceCmds.userName(ctx).ifEmpty { getString(R.string.nika_vc_name_empty) }) {
        askText(R.string.nika_vc_name, NikaVoiceCmds.userName(ctx)) { text ->
          pref().edit().putString(NikaVoiceCmds.PREF_NAME, text.trim()).apply()
          rebuild()
        }
      }
    }
    if (mode == NikaVoiceCmds.GREET_OWN) row(group, getString(R.string.nika_vs_greet_own), NikaVoiceCmds.greetText(ctx)) { askGreet() }
    val kinds =
      listOf(
        NikaBeep.START to R.string.nika_vs_start,
        NikaBeep.STOP to R.string.nika_vs_stop,
        NikaBeep.DONE to R.string.nika_vs_done,
      )
    for ((kind, title) in kinds) {
      val state = if (NikaBeep.voiceOn(ctx, kind)) soundName(NikaBeep.voiceSound(ctx, kind)) else getString(R.string.nika_vs_none)
      row(group, getString(title), state) { chooseSound(kind, title) }
    }
    row(group, getString(R.string.nika_vs_level), levelName(NikaBeep.voiceLevel(ctx))) {
      choose(R.string.nika_vs_level, NikaBeep.LEVELS.map { levelName(it) }, NikaBeep.LEVELS.indexOf(NikaBeep.voiceLevel(ctx))) {
        pref().edit().putString(NikaBeep.PREF_VOICE_LEVEL, NikaBeep.LEVELS[it]).apply()
        NikaBeep.sound(ctx, NikaBeep.voiceSound(ctx, NikaBeep.START))
        rebuild()
      }
    }
    val shake = androidx.preference.SwitchPreferenceCompat(group.context)
    shake.isPersistent = false
    shake.title = getString(R.string.nika_vs_vibrate)
    shake.isChecked = NikaBeep.voiceVibrate(ctx)
    shake.setOnPreferenceChangeListener { _, value ->
      pref().edit().putBoolean(NikaBeep.PREF_VOICE_VIBRATE, value as Boolean).apply()
      true
    }
    group.addPreference(shake)
  }

  private fun chooseSound(kind: Int, title: Int) {
    val ctx = context ?: return
    val names = listOf(getString(R.string.nika_vs_none)) + NikaBeep.SOUNDS.map { soundName(it) }
    val now = if (NikaBeep.voiceOn(ctx, kind)) NikaBeep.SOUNDS.indexOf(NikaBeep.voiceSound(ctx, kind)) + 1 else 0
    choose(title, names, now) { which ->
      val edit = pref().edit().putBoolean(NikaBeep.PREF_VOICE_ON + kind, which > 0)
      if (which > 0) edit.putString(NikaBeep.PREF_VOICE_SOUND + kind, NikaBeep.SOUNDS[which - 1])
      edit.apply()
      if (which > 0) NikaBeep.sound(ctx, NikaBeep.SOUNDS[which - 1])
      rebuild()
    }
  }

  /** One of [names]; the chosen one is marked. */
  private fun choose(title: Int, names: List<String>, now: Int, onPick: (Int) -> Unit) {
    val act = activity ?: return
    AlertDialog.Builder(act)
      .setTitle(title)
      .setSingleChoiceItems(names.toTypedArray(), now) { dialog, which ->
        dialog.dismiss()
        onPick(which)
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun askGreet() {
    val ctx = context ?: return
    askText(R.string.nika_vs_greet_own, NikaVoiceCmds.greetText(ctx)) { text ->
      pref().edit().putString(NikaVoiceCmds.PREF_GREET_TEXT, text.trim()).apply()
      rebuild()
    }
  }

  // ---------------------------------------------------------------- Nika 836: the ready commands

  private val openGroups = HashSet<String>()
  private var openSounds = false

  private fun summaryOf(r: NikaReadyCmds.Ready): String {
    val ctx = requireContext()
    val state = getString(if (NikaReadyCmds.enabled(ctx, r.id)) R.string.nika_rc_state_on else R.string.nika_rc_state_off)
    return state + ". " + getString(R.string.nika_rc_say, NikaReadyCmds.shownWords(ctx, r))
  }

  private fun find() {
    askText(R.string.nika_rc_find, "") { text ->
      val act = activity ?: return@askText
      if (text.isBlank()) return@askText
      val found = NikaReadyCmds.search(act, text)
      val words = NikaVoiceWords.fold(text)
      val own = NikaVoiceCmds.load(act).filter { c -> (c.phrases + c.label).any { NikaVoiceWords.fold(it).contains(words) } }
      val titles = NikaReadyCmds.GROUPS.associate { it.id to getString(it.titleRes) }
      val names =
        own.map { it.phrases.joinToString("; ") + ". " + getString(R.string.nika_rg_own) } +
          found.map { it.label + ". " + titles[it.group] + ". " + NikaReadyCmds.shownWords(act, it) }
      if (names.isEmpty()) {
        Toast.makeText(act, R.string.nika_rc_not_found, Toast.LENGTH_LONG).show()
        return@askText
      }
      pickFrom(R.string.nika_rc_find, names) { if (it < own.size) commandMenu(own[it]) else readyMenu(found[it - own.size]) }
    }
  }

  private fun readyMenu(r: NikaReadyCmds.Ready) {
    val act = activity ?: return
    val on = NikaReadyCmds.enabled(act, r.id)
    val items = ArrayList<Pair<String, () -> Unit>>()
    items.add(
      getString(if (on) R.string.nika_rc_turn_off else R.string.nika_rc_turn_on) to
        {
          NikaReadyCmds.setEnabled(act, r.id, !on)
          rebuild()
        }
    )
    if (r.id != NikaReadyCmds.CALL && r.id != NikaReadyCmds.OPEN) {
      items.add(
        getString(R.string.nika_rc_words) to
          {
            askText(R.string.nika_rc_words, NikaReadyCmds.ownWords(act, r.id)) { text ->
              NikaReadyCmds.setOwnWords(act, r.id, text)
              rebuild()
            }
          }
      )
      items.add(
        getString(R.string.nika_vc_test) to { TalkBackService.getInstance()?.let { NikaReadyCmds.run(it, r) } ?: Unit }
      )
    }
    AlertDialog.Builder(act)
      .setTitle(r.label)
      .setItems(items.map { it.first }.toTypedArray()) { _, which -> items[which].second() }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private var openSettings = false
  private var openList = false

  /** A folding header: it says whether the group below is open. */
  private fun toggle(group: PreferenceGroup, title: String, open: Boolean, state: String = "", explain: Int = 0, click: () -> Unit) {
    val p = NikaHeadingPreference(group.context)
    if (explain != 0) NikaExplain.tell(p, explain)
    p.title = title
    p.summary = (if (state.isEmpty()) "" else "$state, ") + getString(if (open) R.string.nika_vc_expanded else R.string.nika_vc_collapsed)
    p.isPersistent = false
    p.setOnPreferenceClickListener {
      click()
      true
    }
    group.addPreference(p)
  }

  private fun pref() = SharedPreferencesUtils.getSharedPreferences(requireContext())

  private fun row(group: PreferenceGroup, title: String, summary: String?, click: () -> Unit) {
    val p = Preference(group.context)
    p.title = title
    p.summary = summary
    p.isPersistent = false
    p.setOnPreferenceClickListener {
      click()
      true
    }
    group.addPreference(p)
  }

  private fun applyTrigger() {
    TalkBackService.getInstance()?.let { NikaKeepAlive.apply(it) }
  }

  private fun choosePower() {
    val act = activity ?: return
    val ids = listOf(NikaVoiceCmds.POWER_OFF, NikaVoiceCmds.POWER_DOUBLE, NikaVoiceCmds.POWER_TRIPLE)
    val names =
      arrayOf(getString(R.string.nika_vc_power_off), getString(R.string.nika_vc_power_double), getString(R.string.nika_vc_power_triple))
    AlertDialog.Builder(act)
      .setTitle(R.string.nika_vc_power)
      .setItems(names) { _, which ->
        pref().edit().putString(NikaVoiceCmds.PREF_POWER, ids[which]).apply()
        applyTrigger()
        rebuild()
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun chooseGreet() {
    val ctx = context ?: return
    choose(R.string.nika_vc_greet_mode, greets.map { getString(it.second) }, greets.indexOfFirst { it.first == NikaVoiceCmds.greetMode(ctx) }) {
      pref().edit().putString(NikaVoiceCmds.PREF_GREET, greets[it].first).apply()
      rebuild()
      if (greets[it].first == NikaVoiceCmds.GREET_OWN) askGreet()
    }
  }

  private fun chooseEngine() {
    val act = activity ?: return
    val all = NikaVoiceEngines.ALL
    AlertDialog.Builder(act)
      .setTitle(R.string.nika_vc_engine)
      .setItems(all.map { getString(it.titleRes) + ". " + getString(it.noteRes) }.toTypedArray()) { _, which ->
        pref().edit().putString(NikaVoiceCmds.PREF_ENGINE, all[which].id).apply()
        NikaAiKeys.makeFirst(act, NikaAiKeys.COMMANDS, all[which].id)
        rebuild()
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun askText(title: Int, initial: String, onOk: (String) -> Unit) {
    val act = activity ?: return
    val edit = EditText(act)
    edit.inputType = InputType.TYPE_CLASS_TEXT
    edit.setText(initial)
    edit.setSelectAllOnFocus(true)
    val dialog =
      AlertDialog.Builder(act)
        .setTitle(title)
        .setView(edit)
        .setPositiveButton(android.R.string.ok) { _, _ -> onOk(edit.text.toString()) }
        .setNegativeButton(android.R.string.cancel, null)
        .setNeutralButton(R.string.nika_vc_clear, null)
        .create()
    dialog.show()
    // "Clear" empties the field and keeps the window open.
    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
      edit.setText("")
      edit.requestFocus()
    }
  }

  // ---------------------------------------------------------------- one command

  private fun save(old: NikaVoiceCmds.Cmd?, new: NikaVoiceCmds.Cmd?) {
    val ctx = context ?: return
    val list = NikaVoiceCmds.load(ctx)
    val at = list.indexOfFirst { it.id == old?.id }
    if (at >= 0) list.removeAt(at)
    if (new != null) list.add(if (at >= 0) at else list.size, new)
    NikaVoiceCmds.save(ctx, list)
    rebuild()
  }

  private fun commandMenu(c: NikaVoiceCmds.Cmd) {
    val act = activity ?: return
    val items =
      arrayOf(
        getString(R.string.nika_vc_test),
        getString(R.string.nika_vc_change_phrases),
        getString(R.string.nika_vc_change_action),
        getString(R.string.nika_vr_remove),
      )
    AlertDialog.Builder(act)
      .setTitle(c.name)
      .setItems(items) { _, which ->
        when (which) {
          0 -> TalkBackService.getInstance()?.let { NikaVoiceCmds.run(it, c) }
          1 -> askPhrases(c)
          2 -> askKind(c, c.phrases)
          else -> save(c, null)
        }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun askPhrases(old: NikaVoiceCmds.Cmd?) {
    askText(R.string.nika_vc_phrases, old?.phrases?.joinToString("; ") ?: "") { text ->
      val phrases = text.split(";", "\n").map { it.trim() }.filter { it.isNotEmpty() }
      if (phrases.isEmpty()) return@askText
      context?.let { ctx ->
        NikaReadyCmds.sameWords(ctx, phrases)?.let {
          Toast.makeText(ctx, getString(R.string.nika_rc_same, it), Toast.LENGTH_LONG).show()
        }
      }
      if (old != null) save(old, NikaVoiceCmds.Cmd(old.id, phrases, old.kind, old.value, old.label)) else askKind(null, phrases)
    }
  }

  private fun askKind(old: NikaVoiceCmds.Cmd?, phrases: List<String>) {
    val act = activity ?: return
    val items =
      arrayOf(
        getString(R.string.nika_vc_kind_action),
        getString(R.string.nika_vc_kind_macro),
        getString(R.string.nika_vc_kind_app),
        getString(R.string.nika_vc_kind_call),
        getString(R.string.nika_vc_kind_viber),
        getString(R.string.nika_vc_kind_telegram),
        getString(R.string.nika_vc_kind_whatsapp),
      )
    AlertDialog.Builder(act)
      .setTitle(R.string.nika_vc_kind)
      .setItems(items) { _, which ->
        when (which) {
          0 -> pickAction(old, phrases)
          1 -> pickMacro(old, phrases)
          2 -> pickApp(old, phrases)
          3 -> askNumber(old, phrases)
          4 -> askMessenger(old, phrases, com.google.android.accessibility.talkback.macros.NikaMessengerCall.KIND_VIBER, "Viber")
          5 -> askMessenger(old, phrases, com.google.android.accessibility.talkback.macros.NikaMessengerCall.KIND_TELEGRAM, "Telegram")
          else -> askMessenger(old, phrases, com.google.android.accessibility.talkback.macros.NikaMessengerCall.KIND_WHATSAPP, "WhatsApp")
        }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private var pendingOld: NikaVoiceCmds.Cmd? = null
  private var pendingPhrases: List<String> = emptyList()

  private val pickPhone =
    registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      val uri = result.data?.data
      if (result.resultCode == Activity.RESULT_OK && uri != null) {
        try {
          requireContext()
            .contentResolver
            .query(
              uri,
              arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
              null,
              null,
              null,
            )
            ?.use { c ->
              if (c.moveToFirst()) {
                val number = (c.getString(0) ?: "").filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
                val name = c.getString(1) ?: number
                if (number.isNotEmpty()) askCallMode(pendingOld, pendingPhrases, number, name)
              }
            }
        } catch (e: RuntimeException) {
          Toast.makeText(requireContext(), R.string.nika_vc_no_contact, Toast.LENGTH_LONG).show()
        }
      }
    }

  private fun askMessenger(old: NikaVoiceCmds.Cmd?, phrases: List<String>, kind: String, app: String) {
    askText(R.string.nika_vc_msg_hint, "") { text ->
      val v = text.trim()
      if (v.isNotEmpty()) finish(old, phrases, kind, v, getString(R.string.nika_vc_msg_label, app, v))
    }
  }
  private fun askNumber(old: NikaVoiceCmds.Cmd?, phrases: List<String>) {
    val act = activity ?: return
    AlertDialog.Builder(act)
      .setTitle(R.string.nika_vc_number_how)
      .setItems(arrayOf(getString(R.string.nika_vc_number_type), getString(R.string.nika_vc_number_contact))) { _, which ->
        if (which == 0) {
          askText(R.string.nika_vc_number, "") { text ->
            val number = text.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
            if (number.isNotEmpty()) askCallMode(old, phrases, number, number)
          }
        } else {
          pendingOld = old
          pendingPhrases = phrases
          try {
            pickPhone.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
          } catch (e: RuntimeException) {
            Toast.makeText(act, R.string.nika_vc_no_contact, Toast.LENGTH_LONG).show()
          }
        }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  /** How to call: straight through the phone (no question), or let the system ask which app. */
  private fun askCallMode(old: NikaVoiceCmds.Cmd?, phrases: List<String>, number: String, who: String) {
    val act = activity ?: return
    AlertDialog.Builder(act)
      .setTitle(R.string.nika_vc_mode_title)
      .setItems(arrayOf(getString(R.string.nika_vc_mode_phone), getString(R.string.nika_vc_mode_ask))) { _, which ->
        if (which == 0) {
          finish(old, phrases, NikaVoiceCmds.KIND_CALL_PHONE, number, getString(R.string.nika_vc_label_callphone, who))
        } else {
          finish(old, phrases, NikaVoiceCmds.KIND_CALL, number, getString(R.string.nika_vc_label_call, who))
        }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private val languages = listOf("" to "", "uk" to "Українська", "ru" to "Русский", "be" to "Беларуская", "pl" to "Polski", "en" to "English")

  private fun languageName(code: String): String =
    languages.firstOrNull { it.first == code }?.let { if (it.first.isEmpty()) getString(R.string.nika_vc_lang_auto) else it.second }
      ?: code

  private fun chooseLanguage() {
    val act = activity ?: return
    AlertDialog.Builder(act)
      .setTitle(R.string.nika_vc_lang)
      .setItems(languages.map { languageName(it.first) }.toTypedArray()) { _, which ->
        pref().edit().putString(NikaVoiceCmds.PREF_LANG, languages[which].first).apply()
        rebuild()
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  private fun finish(old: NikaVoiceCmds.Cmd?, phrases: List<String>, kind: String, value: String, label: String) {
    save(old, NikaVoiceCmds.Cmd(old?.id ?: NikaVoiceCmds.newId(), phrases, kind, value, label))
  }

  private fun pickFrom(title: Int, names: List<String>, onPick: (Int) -> Unit) {
    val act = activity ?: return
    if (names.isEmpty()) {
      Toast.makeText(act, R.string.nika_vc_empty_list, Toast.LENGTH_LONG).show()
      return
    }
    AlertDialog.Builder(act)
      .setTitle(title)
      .setItems(names.toTypedArray()) { _, which -> onPick(which) }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  /** Nika 847: the same groups as in the list of the gestures: the group first, then the action. */
  private fun pickAction(old: NikaVoiceCmds.Cmd?, phrases: List<String>) {
    val act = activity ?: return
    val groups = LinkedHashMap<String, MutableList<Array<String>>>()
    for (g in GestureListPreference.nikaActionGroups(act)) {
      if (g[1] == NikaVoiceCmds.ACTION_LISTEN || NikaVoiceCmds.isCmdAction(g[1])) continue
      groups.getOrPut(g[0].ifEmpty { getString(R.string.nika_mm_other) }) { mutableListOf() }.add(g)
    }
    val names = groups.keys.toList()
    pickFrom(R.string.nika_vc_kind_action, names) { at ->
      val list = groups.getValue(names[at])
      pickFrom(R.string.nika_vc_kind_action, list.map { it[2] }) {
        finish(old, phrases, NikaVoiceCmds.KIND_ACTION, list[it][1], list[it][2])
      }
    }
  }

  private fun pickMacro(old: NikaVoiceCmds.Cmd?, phrases: List<String>) {
    val ctx = context ?: return
    val macros = NikaMacros.load(ctx)
    pickFrom(R.string.nika_vc_kind_macro, macros.map { it.name }) {
      finish(
        old,
        phrases,
        NikaVoiceCmds.KIND_ACTION,
        NikaMacroActions.actionOf(macros[it].id),
        getString(R.string.nika_vc_label_macro, macros[it].name),
      )
    }
  }

  private fun pickApp(old: NikaVoiceCmds.Cmd?, phrases: List<String>) {
    val ctx = context ?: return
    val pm = ctx.packageManager
    val apps =
      pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { Pair(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
        .distinctBy { it.second }
        .sortedBy { it.first.lowercase() }
    pickFrom(R.string.nika_vc_kind_app, apps.map { it.first }) {
      finish(old, phrases, NikaVoiceCmds.KIND_APP, apps[it].second, getString(R.string.nika_vc_label_app, apps[it].first))
    }
  }
}
