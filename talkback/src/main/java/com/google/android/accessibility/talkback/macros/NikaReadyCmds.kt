/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.macros

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.StringRes
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.TalkBackService
import com.google.android.accessibility.talkback.nikafocus.NikaBeMyEyes
import com.google.android.accessibility.talkback.nikafocus.NikaExtras
import com.google.android.accessibility.talkback.nikafocus.NikaOcr
import com.google.android.accessibility.talkback.nikafocus.NikaQuickActions
import com.google.android.accessibility.talkback.nikafocus.NikaSmartEdit
import com.google.android.accessibility.talkback.nikafocus.NikaSmartVoice
import com.google.android.accessibility.talkback.watch.NikaWatch
import com.google.android.accessibility.utils.NikaBeep
import com.google.android.accessibility.utils.NikaDiag
import com.google.android.accessibility.utils.SharedPreferencesUtils

/**
 * Nika 836, 847: the ready voice commands of the phone, in groups. A group and each of its commands can be turned off, and
 * own words can be added to a command. The commands of the person win. The words of all the languages are understood
 * together. On a watch the ready commands are in the list itself (see [NikaWatch]), so here they are always off.
 */
object NikaReadyCmds {
  /** The switch of the versions before 847: it is the default of the groups that were there. */
  const val PREF_ON = "nika_vc_ready_on"
  const val PREF_AI = "nika_vc_ai"
  private const val PREF_GROUP = "nika_vc_group_"
  private const val PREF_OFF = "nika_vc_ready_off"
  private const val PREF_WORDS = "nika_vc_ready_words_"
  private const val GLOBAL = "global"
  private const val HELP = "help"
  const val CALL = "call"
  const val OPEN = "open"
  private const val VOLUNTEER = "volunteer"
  private const val TOGGLE = "play"

  class Group(val id: String, @StringRes val titleRes: Int, val byDefault: Boolean)

  val GROUPS =
    listOf(
      Group("main", R.string.nika_rg_main, true),
      Group("media", R.string.nika_rg_media, true),
      Group("calls", R.string.nika_rg_calls, true),
      Group("reading", R.string.nika_rg_reading, false),
      Group("editing", R.string.nika_rg_editing, false),
      Group("navigation", R.string.nika_rg_navigation, false),
      Group("ai", R.string.nika_rg_ai, false),
    )

  /** [words] are the phrases of the five languages: uk, ru, be, pl, en. */
  class Ready(
    val id: String,
    val group: String,
    val label: String,
    val kind: String,
    val value: String,
    val words: List<String>,
    val needsField: Boolean = false,
  )

  private fun prefs(context: Context) = SharedPreferencesUtils.getSharedPreferences(context)

  fun groupOn(context: Context, group: Group): Boolean {
    if (NikaWatch.isWatch()) return false
    val p = prefs(context)
    val key = PREF_GROUP + group.id
    if (p.contains(key)) return p.getBoolean(key, false)
    // Who had turned the ready commands on keeps the reading ones too.
    if (p.contains(PREF_ON)) return p.getBoolean(PREF_ON, false) && (group.byDefault || group.id == "reading")
    return group.byDefault
  }

  fun setGroupOn(context: Context, group: Group, on: Boolean) = prefs(context).edit().putBoolean(PREF_GROUP + group.id, on).apply()

  @JvmStatic fun on(context: Context): Boolean = GROUPS.any { groupOn(context, it) }

  private fun offSet(context: Context): Set<String> = prefs(context).getStringSet(PREF_OFF, emptySet()) ?: emptySet()

  fun enabled(context: Context, id: String): Boolean = id !in offSet(context)

  fun setEnabled(context: Context, id: String, on: Boolean) {
    val off = HashSet(offSet(context))
    if (on) off.remove(id) else off.add(id)
    prefs(context).edit().putStringSet(PREF_OFF, off).apply()
  }

  fun ownWords(context: Context, id: String): String = prefs(context).getString(PREF_WORDS + id, "") ?: ""

  fun setOwnWords(context: Context, id: String, words: String) {
    prefs(context).edit().putString(PREF_WORDS + id, words.trim()).apply()
  }

  fun split(words: String): List<String> = words.split(";", "\n").map { it.trim() }.filter { it.isNotEmpty() }

  private fun languageIndex(context: Context): Int =
    listOf("uk", "ru", "be", "pl").indexOf(context.resources.configuration.locales[0].language).let { if (it < 0) 4 else it }

  /** Own words first, then the words of the language of Nika, then the other ones. */
  fun phrases(context: Context, ready: Ready): List<String> {
    val i = languageIndex(context)
    val mine = ready.words.getOrNull(i).orEmpty()
    val others = ready.words.filterIndexed { j, _ -> j != i }
    return (split(ownWords(context, ready.id)) + split(mine) + others.flatMap(::split)).distinct()
  }

