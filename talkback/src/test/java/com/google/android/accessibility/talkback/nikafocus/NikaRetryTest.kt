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

import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NikaRetryTest {
  private val asked = ArrayList<String>()
  private var clock = 0L

  private fun ask(gemini: Boolean = true, answer: (String, Int) -> String): String =
    NikaRetry.run("test", "gemini-3.8-flash", gemini, now = { clock }, sleep = { clock += it }) {
      asked.add(it)
      answer(it, asked.size)
    }

  @Test
  fun anOverloadedModelGivesWayToTheNextOne() {
    assertEquals("ok", ask { m, _ -> if (m == "gemini-3.8-flash") throw NikaHttpException(503, "busy") else "ok" })
    assertEquals(listOf("gemini-3.8-flash", "gemini-3.8-flash", "gemini-3.6-flash"), asked)
  }

  @Test
  fun silenceAfterAnErrorGivesWayToo() {
    assertEquals(
      "ok",
      ask { m, n ->
        if (n == 1) throw NikaHttpException(503, "busy")
        if (m == "gemini-3.8-flash") throw SocketTimeoutException("late")
        "ok"
      },
    )
    assertEquals(listOf("gemini-3.8-flash", "gemini-3.8-flash", "gemini-3.6-flash"), asked)
  }

  @Test
  fun aWrongKeyIsSaidAtOnce() {
    try {
      ask { _, _ -> throw NikaHttpException(403, "key") }
      throw AssertionError("no error")
    } catch (e: NikaHttpException) {
      assertEquals(403, e.code)
    }
    assertEquals(1, asked.size)
  }

  @Test
  fun itEndsAfterAMinute() {
    try {
      ask { _, _ ->
        clock += 25_000L
        throw SocketTimeoutException("late")
      }
      throw AssertionError("no error")
    } catch (e: SocketTimeoutException) {
      // the first error
    }
    assertTrue(clock <= 90_000L)
  }

  @Test
  fun otherServicesHaveNoSpareModels() {
    try {
      ask(gemini = false) { _, _ -> throw SocketTimeoutException("late") }
      throw AssertionError("no error")
    } catch (e: SocketTimeoutException) {
      assertEquals(1, asked.size)
    }
  }
}
