package com.google.android.accessibility.talkback.macros

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nika 867: the own voice of the notifications takes its turn. */
class Nika867Test {
  @Test
  fun theOwnVoiceWaitsForNika() {
    assertEquals(NikaTurn.Do.WAIT, NikaTurn.begin(NikaTurn.WAIT, 0, 0))
    assertEquals(NikaTurn.Do.WAIT, NikaTurn.begin(NikaTurn.WAIT, 200, 1000))
    assertEquals(NikaTurn.Do.SPEAK, NikaTurn.begin(NikaTurn.WAIT, 400, 1000))
    // A long book must not swallow a notification.
    assertEquals(NikaTurn.Do.SPEAK, NikaTurn.begin(NikaTurn.WAIT, 0, 20_000))
  }

  @Test
  fun theOtherTwoWaysDoNotWait() {
    assertEquals(NikaTurn.Do.SPEAK_LOW, NikaTurn.begin(NikaTurn.LOW, 0, 0))
    assertEquals(NikaTurn.Do.SPEAK, NikaTurn.begin(NikaTurn.LOW, 10, 0))
    assertEquals(NikaTurn.Do.SPEAK, NikaTurn.begin(NikaTurn.BOTH, 0, 0))
  }

  @Test
  fun aTouchStopsItAndAnythingElsePutsItOff() {
    assertEquals(NikaTurn.Cut.GO_ON, NikaTurn.cut(NikaTurn.WAIT, false, 0, 0))
    assertEquals(NikaTurn.Cut.DROP, NikaTurn.cut(NikaTurn.WAIT, true, 500, 0))
    assertEquals(NikaTurn.Cut.AGAIN, NikaTurn.cut(NikaTurn.WAIT, true, 9000, 0))
    assertEquals(NikaTurn.Cut.DROP, NikaTurn.cut(NikaTurn.WAIT, true, 9000, 3))
    assertEquals(NikaTurn.Cut.GO_ON, NikaTurn.cut(NikaTurn.LOW, true, 0, 0))
  }

  @Test
  fun theSecondNotificationAboutTheSameIsNotRead() {
    assertFalse(NikaTurn.twin("t", "Telegram, Оля: Привіт, ти де?", 1000))
    assertTrue(NikaTurn.twin("t", "Оля: Привіт, ти де?", 1020))
    assertTrue(NikaTurn.twin("t", "Telegram, Оля: Привіт, ти де?", 1040))
    // Another message, another program, or the same words later are read.
    assertFalse(NikaTurn.twin("t", "Telegram, Оля: Я вже їду", 1060))
    assertFalse(NikaTurn.twin("v", "Telegram, Оля: Я вже їду", 1080))
    assertFalse(NikaTurn.twin("v", "Telegram, Оля: Я вже їду", 9000))
    assertFalse(NikaTurn.twin("v", "", 9010))
  }
}
