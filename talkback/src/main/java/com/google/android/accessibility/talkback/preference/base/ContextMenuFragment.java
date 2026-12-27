/*
 * Copyright (C) 2020 The Android Open Source Project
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
package com.google.android.accessibility.talkback.preference.base;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.TwoStatePreference;
import com.google.android.accessibility.material.preference.AccessibilitySuiteCheckBoxPreference;
import com.google.android.accessibility.material.preference.AccessibilitySuitePreferenceCategory;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.talkback.contextmenu.NikaMenuOrder;
import com.google.android.accessibility.talkback.flags.FeatureFlagReader;
import com.google.android.accessibility.talkback.preference.PreferencesActivityUtils;
import com.google.android.accessibility.utils.SharedPreferencesUtils;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;

/** Panel holding a set of context menu preferences. */
public class ContextMenuFragment extends TalkbackBaseFragment {

  private static final String NIKA_FUNCTIONS = "nika_mc_functions";
  private static final String NIKA_SCRIPTS = "nika_mc_scripts";
  private static final String NIKA_EMPTY = "nika_mc_empty";

  private SharedPreferences.OnSharedPreferenceChangeListener listener;

  // Prevents from runtime exception that will occur in some cases during state restore if the
  // no-argument constructor is not available.
  public ContextMenuFragment() {
    super(R.xml.context_menu_preferences);
  }

  @Override
  public CharSequence getTitle() {
    return getText(R.string.title_pref_category_context_menu);
  }

  @Override
  public void onCreate(Bundle bundle) {
    PreferencesActivityUtils.removeEditingKey(getContext());
    super.onCreate(bundle);
  }

  /** Preferences managed by this fragment. */
  @Override
  public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
    super.onCreatePreferences(savedInstanceState, rootKey);

    final Context context = getContext();
    if (context == null) {
      return;
    }

    SharedPreferences prefs = getPreferenceManager().getSharedPreferences();

    Preference preferenceGranularityDetail =
        findPreference(
            context.getString(R.string.pref_show_context_menu_granularity_detail_setting_key));

    if (!SharedPreferencesUtils.getBooleanPref(
        prefs,
        context.getResources(),
        R.string.pref_show_context_menu_granularity_setting_key,
        R.bool.pref_show_context_menu_granularity_default)) {
      if (preferenceGranularityDetail != null) {
        preferenceGranularityDetail.setEnabled(false);
      }
    }

    listener =
        (preference, keyString) -> {
          if (keyString != null && !keyString.startsWith("nika_menu_")) {
            NikaMenuOrder.refresh(context);
          }
          if (preferenceGranularityDetail == null) {
            return;
          }
          if (TextUtils.equals(
              keyString,
              context.getString(R.string.pref_show_context_menu_granularity_setting_key))) {
            if (SharedPreferencesUtils.getBooleanPref(
                preference,
                context.getResources(),
                R.string.pref_show_context_menu_granularity_setting_key,
                R.bool.pref_show_context_menu_granularity_default)) {
              preferenceGranularityDetail.setEnabled(true);
            } else {
              preferenceGranularityDetail.setEnabled(false);
            }
          }
        };
    prefs.registerOnSharedPreferenceChangeListener(listener);

    // Nika 848: the descriptions of TalkBack are not in the menu any more: there is one item "Describe".
    for (int old :
        new int[] {
          R.string.pref_show_context_menu_summarize_view_setting_key,
          R.string.pref_show_context_menu_image_caption_setting_key
        }) {
      Preference oldPreference = findPreference(context.getString(old));
      if (oldPreference != null) {
        oldPreference.setVisible(false);
      }
    }

    // For Keyboard shortcuts menu item.
    Preference keyboardShortcutsPreference =
        findPreference(
            context.getString(R.string.pref_show_context_menu_show_keyboard_shortcuts_setting_key));
    if (keyboardShortcutsPreference != null) {
      keyboardShortcutsPreference.setVisible(
          FeatureFlagReader.enableShowKeyboardShortcutsDialog(context));
    }

