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

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class NikaRecentListTest {
  @Test
  fun theLastAppIsFirstAndTheOpenOneIsNotThere() {
    val all = listOf("claude", "telegram", "gone", "settings")
    assertEquals(listOf("telegram", "settings"), recentApps(all, "claude") { it != "gone" })
    assertEquals(listOf("claude", "telegram", "settings"), recentApps(all, "home") { it != "gone" })
  }
}
