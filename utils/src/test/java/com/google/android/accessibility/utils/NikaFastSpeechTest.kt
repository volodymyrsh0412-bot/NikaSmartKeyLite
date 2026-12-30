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

import com.google.android.accessibility.utils.output.NikaFastSpeech as F
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NikaFastSpeechTest {
  private fun sound(quiet: Int, loud: Int) = FloatArray((quiet + loud) * 2) { if (it < quiet * 2) 0.001f else 0.3f }

  @Test
  fun onlyTheSilenceAtTheBeginningGoes() {
    assertEquals(90, F.leadingSilence(sound(100, 50), 1000, 10))
    assertEquals(0, F.leadingSilence(sound(5, 50), 1000, 10))
    assertEquals(0, F.leadingSilence(sound(0, 50), 1000, 10))
    assertEquals(100, F.leadingSilence(sound(100, 0), 1000, 10))
    assertEquals(60, F.leadingSilence(sound(100, 50), 60, 10))
    assertEquals(0, F.leadingSilence(sound(100, 50), 0, 10))
    assertEquals(0, F.leadingSilence(FloatArray(0), 1000, 10))
  }

  @Test
  fun theLeastUsedPhraseGoesFirst() {
    val s = F.Store(400, 1000L)
    for (k in listOf("a", "b", "c", "d")) s.put(k, FloatArray(100), 0L)
    assertNotNull(s.get("a", 10L))
    s.put("e", FloatArray(100), 20L)
    assertNotNull(s.get("a", 30L))
    assertNull(s.get("b", 30L))
    assertNotNull(s.get("e", 30L))
    s.put("big", FloatArray(101), 30L)
    assertNull(s.get("big", 30L))
    assertNull(s.get("a", 1001L))
    s.clear()
    assertNull(s.get("e", 40L))
  }

  @Test
  fun aPhraseIsKeptFromTheSecondTime() {
    val s = F.Store(400, 1000L)
    assertTrue(!s.again("x"))
    assertTrue(s.again("x"))
    assertTrue(F.worth("Назад"))
    assertTrue(!F.worth("12:38"))
    assertTrue(!F.worth("а"))
    assertTrue(!F.worth("я".repeat(41)))
  }
}