  /** The words for the screen: only of the person and of the language of Nika. */
  fun shownWords(context: Context, ready: Ready): String =
    (split(ownWords(context, ready.id)) + split(ready.words.getOrNull(languageIndex(context)).orEmpty())).distinct().joinToString("; ")

  fun all(context: Context): List<Ready> {
    fun s(id: Int) = context.getString(id)
    val out = ArrayList<Ready>()
    var group = ""
    fun act(id: String, label: Int, value: String, vararg words: String) =
      out.add(Ready(id, group, s(label), NikaVoiceCmds.KIND_ACTION, value, words.toList()))
    fun edit(id: String, label: Int, value: String, vararg words: String) =
      out.add(Ready(id, group, s(label), NikaVoiceCmds.KIND_ACTION, value, words.toList(), needsField = true))
    fun global(id: String, label: Int, action: Int, vararg words: String) =
      out.add(Ready(id, group, s(label), GLOBAL, action.toString(), words.toList()))

    group = "main"
    act("home", R.string.shortcut_home, s(R.string.shortcut_value_home),
      "додому; головний екран; на головний екран; домашній екран; домашня сторінка; головна сторінка; головна; робочий стіл",
      "домой; главный экран; на главный экран; домашний экран; домашняя страница; главная страница; главная; рабочий стол",
      "дадому; галоўны экран; на галоўны экран; хатні экран; галоўная; працоўны стол",
      "ekran główny; na ekran główny; strona główna; pulpit; do domu",
      "go home; home; home screen; main screen; desktop")
    act("back", R.string.shortcut_back, s(R.string.shortcut_value_back),
      "назад; повернись назад; повернутися назад", "назад; вернись назад; вернуться назад", "назад; вярніся назад; вярнуцца назад",
      "wstecz; wróć; cofnij", "back; go back")
    act("recents", R.string.shortcut_overview, s(R.string.shortcut_value_overview),
      "недавні програми; недавні; нещодавні програми; нещодавні; останні програми; останні; огляд; відкриті програми",
      "недавние приложения; недавние; последние приложения; последние; обзор; открытые приложения; запущенные приложения; недавние программы",
      "нядаўнія праграмы; нядаўнія; апошнія праграмы; агляд; адкрытыя праграмы",
      "ostatnie aplikacje; ostatnie; przegląd; otwarte aplikacje",
      "recent apps; recents; recent; overview; open apps")
    act("notifications", R.string.shortcut_notifications, s(R.string.shortcut_value_notifications),
      "сповіщення; шторка сповіщень", "уведомления; шторка уведомлений", "апавяшчэнні; паведамленні", "powiadomienia", "notifications")
    act("quick", R.string.shortcut_quick_settings, s(R.string.shortcut_value_quick_settings),
      "швидкі налаштування", "быстрые настройки", "хуткія налады", "szybkie ustawienia", "quick settings")
    act("time", R.string.nika_act_clock_say, "nika_clock_say",
      "котра година; яка година; скільки часу; час", "который час; сколько времени; время", "каторая гадзіна; якая гадзіна; колькі часу; час",
      "która godzina; godzina", "what time is it; time")
    act("battery", R.string.shortcut_announce_battery_state, s(R.string.shortcut_value_announce_battery_state),
      "заряд; скільки заряду; рівень заряду; батарея", "заряд; сколько заряда; уровень заряда; батарея", "зарад; колькі зараду; батарэя",
      "bateria; poziom baterii; ile baterii", "battery; battery level")
    global("screenshot", R.string.nika_rc_screenshot, AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT,
      "знімок екрана; зроби знімок екрана; скріншот", "снимок экрана; сделай снимок экрана; скриншот", "здымак экрана; зрабі здымак экрана; скрыншот",
      "zrzut ekranu; zrób zrzut ekranu", "screenshot; take a screenshot")
    global("lock", R.string.nika_rc_lock, AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN,
      "заблокуй екран; заблокувати екран; заблокуй телефон", "заблокируй экран; заблокировать экран; заблокируй телефон",
      "заблакуй экран; заблакіраваць экран; заблакуй тэлефон", "zablokuj ekran; zablokuj telefon", "lock the screen; lock screen; lock the phone")
    act("curtain", R.string.title_show_hide_screen, s(R.string.shortcut_value_show_hide_screen),
      "прихований екран; сховай екран; приховай екран; покажи екран", "скрытый экран; скрой экран; спрячь экран; покажи экран",
      "схаваны экран; схавай экран; пакажы экран", "ukryj ekran; pokaż ekran", "hide the screen; hide screen; show the screen; show screen")
    act("menu", R.string.shortcut_talkback_breakout, s(R.string.shortcut_value_talkback_breakout),
      "меню ніки; меню", "меню ники; меню", "меню нікі; меню", "menu niki; menu", "nika menu; menu")
    out.add(Ready(OPEN, group, s(R.string.nika_rc_open), OPEN, "", listOf(s(R.string.nika_rc_open_words))))
    out.add(Ready(HELP, group, s(R.string.nika_rc_help), HELP, "",
      listOf("що я можу сказати; що ти вмієш; які є команди; список команд; допомога", "что я могу сказать; что ты умеешь; какие есть команды; список команд; помощь",
        "што я магу сказаць; што ты ўмееш; якія ёсць каманды; спіс каманд; дапамога", "co mogę powiedzieć; co umiesz; lista poleceń; pomoc",
        "what can i say; what can you do; list of commands; help")))

    group = "media"
    act("pause", R.string.nika_act_media_pause, NikaMediaActions.PAUSE,
      "пауза; паузу; постав на паузу; постав паузу; поставити на паузу; призупини; призупинити; зупини; зупинити; стоп; стоп музика; зупини музику; вимкни музику",
      "пауза; паузу; поставь на паузу; поставь паузу; поставить на паузу; приостанови; приостановить; останови; остановить; стоп; стоп музыка; останови музыку; выключи музыку",
      "паўза; паўзу; пастаў на паўзу; прыпыні; спыні; спыніць; стоп; спыні музыку; выключы музыку",
      "pauza; wstrzymaj; zatrzymaj; stop; zatrzymaj muzykę; wyłącz muzykę",
      "pause; stop; pause the music; stop the music")
    act("resume", R.string.nika_act_media_resume, NikaMediaActions.RESUME,
      "грай; відтвори; відтворити; відтворення; грай музику; продовжуй; продовжити; плей; увімкни музику; запусти музику",
      "играй; воспроизведи; воспроизвести; воспроизведение; играй музыку; продолжай; продолжить; плей; включи музыку; запусти музыку",
      "грай; прайграй; прайграць; грай музыку; працягвай; працягнуць; плэй; уключы музыку",
      "graj; odtwórz; odtwarzaj; wznów; graj muzykę; włącz muzykę",
      "play; resume; continue; play music; play the music")
    act(TOGGLE, R.string.nika_act_media_play, NikaMediaActions.PLAY,
      "плей пауза; грай або пауза", "плей пауза; играй или пауза", "плэй паўза", "graj lub pauza", "play pause; play or pause")
    act("next", R.string.nika_act_media_next, NikaMediaActions.NEXT,
      "наступна; наступну; наступний; наступне; далі; наступна пісня; наступний трек; наступне відео; наступний ролик; наступна серія; перемкни далі",
      "следующая; следующую; следующий; следующее; дальше; далее; следующая песня; следующий трек; следующее видео; следующий ролик; следующая серия; переключи дальше",
      "наступная; наступную; наступны; наступнае; далей; наступная песня; наступны трэк; наступнае відэа",
      "następna; następną; następny; następne; dalej; następna piosenka; następny utwór; następny film",
      "next; next song; next track; next video; next one; skip")
    act("prev", R.string.nika_act_media_previous, NikaMediaActions.PREVIOUS,
      "попередня; попередню; попередній; попереднє; попередня пісня; попередній трек; попереднє відео; попередній ролик; попередня серія",
      "предыдущая; предыдущую; предыдущий; предыдущее; предыдущая песня; предыдущий трек; предыдущее видео; предыдущий ролик; предыдущая серия",
      "папярэдняя; папярэднюю; папярэдні; папярэдняе; папярэдняя песня; папярэдні трэк; папярэдняе відэа",
      "poprzednia; poprzednią; poprzedni; poprzednie; poprzednia piosenka; poprzedni utwór; poprzedni film",
      "previous; previous song; previous track; previous video; previous one")
    act("forward", R.string.shortcut_media_fast_forward, s(R.string.shortcut_value_media_fast_forward),
      "перемотай вперед; перемотати вперед; вперед", "перемотай вперёд; перемотать вперёд; вперёд", "перамотай наперад; наперад",
      "przewiń do przodu; do przodu", "fast forward; forward")
    act("rewind", R.string.shortcut_media_rewind, s(R.string.shortcut_value_media_rewind),
      "перемотай назад; перемотати назад; відмотай назад", "перемотай назад; перемотать назад; отмотай назад", "перамотай назад; адматай назад",
      "przewiń do tyłu", "rewind")
    act("up", R.string.nika_act_media_up, NikaMediaActions.UP,
      "голосніше; гучніше; музика голосніше; зроби голосніше", "громче; сделай громче; музыка громче", "гучней; гучнейшы; галасней; зрабі гучней",
      "głośniej; podgłośnij", "volume up; louder")
    act("down", R.string.nika_act_media_down, NikaMediaActions.DOWN,
      "тихіше; музика тихіше; зроби тихіше", "тише; сделай тише; музыка тише", "цішэй; зрабі цішэй", "ciszej; ścisz; przycisz", "volume down; quieter")

    group = "calls"
    out.add(Ready(CALL, group, s(R.string.nika_rc_call), CALL, "", listOf(s(R.string.nika_rc_call_words))))
    act("answer", R.string.nika_act_call, NikaCallActions.ACTION,
      "відповісти; прийняти дзвінок; прийми дзвінок; прийняти виклик", "ответить; принять звонок; прими звонок; принять вызов",
      "адказаць; прыняць званок; прымі званок; прыняць выклік", "odbierz; odbierz telefon; odbierz połączenie", "answer; answer the call")
    act("decline", R.string.nika_act_call_decline, NikaCallActions.DECLINE,
      "відхилити; відхили; відхилити дзвінок; відхили дзвінок", "отклонить; отклони; отклонить звонок; отклонить вызов",
      "адхіліць; адхілі; адхіліць званок", "odrzuć; odrzuć połączenie", "decline; decline the call; reject the call")
    act("hangup", R.string.nika_act_call_hangup, NikaCallActions.HANGUP,
      "закінчити дзвінок; закінчи дзвінок; завершити дзвінок; заверши дзвінок; покласти трубку; поклади трубку",
      "закончить звонок; закончи звонок; завершить звонок; заверши звонок; положить трубку; положи трубку",
      "скончыць званок; скончы званок; завяршыць званок; пакладзі трубку",
      "zakończ połączenie; rozłącz; rozłącz się", "hang up; end the call; end call")
    act("speaker", R.string.nika_act_call_speaker, NikaCallActions.SPEAKER,
      "гучний зв'язок; динамік; увімкни динамік", "громкая связь; динамик; включи динамик", "гучная сувязь; дынамік; уключы дынамік",
      "głośnik; tryb głośnomówiący; włącz głośnik", "speaker; speakerphone")
    act("mic", R.string.nika_act_call_mic, NikaCallActions.MIC,
      "мікрофон; вимкни мікрофон; увімкни мікрофон", "микрофон; выключи микрофон; включи микрофон", "мікрафон; выключы мікрафон; уключы мікрафон",
      "mikrofon; wyłącz mikrofon; włącz mikrofon", "microphone; mute; unmute")
    if (hasEyes(context)) {
      act(VOLUNTEER, R.string.nika_rc_volunteer, NikaBeMyEyes.CALL,
        "подзвони волонтеру; подзвонити волонтеру; зателефонуй волонтеру; виклич волонтера; волонтер",
        "позвони волонтёру; позвонить волонтёру; вызови волонтёра; волонтёр",
        "патэлефануй валанцёру; пазвані валанцёру; выкліч валанцёра; валанцёр",
        "zadzwoń do wolontariusza; wezwij wolontariusza; wolontariusz", "call a volunteer; call the volunteer; volunteer")
    }

    group = "reading"
    act("top", R.string.shortcut_read_from_top, s(R.string.shortcut_value_read_from_top),
      "читай спочатку; читай з початку; читати з початку", "читай сначала; читай с начала; читать с начала", "чытай спачатку; чытай з пачатку; чытаць з пачатку",
      "czytaj od początku", "read from top; read from the beginning")
    act("on", R.string.shortcut_read_from_current, s(R.string.shortcut_value_read_from_current),
      "читай далі; читати далі; читай", "читай дальше; читать дальше; читай", "чытай далей; чытаць далей; чытай", "czytaj dalej; czytaj", "keep reading; read on; read")
    act("repeat", R.string.title_repeat_last_spoken_phrase, s(R.string.shortcut_value_repeat_last_spoken_phrase),
      "повтори; повторити; повтори ще раз", "повтори; повторить; повтори ещё раз", "паўтары; паўтарыць; паўтары яшчэ раз", "powtórz; powtórz jeszcze raz", "repeat; say again")
    act("spell", R.string.title_spell_last_spoken_phrase, s(R.string.shortcut_value_spell_last_spoken_phrase),
      "по буквах; прочитай по буквах; читай по буквах", "по буквам; прочитай по буквам; читай по буквам", "па літарах; прачытай па літарах", "przeliteruj; po literach", "spell; spell it")
    act("faster", R.string.shortcut_speech_rate_increase, s(R.string.shortcut_value_speech_rate_increase),
      "швидше; говори швидше; читай швидше", "быстрее; говори быстрее; читай быстрее", "хутчэй; гавары хутчэй; чытай хутчэй", "szybciej; mów szybciej; czytaj szybciej", "faster; speak faster; read faster")
    act("slower", R.string.shortcut_speech_rate_decrease, s(R.string.shortcut_value_speech_rate_decrease),
      "повільніше; говори повільніше; читай повільніше", "медленнее; говори медленнее; читай медленнее", "павольней; гавары павольней; чытай павольней", "wolniej; mów wolniej; czytaj wolniej", "slower; speak slower; read slower")
    act("quiet", R.string.nika_act_quiet, NikaExtras.QUIET,
      "тиша; помовч; замовкни", "тишина; помолчи; замолчи", "цішыня; памаўчы; змоўкні", "cisza; bądź cicho", "quiet; be quiet; silence")

    group = "editing"
    edit("selectall", android.R.string.selectAll, s(R.string.shortcut_value_select_all),
      "виділити все; виділи все; вибрати все", "выделить всё; выдели всё; выбрать всё", "вылучыць усё; вылучы ўсё", "zaznacz wszystko", "select all")
    edit("select", R.string.title_edittext_breakout_start_selection_mode, s(R.string.shortcut_value_start_selection_mode),
      "почати виділення; почни виділення; виділення; закінчити виділення; завершити виділення", "начать выделение; начни выделение; выделение; закончить выделение; завершить выделение",
      "пачаць вылучэнне; пачні вылучэнне; вылучэнне; скончыць вылучэнне", "zacznij zaznaczanie; zaznaczanie; zakończ zaznaczanie", "start selection; selection; end selection")
    edit("copy", android.R.string.copy, s(R.string.shortcut_value_copy),
      "копіювати; скопіюй; скопіювати; копіюй", "копировать; скопируй; скопировать; копируй", "капіяваць; скапіюй; скапіяваць", "kopiuj; skopiuj", "copy; copy it")
    edit("cut", android.R.string.cut, s(R.string.shortcut_value_cut),
      "вирізати; виріж", "вырезать; вырежи", "выразаць; выраж", "wytnij", "cut; cut it")
    edit("paste", android.R.string.paste, s(R.string.shortcut_value_paste),
      "вставити; встав", "вставить; вставь", "уставіць; устаў", "wklej", "paste; paste it")
    edit("clear", R.string.nika_act_clear_field, NikaSmartEdit.CLEAR_FIELD,
      "очистити поле; очисти поле; стерти все; зітри все; видалити все; видали все", "очистить поле; очисти поле; стереть всё; сотри всё; удалить всё; удали всё",
      "ачысціць поле; ачысці поле; сцерці ўсё; выдаліць усё; выдалі ўсё", "wyczyść pole; usuń wszystko", "clear the field; clear field; delete all")
    edit("start", R.string.title_edittext_breakout_move_to_beginning, s(R.string.shortcut_value_move_cursor_to_beginning),
      "курсор на початок; на початок тексту", "курсор в начало; в начало текста", "курсор у пачатак; у пачатак тэксту", "kursor na początek; początek tekstu", "cursor to the beginning; beginning of the text")
    edit("end", R.string.title_edittext_breakout_move_to_end, s(R.string.shortcut_value_move_cursor_to_end),
      "курсор у кінець; у кінець тексту", "курсор в конец; в конец текста", "курсор у канец; у канец тэксту", "kursor na koniec; koniec tekstu", "cursor to the end; end of the text")
    edit("history", R.string.nika_act_clip_paste, NikaSmartEdit.CLIP_PASTE,
      "вставити з історії; встав з історії; історія буфера", "вставить из истории; вставь из истории; история буфера", "уставіць з гісторыі; гісторыя буфера", "wklej z historii; historia schowka", "paste from history; clipboard history")
    act("copylast", R.string.title_copy_last_spoken_phrase, s(R.string.shortcut_value_copy_last_spoken_phrase),
      "копіювати останню фразу; скопіюй останню фразу; скопіюй фразу", "копировать последнюю фразу; скопируй последнюю фразу; скопируй фразу",
      "капіяваць апошнюю фразу; скапіюй апошнюю фразу", "kopiuj ostatnią frazę; skopiuj ostatnią frazę", "copy the last phrase; copy last phrase")
    act("send", R.string.nika_act_send, NikaQuickActions.SEND,
      "надіслати повідомлення; надішли повідомлення; відправ повідомлення", "отправить сообщение; отправь сообщение", "адправіць паведамленне; адпраў паведамленне", "wyślij wiadomość", "send the message; send message")

    group = "navigation"
    act("nextitem", R.string.shortcut_next, s(R.string.shortcut_value_next),
      "наступний елемент", "следующий элемент", "наступны элемент", "następny element", "next item")
    act("previtem", R.string.shortcut_previous, s(R.string.shortcut_value_previous),
      "попередній елемент", "предыдущий элемент", "папярэдні элемент", "poprzedni element", "previous item")
    act("nexthead", R.string.shortcut_next_heading, "NEXT_HEADING",
      "наступний заголовок", "следующий заголовок", "наступны загаловак", "następny nagłówek", "next heading")
    act("prevhead", R.string.shortcut_previous_heading, "PREVIOUS_HEADING",
      "попередній заголовок", "предыдущий заголовок", "папярэдні загаловак", "poprzedni nagłówek", "previous heading")
    act("nextlink", R.string.shortcut_next_link, "NEXT_LINK",
      "наступне посилання", "следующая ссылка", "наступная спасылка", "następny link", "next link")
    act("prevlink", R.string.shortcut_previous_link, "PREVIOUS_LINK",
      "попереднє посилання", "предыдущая ссылка", "папярэдняя спасылка", "poprzedni link", "previous link")
    act("nextbutton", R.string.shortcut_next_control, "NEXT_CONTROL",
      "наступна кнопка; наступний елемент керування", "следующая кнопка; следующий элемент управления", "наступная кнопка", "następny przycisk", "next button; next control")
    act("prevbutton", R.string.shortcut_previous_control, "PREVIOUS_CONTROL",
      "попередня кнопка; попередній елемент керування", "предыдущая кнопка; предыдущий элемент управления", "папярэдняя кнопка", "poprzedni przycisk", "previous button; previous control")
    act("first", R.string.shortcut_first_in_screen, s(R.string.shortcut_value_first_in_screen),
      "на початок екрана; на початок; перший елемент", "в начало экрана; в начало; первый элемент", "у пачатак экрана; у пачатак; першы элемент", "na początek ekranu; na początek; pierwszy element", "top of the screen; go to the top; first item")
    act("last", R.string.shortcut_last_in_screen, s(R.string.shortcut_value_last_in_screen),
      "у кінець екрана; у кінець; в кінець; останній елемент", "в конец экрана; в конец; последний элемент", "у канец экрана; у канец; апошні элемент", "na koniec ekranu; na koniec; ostatni element", "bottom of the screen; go to the bottom; last item")
    act("scrolldown", R.string.shortcut_scroll_forward, s(R.string.shortcut_value_scroll_forward),
      "гортай вниз; прокрути вниз; гортай далі; наступна сторінка", "листай вниз; прокрути вниз; листай дальше; следующая страница", "гартай уніз; пракруці ўніз; наступная старонка", "przewiń w dół; następna strona", "scroll down; next page")
    act("scrollup", R.string.shortcut_scroll_back, s(R.string.shortcut_value_scroll_back),
      "гортай вгору; прокрути вгору; гортай назад; попередня сторінка", "листай вверх; прокрути вверх; листай назад; предыдущая страница", "гартай уверх; пракруці ўверх; папярэдняя старонка", "przewiń w górę; poprzednia strona", "scroll up; previous page")
    act("press", R.string.shortcut_perform_click_action, s(R.string.shortcut_value_perform_click_action),
      "натисни; натиснути; активувати", "нажми; нажать; активировать", "націсні; націснуць", "naciśnij; kliknij", "press; click; tap")
    act("hold", R.string.shortcut_perform_long_click_action, s(R.string.shortcut_value_perform_long_click_action),
      "утримай; натисни й утримуй; довге натискання", "удерживай; нажми и удерживай; долгое нажатие", "утрымай; доўгае націсканне", "przytrzymaj", "long press; press and hold")
    act("find", R.string.title_show_screen_search, s(R.string.shortcut_value_screen_search),
      "знайди на екрані; пошук на екрані; знайти на екрані", "найди на экране; поиск на экране; найти на экране", "знайдзі на экране; пошук на экране", "znajdź na ekranie; szukaj na ekranie", "find on screen; search on screen; screen search")

    group = "ai"
    act("picture", R.string.nika_act_describe_item, NikaOcr.PICTURE,
      "опиши зображення; описати зображення; що на зображенні; що на фото; опиши фото", "опиши изображение; описать изображение; что на изображении; что на фото; опиши фото",
      "апішы выяву; апісаць выяву; што на выяве; што на фота", "opisz obraz; opisz zdjęcie; co jest na zdjęciu", "describe the picture; describe picture; describe the image; what is in the picture")
    act("screen", R.string.nika_act_describe_screen, NikaOcr.DESCRIBE,
      "опиши екран; описати екран; що на екрані", "опиши экран; описать экран; что на экране", "апішы экран; апісаць экран; што на экране", "opisz ekran; co jest na ekranie", "describe the screen; describe screen; what is on the screen")
    act("sharescreen", R.string.nika_act_share_screen, NikaQuickActions.SHARE_SCREEN,
      "поділися знімком; поділися знімком екрана; поділитися знімком екрана", "поделись снимком; поделись снимком экрана; поделиться снимком экрана", "падзяліся здымкам; падзяліся здымкам экрана", "udostępnij zrzut ekranu", "share the screenshot; share screenshot")
    act("shareitem", R.string.nika_act_share_item, NikaQuickActions.SHARE_ITEM,
      "поділися знімком елемента; поділися зображенням; поділися фото", "поделись снимком элемента; поделись изображением; поделись фото", "падзяліся здымкам элемента; падзяліся выявай", "udostępnij obraz; udostępnij zdjęcie", "share the picture; share picture")
    return out
  }