    // Nika 848: the functions of Nika and the commands of the scripts, below all the usual items.
    nikaRows(
        nikaGroup(NIKA_FUNCTIONS, R.string.nika_mc_functions), NikaMenuOrder.functionRows(context));
    nikaRows(nikaGroup(NIKA_SCRIPTS, R.string.nika_mc_scripts), NikaMenuOrder.scriptRows(context));

    collapseCategories();
  }

  private AccessibilitySuitePreferenceCategory nikaGroup(String key, int title) {
    AccessibilitySuitePreferenceCategory group =
        new AccessibilitySuitePreferenceCategory(getPreferenceManager().getContext());
    group.setKey(key);
    group.setTitle(title);
    group.setPersistent(false);
    getPreferenceScreen().addPreference(group);
    return group;
  }

  /** Nika 848: adds the check boxes that the group does not have yet, and sets the marks of all of them. */
  private void nikaRows(@Nullable PreferenceGroup group, List<NikaMenuOrder.Row> rows) {
    if (group == null) {
      return;
    }
    Context context = getPreferenceManager().getContext();
    Preference empty = group.findPreference(NIKA_EMPTY);
    if (empty != null && !rows.isEmpty()) {
      group.removePreference(empty);
    }
    for (NikaMenuOrder.Row row : rows) {
      AccessibilitySuiteCheckBoxPreference box = group.findPreference("nika_mc:" + row.getKey());
      if (box == null) {
        box = new AccessibilitySuiteCheckBoxPreference(context);
        box.setKey("nika_mc:" + row.getKey());
        box.setLayoutResource(R.layout.listitem_2texts);
        box.setPersistent(false);
        box.setSingleLineTitle(false);
        box.setTitle(row.getTitle());
        box.setOnPreferenceChangeListener(
            (preference, value) -> {
              NikaMenuOrder.check(context, row.getKey(), row.getTitle(), Boolean.TRUE.equals(value));
              return true;
            });
        group.addPreference(box);
      }
      box.setChecked(row.getChecked());
    }
    if (group.getPreferenceCount() == 0) {
      Preference none = new Preference(context);
      none.setKey(NIKA_EMPTY);
      none.setTitle(R.string.nika_mo_none);
      none.setSelectable(false);
      none.setPersistent(false);
      group.addPreference(none);
    }
  }

  /** Nika 848: an item can be deleted in "The order of the menu items": its mark is taken off here too. */
  @Override
  public void onResume() {
    super.onResume();
    Context context = getContext();
    if (context == null || getPreferenceScreen() == null) {
      return;
    }
    nikaMarks(getPreferenceScreen(), getPreferenceManager().getSharedPreferences());
    nikaRows(findPreference(NIKA_FUNCTIONS), NikaMenuOrder.functionRows(context));
    nikaRows(findPreference(NIKA_SCRIPTS), NikaMenuOrder.scriptRows(context));
  }

  private static void nikaMarks(PreferenceGroup group, SharedPreferences prefs) {
    for (int i = 0; i < group.getPreferenceCount(); i++) {
      Preference preference = group.getPreference(i);
      if (preference instanceof PreferenceGroup) {
        nikaMarks((PreferenceGroup) preference, prefs);
      } else if (preference instanceof TwoStatePreference
          && preference.isPersistent()
          && preference.getKey() != null
          && prefs.contains(preference.getKey())) {
        ((TwoStatePreference) preference)
            .setChecked(prefs.getBoolean(preference.getKey(), ((TwoStatePreference) preference).isChecked()));
      }
    }
  }

  @Override
  public void onDestroy() {
    SharedPreferences prefs = getPreferenceManager().getSharedPreferences();
    if (listener != null) {
      prefs.unregisterOnSharedPreferenceChangeListener(listener);
      listener = null;
    }
    super.onDestroy();
  }
}
