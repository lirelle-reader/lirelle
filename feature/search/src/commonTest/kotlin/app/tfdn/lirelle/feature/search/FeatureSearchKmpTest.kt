package app.tfdn.lirelle.feature.search

import kotlin.test.Test
import kotlin.test.assertEquals

class FeatureSearchKmpTest {

    @Test
    fun searchFieldTextPreservesInitialValue() {
        val field = SearchFieldText("Dune")
        assertEquals("Dune", field.showing("Dune").text)
    }
}
