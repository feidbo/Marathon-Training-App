package com.feidbo.marathon

import com.feidbo.marathon.core.MealPrep
import com.feidbo.marathon.ui.timeText
import org.junit.Assert.assertEquals
import org.junit.Test

/** Card times read Food Hero's prep + cook text, including ranges and hours. */
class RecipeTimeTest {
    private fun time(id: String) = timeText(MealPrep.recipe(id)!!)

    @Test fun times() {
        assertEquals("45 min", time("beef-and-broccoli"))                  // 15 + 30 minutes
        assertEquals("55–65 min", time("rice-chicken-and-vegetables"))     // 20 to 30 + 35 minutes
        assertEquals("6–8 h", time("salsa-chicken"))                       // 5 minutes + 6 to 8 hours
        assertEquals("1 h 35 min", time("turkey-pumpkin-chili"))           // 5 + 90 minutes
        assertEquals("70 min", time("easy-meatballs"))                     // 10 minutes + 1 hour
    }
}
