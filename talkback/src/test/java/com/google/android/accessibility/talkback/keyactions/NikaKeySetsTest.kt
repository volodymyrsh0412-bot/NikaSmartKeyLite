/*
 * Copyright 2026 Nika contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 */
package com.google.android.accessibility.talkback.keyactions

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class NikaKeySetsTest {
  @Test
  fun theSetsAreKeptWithTheirNamesAndKeys() {
    val list = listOf(NikaKeySets.KSet("s1", "Гучність", 10), NikaKeySets.KSet("s2", "Мовлення | швидко", 13))
    val back = NikaKeySets.parse(NikaKeySets.format(list))
    assertEquals(2, back.size)
    assertEquals("Мовлення | швидко", back[1].name)
    assertEquals(13, back[1].key)
    assertEquals("s3", NikaKeySets.newId(back))
  }

  @Test
  fun aBrokenLineIsSkipped() {
    assertEquals(1, NikaKeySets.parse("x\n\ns1|8|Читання\n|9|").size)
    assertEquals("s1", NikaKeySets.newId(emptyList()))
  }
}