  private fun hasEyes(context: Context): Boolean = context.packageManager.getLaunchIntentForPackage(NikaBeMyEyes.PACKAGE) != null

  private val OPENABLE = setOf("notifications", "quick", "recents", "home", "menu")

  /** What is not left to a guess of the AI: calls and messages. */
  private val NOT_BY_AI = setOf(CALL, OPEN, HELP, "answer", "decline", "hangup", VOLUNTEER, "send", "clear")

  /** After these commands the music answers by itself, so there is no sound "done". */
  private val HEARD = setOf("resume", TOGGLE, "next", "prev")

  /** The commands of the groups that are on. The command "play" of the old versions was a pause too. */
  private fun active(context: Context): List<Ready> {
    val on = GROUPS.filter { groupOn(context, it) }.map { it.id }.toSet()
    val off = offSet(context)
    val noMusic = TOGGLE in off
    return all(context).filter { it.group in on && it.id !in off && !(noMusic && (it.id == "pause" || it.id == "resume")) }
  }

  /** The label of the ready command that has one of [phrases], if it can be said now. */
  fun sameWords(context: Context, phrases: List<String>): String? {
    if (!on(context)) return null
    val mine = phrases.map { NikaVoiceWords.key(it) }
    return active(context)
      .filter { it.id != CALL && it.id != OPEN }
      .firstOrNull { ready -> phrases(context, ready).any { NikaVoiceWords.key(it) in mine } }
      ?.label
  }

