/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.nikafocus

import android.content.Context
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.macros.NikaCatMove
import com.google.android.accessibility.talkback.macros.NikaMacroActions
import com.google.android.accessibility.talkback.macros.NikaVoiceCmds

/**
 * Nika 847: every action of Nika is in the group where a person looks for it. Before, most of them were in "Focus" and in
 * "Additional". The values of the actions do not change, so what is on the gestures and the keys stays.
 */
object NikaActionGroups {
  const val VERTICAL = 1
  const val VOICE = 2
  const val AI = 3
  const val TEXT = 4
  const val CALLS = 5
  const val NOTIFICATIONS = 6
  const val APPS = 7
  const val SHARE = 8
  const val PHONE = 9
  const val FOCUS = 10

  @JvmStatic
  fun titleRes(group: Int): Int =
    when (group) {
      VERTICAL -> R.string.nika_v168_cat_nav
      VOICE -> R.string.nika_vc_category
      AI -> R.string.nika_ag_ai
      TEXT -> R.string.nika_ag_text
      CALLS -> R.string.nika_call_category
      NOTIFICATIONS -> R.string.nika_ag_notifications
      APPS -> R.string.nika_ag_apps
      SHARE -> R.string.nika_ag_share
      PHONE -> R.string.nika_ag_phone
      else -> R.string.nika_ag_focus
    }

  /** The group of an action of the lists [NikaFocusActions.ACTIONS] and [NikaMacroActions.FIXED]; 0 is for the macros. */
  @JvmStatic
  fun groupOf(value: String): Int =
    when (value) {
      NikaVoiceCmds.ACTION_LISTEN -> VOICE
      NikaOcr.PICTURE, NikaOcr.DESCRIBE, NikaBeMyEyes.ITEM, NikaBeMyEyes.SCREEN,
      NikaGeminiVisual.VALUE, NikaGeminiVisual.START, NikaGeminiVisual.END_VALUE -> AI
      NikaBeMyEyes.CALL -> CALLS
      NikaExtras.CLIP_OLDER, NikaExtras.CLIP_NEWER, NikaExtras.CLIP_CLEAR, NikaExtras.COPY_SEL, NikaDictation.VALUE,
      NikaQuickActions.SEND, NikaQuickActions.SPACE, NikaQuickActions.EMOJI, NikaQuickActions.SYMBOLS,
      NikaValueActions.CURSOR_LEFT, NikaValueActions.CURSOR_RIGHT -> TEXT
      NikaReadNotifs.VALUE, NikaRepeatNotif.VALUE, NikaExtras.QUIET -> NOTIFICATIONS
      NikaV129Actions.LAST_APP, NikaV129Actions.RECENT_NEXT, NikaV129Actions.RECENT_PREV -> APPS
      NikaQuickActions.SHARE_ITEM, NikaQuickActions.SHARE_SCREEN, NikaLinkActions.VALUE -> SHARE
      NikaQuickActions.LOCATION, NikaQuickActions.NFC, NikaValueActions.SETTING_NEXT, NikaValueActions.SETTING_PREV,
      NikaValueActions.VALUE_NEXT, NikaValueActions.VALUE_PREV, NikaValueActions.SLIDER_UP, NikaValueActions.SLIDER_DOWN -> PHONE
      NikaV129Actions.TOUCH_LOCK, NikaReaderSwitch.ACTION -> PHONE
      com.google.android.accessibility.talkback.keyactions.NikaKeySets.WHICH, com.google.android.accessibility.talkback.keyactions.NikaKeySets.NEXT, com.google.android.accessibility.talkback.keyactions.NikaKeySets.NORMAL -> PHONE
      com.google.android.accessibility.talkback.plus.NikaLitePhoto.ACTION -> PHONE
      NikaDeleteActions.BACK, NikaDeleteActions.FWD, NikaDeleteActions.WORD_BACK, NikaDeleteActions.WORD_FWD -> TEXT
      NikaMacroActions.HOLD_FOCUS -> FOCUS
      else ->
        when (NikaCatMove.kind(value)) {
          NikaCatMove.NAV -> VERTICAL
          NikaCatMove.EDIT -> TEXT
          NikaCatMove.VOICE -> AI
          else -> if (NikaMacroActions.FIXED.any { it.value == value }) 0 else FOCUS
        }
    }

  /** The actions of a group as {value, text}, in the order of the lists. */
  @JvmStatic
  fun items(context: Context, group: Int): List<Array<String>> {
    val all =
      NikaFocusActions.ACTIONS.map { Pair(it.value, it.labelRes) } +
        NikaMacroActions.FIXED.map { Pair(it.value, it.labelRes) } +
        NikaMacroActions.CALLS.map { Pair(it.value, it.labelRes) }
    // SmartKey 123: the actions of the speech are in the group of the speech; Be My Eyes is only on a phone that has it.
    val other = setOf(NikaV129Actions.RESET_SPEECH, NikaV129Actions.SPEECH_VOL_UP, NikaV129Actions.SPEECH_VOL_DOWN)
    val calls = NikaMacroActions.CALLS.map { it.value }.toSet()
    val mine = all.filter { it.first !in other && (it.first != NikaBeMyEyes.CALL || NikaDescribe.hasEyes(context)) && (it.first != com.google.android.accessibility.talkback.plus.NikaLitePhoto.ACTION || com.google.android.accessibility.talkback.plus.NikaLitePhoto.hasCamera(context)) }.filter { (if (it.first in calls) CALLS else groupOf(it.first)) == group }
    // The calls of the phone are first, the volunteer is after them.
    val sorted = if (group == CALLS) mine.sortedBy { if (it.first in calls) 0 else 1 } else mine
    return sorted.map { arrayOf(it.first, context.getString(it.second)) }
  }
}
