package com.giu998.nethunterir.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchNormalizerTest {
    @Test
    fun `normalizes accents case underscores and spaces`() {
        assertEquals("televiseur samsung", SearchNormalizer.normalize("  TÉLÉVISEUR_Samsung "))
        assertEquals("air conditioners", SearchNormalizer.normalize("Air_Conditioners"))
    }
}