  /** The commands with [text] in the name or in the words, for the search on the screen. */
  fun search(context: Context, text: String): List<Ready> {
    val t = NikaVoiceWords.fold(text)
    if (t.isEmpty()) return emptyList()
    return all(context).filter { r -> NikaVoiceWords.fold(r.label).contains(t) || phrases(context, r).any { NikaVoiceWords.fold(it).contains(t) } }
  }

  /** True when the command was done, false when it could not be. */
  fun run(service: TalkBackService, ready: Ready): Boolean {
    NikaDiag.log("voicecmd", "ready " + ready.id)
    if (ready.needsField && !inField(service)) {
      NikaVoiceCmds.say(service, service.getString(R.string.nika_rc_no_field))
      return false
    }
    when (ready.kind) {
      GLOBAL -> {
        val shot = ready.value.toInt() == AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT && com.google.android.accessibility.talkback.nikafocus.NikaShotShare.take(service)
        if (!shot && !service.performGlobalAction(ready.value.toInt())) {
          NikaVoiceCmds.say(service, service.getString(R.string.nika_vc_failed))
          return false
        }
      }
      HELP -> {
        help(service)
        return false
      }
      NikaVoiceCmds.KIND_ACTION -> {
        // The same words end the talk with a volunteer.
        val eyes = ready.id == "hangup" && service.rootInActiveWindow?.packageName == NikaBeMyEyes.PACKAGE
        val value = if (eyes) NikaBeMyEyes.CALL else ready.value
        NikaVoiceCmds.run(service, NikaVoiceCmds.Cmd(ready.id, listOf(ready.id), ready.kind, value, ready.label))
      }
      else -> return false
    }
    return true
  }

