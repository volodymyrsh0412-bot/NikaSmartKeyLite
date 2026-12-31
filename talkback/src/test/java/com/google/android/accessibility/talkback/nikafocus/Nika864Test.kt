package com.google.android.accessibility.talkback.nikafocus

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nika 864: the floating button that turns Nika off. */
class Nika864Test {
  @Test
  fun onlyTheFloatingButtonOfNikaIsAsked() {
    val names = listOf("Nika", "Ніка")
    val list = listOf<String?>("androidx.recyclerview.widget.RecyclerView", "android.widget.FrameLayout")
    assertTrue(NikaCovered.isOffButton("com.android.systemui", list, "Nika", names))
    assertTrue(NikaCovered.isOffButton("com.android.systemui", list, "Ніка, увімкнено", names))
    assertFalse(NikaCovered.isOffButton("com.android.systemui", list, "TalkBack", names))
    assertFalse(NikaCovered.isOffButton("com.android.systemui", list, "Nika camera", names))
    assertFalse(NikaCovered.isOffButton("com.android.systemui", listOf("android.widget.FrameLayout"), "Nika", names))
    assertTrue(NikaCovered.isOffButton("com.android.systemui", listOf("android.widget.FrameLayout"), "Nika", names, 3))
    assertFalse(NikaCovered.isOffButton("com.android.systemui", listOf("android.widget.FrameLayout"), "Nika", names, 60))
    assertFalse(NikaCovered.isOffButton("org.telegram.messenger", list, "Nika", names))
    assertFalse(NikaCovered.isOffButton("com.android.systemui", list, null, names))
  }

  @Test
  fun theSecondDoubleTapGoesOnForAShortTime() {
    assertFalse(NikaCovered.confirmed(0, 5000))
    assertTrue(NikaCovered.confirmed(5000, 7000))
    assertFalse(NikaCovered.confirmed(5000, 14000))
  }
}
