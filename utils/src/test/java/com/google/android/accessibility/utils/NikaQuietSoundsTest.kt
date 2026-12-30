/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.utils

import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class NikaQuietSoundsTest {
  @Test
  fun doNotDisturbAloneMutesNothing() {
    assertFalse(NikaQuietSounds.reallySilent(AudioManager.RINGER_MODE_SILENT, AudioManager.RINGER_MODE_NORMAL, true))
    assertFalse(NikaQuietSounds.reallySilent(AudioManager.RINGER_MODE_SILENT, -1, true))
    assertTrue(NikaQuietSounds.reallySilent(AudioManager.RINGER_MODE_SILENT, AudioManager.RINGER_MODE_VIBRATE, true))
    assertTrue(NikaQuietSounds.reallySilent(AudioManager.RINGER_MODE_VIBRATE, AudioManager.RINGER_MODE_VIBRATE, false))
    assertFalse(NikaQuietSounds.reallySilent(AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_NORMAL, false))
  }

  @Test
  fun onlyTheGesturesStayQuietByDefault() {
    assertTrue(NikaQuietSounds.decide(true, NikaQuietSounds.GESTURES, "swipe"))
    assertFalse(NikaQuietSounds.decide(true, NikaQuietSounds.GESTURES, "focus"))
    assertFalse(NikaQuietSounds.decide(false, NikaQuietSounds.ALL, "focus"))
  }
}