  private fun inField(service: TalkBackService): Boolean =
    try {
      service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isEditable == true ||
        service.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.isEditable == true
    } catch (e: RuntimeException) {
      true
    }

  /** Says what can be said now: one phrase for every command. */
  private fun help(service: TalkBackService) {
    val list = active(service)
    val lines =
      GROUPS.mapNotNull { g ->
        val words = list.filter { it.group == g.id && it.id != HELP }.mapNotNull { split(shownWords(service, it)).firstOrNull() }
        if (words.isEmpty()) null else service.getString(g.titleRes) + ": " + words.joinToString(", ")
      }
    val own = NikaVoiceCmds.load(service).mapNotNull { it.phrases.firstOrNull() }
    val mine = if (own.isEmpty()) emptyList() else listOf(service.getString(R.string.nika_rg_own) + ": " + own.joinToString(", "))
    NikaVoiceCmds.say(service, (lines + mine).joinToString(". "))
  }

  private fun done(service: TalkBackService, id: String) {
    if (id !in HEARD) NikaBeep.voice(service, NikaBeep.DONE)
  }

  /** Runs what was said. Returns false if nothing fits. */
  fun handle(service: TalkBackService, said: String): Boolean {
    val own = NikaVoiceCmds.load(service)
    val now = active(service)
    val list = now.filter { it.id != CALL && it.id != OPEN }
    val calls = now.any { it.id == CALL }
    val text = NikaVoiceWords.clean(said)
    val target = if (now.any { it.id == OPEN }) NikaWatch.openTarget(text) else null
    val choice =
      NikaReadyMatch.choose(
        NikaVoiceWords.fold(text),
        own.map { c -> c.phrases.map { NikaVoiceWords.key(it) } },
        list.map { r -> phrases(service, r).map { NikaVoiceWords.key(it) } },
        { calls && NikaWatch.callTarget(text) != null },
        target?.let { NikaVoiceWords.fold(it) },
        list.indices.filter { list[it].id in OPENABLE }.toSet(),
        NikaVoiceCmds::scoreFor,
        NikaVoiceWords::score,
        own.map { c -> c.phrases.any { NikaWatch.callTarget(it) != null } },
      )
    NikaDiag.log("voicecmd", "choice " + choice.kind)
    when (choice.kind) {
      NikaReadyMatch.Kind.OWN -> runOwn(service, own[choice.index])
      NikaReadyMatch.Kind.READY -> list[choice.index].let { if (run(service, it)) done(service, it.id) }
      NikaReadyMatch.Kind.CALL -> NikaWatch.call(service, NikaWatch.callTarget(text).orEmpty(), said.contains('+'))
      NikaReadyMatch.Kind.OPEN ->
        if (!NikaWatch.openApp(service, target.orEmpty())) {
          if (choice.own >= 0) {
            runOwn(service, own[choice.own])
          } else {
            NikaVoiceCmds.say(service, service.getString(R.string.nika_wa_no_app, target))
          }
        } else {
          done(service, OPEN)
        }
      NikaReadyMatch.Kind.NONE -> return unknown(service, said, text, now, own)
    }
    return true
  }

