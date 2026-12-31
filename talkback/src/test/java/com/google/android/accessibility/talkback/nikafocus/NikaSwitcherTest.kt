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

import android.content.ComponentName
import android.graphics.Point
import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NikaSwitcherTest {
  private val a = ComponentName("a", "a.A")
  private val b = ComponentName("b", "b.B")
  private val c = ComponentName("c", "c.C")

  @Test
  fun aPressMovesAndAQuickSecondChooses() {
    val k = NikaSwitcherKeys("down", 4, 0)
    assertFalse(k.press(true, 1000))
    assertFalse(k.press(true, 1100)) // the other key may be pressed as quickly as one likes
    assertEquals(2, k.index)
    assertFalse(k.press(false, 2000))
    assertEquals(1, k.index)
    assertTrue(k.press(false, 2300))
    assertEquals("the item that was heard before the double press", 2, k.index)
  }

  @Test
  fun slowPressesOnlyMoveAndTheListIsRound() {
    val k = NikaSwitcherKeys("down", 3, 0)
    assertFalse(k.press(false, 1000))
    assertEquals(2, k.index)
    assertFalse(k.press(false, 1600))
    assertEquals(1, k.index)
    k.move(true)
    k.move(true)
    assertEquals(0, k.index)
  }

  @Test
  fun anyKeyChoosesOnlyWithItsOwnDouble() {
    val k = NikaSwitcherKeys("any", 3, 1)
    assertFalse(k.press(true, 1000))
    assertFalse(k.press(false, 1200))
    assertEquals(1, k.index)
    assertTrue(k.press(false, 1400))
    assertEquals(2, k.index)
    val up = NikaSwitcherKeys("up", 3, -1)
    assertEquals(0, up.index)
    assertFalse(up.press(false, 0))
    assertFalse(up.press(false, 100))
    assertFalse(up.press(true, 200))
    assertTrue(up.press(true, 300))
  }

  @Test
  fun theOwnListKeepsItsOrder() {
    val all = listOf(a, b, c)
    assertEquals(all, NikaSwitcher.ordered(all, emptyList()) { it })
    assertEquals(listOf(c, a), NikaSwitcher.ordered(all, listOf(c, a, c)) { it })
    assertEquals(listOf(a), NikaSwitcher.ordered(listOf(a, b), listOf(c, a)) { it })
    assertEquals("the chosen one was deleted from the phone", listOf(a, b), NikaSwitcher.ordered(listOf(a, b), listOf(c)) { it })
  }

  @Test
  fun aFreePlaceBesideTheFloatingButton() {
    val item = Rect(0, 0, 100, 100)
    assertEquals(Point(80, 50), NikaCovered.free(item, Rect(-10, 0, 60, 100), 20))
    assertEquals(Point(50, 20), NikaCovered.free(item, Rect(-5, 40, 120, 130), 20))
    assertNull(NikaCovered.free(item, Rect(-5, -5, 90, 130), 20))
  }
}
