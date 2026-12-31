/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.focusmanagement

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NikaReadTrailTest {
  private val read = NikaReadTrail.Step(id = 7, text = 55, place = 400, at = 0)

  @Test
  fun theReadMessageMovesUpWithTheChat() {
    assertTrue(NikaReadTrail.same(read, 7, 55, -300, true))
    assertTrue(NikaReadTrail.same(read, 7, 55, 400, true))
  }

  @Test
  fun aViewUsedAgainIsANewMessage() {
    assertFalse(NikaReadTrail.same(read, 7, 56, -300, true))
    // the same text, but it came from below
    assertFalse(NikaReadTrail.same(read, 7, 55, 1500, true))
    assertFalse(NikaReadTrail.same(read, 8, 55, -300, true))
  }

  @Test
  fun backwardItIsTheOtherWay() {
    assertTrue(NikaReadTrail.same(read, 7, 55, 900, false))
    assertFalse(NikaReadTrail.same(read, 7, 55, 100, false))
  }
}