  private fun runOwn(service: TalkBackService, cmd: NikaVoiceCmds.Cmd) {
    NikaVoiceCmds.run(service, cmd)
    done(service, cmd.id)
  }

  /** Nothing fits: maybe the command is turned off, or the AI understands it. */
  private fun unknown(service: TalkBackService, said: String, text: String, now: List<Ready>, own: List<NikaVoiceCmds.Cmd>): Boolean {
    val t = NikaVoiceWords.fold(text)
    val ids = now.map { it.id }.toSet()
    val off = all(service).firstOrNull { r -> r.id !in ids && r.id != OPEN && r.id != CALL && phrases(service, r).any { NikaVoiceWords.score(t, NikaVoiceWords.key(it)) >= 1.6 } }
    if (off != null) {
      val group = GROUPS.first { it.id == off.group }
      NikaVoiceCmds.say(service, service.getString(R.string.nika_rc_off, off.label, service.getString(group.titleRes)))
      return false
    }
    if (!prefs(service).getBoolean(PREF_AI, false) || t.isEmpty()) {
      NikaVoiceCmds.say(service, service.getString(R.string.nika_vc_unknown, said))
      return false
    }
    val able = now.filter { it.id !in NOT_BY_AI }
    val lines = able.map { it.id + ": " + it.label } + own.filter { it.kind == NikaVoiceCmds.KIND_ACTION || it.kind == NikaVoiceCmds.KIND_APP }.map { "own_" + it.id + ": " + it.name }
    val question =
      "A blind person said a voice command to a screen reader: \"" + said.replace('"', ' ').take(200) + "\". The speech recognizer could make mistakes; the language " +
        "is Ukrainian, Russian, Belarusian, Polish or English. Choose the command that the person means from this list (id: what it does):\n" +
        lines.joinToString("\n") + "\nAnswer with the id only. If no command fits well, answer none."
    NikaSmartVoice.ask(service, question) { answer, _ ->
      val id = answer.orEmpty().trim().trim('"', '\'', '`', '.', ':').lowercase()
      NikaDiag.log("voicecmd", "the AI chose " + id.take(40))
      val ready = able.firstOrNull { it.id == id }
      val mine = own.firstOrNull { "own_" + it.id.lowercase() == id }
      when {
        ready != null -> if (run(service, ready)) done(service, ready.id)
        mine != null -> runOwn(service, mine)
        else -> NikaVoiceCmds.say(service, service.getString(R.string.nika_vc_unknown, said))
      }
    }
    return true
  }
}
