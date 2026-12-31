package com.google.android.accessibility.talkback.preference.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nika 865: what double tap and hold reads about a section or an item of the settings. */
class Nika865Test {
  private fun say(title: String, own: String, summary: String, items: List<String>): String =
    NikaExplain.compose(title, own, summary, items, { "Inside: $it." }, { "and $it more" }, "No explanation.")

  @Test
  fun aSectionTellsWhatItIsForAndWhatIsInIt() {
    assertEquals(
      "Headphones. How speech works with them. Inside: Delay, Buttons.",
      say("Headphones", "How speech works with them.", "", listOf("Delay", "Buttons")),
    )
  }

  @Test
  fun aLongSectionNamesTheFirstItemsAndCountsTheRest() {
    val names = (1..20).map { "i$it" }
    val text = say("Web", "", "", names)
    assertTrue(text, text.endsWith("i11, i12 and 8 more."))
    // One item is named, not counted.
    assertTrue(say("Web", "", "", names.take(13)).endsWith("i12, i13."))
  }

  @Test
  fun anItemReadsItsShortDescription() {
    assertEquals("Mute media. Until the speech ends.", say("Mute media", "", "Until the speech ends", emptyList()))
    assertEquals("Mute media. No explanation.", say("Mute media", "", "", emptyList()))
    assertEquals("Sure? No explanation.", say("Sure?", "", " ", listOf("", " ")))
  }
}
