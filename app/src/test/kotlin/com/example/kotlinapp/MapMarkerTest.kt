package com.example.kotlinapp

import com.example.kotlinapp.data.model.WoodWasteItem
import com.example.kotlinapp.ui.screens.mapMarkerResource
import org.junit.Assert.assertEquals
import org.junit.Test

class MapMarkerTest {
    @Test fun availableOfferUsesGreen() {
        assertEquals(R.drawable.ic_map_pin_green, mapMarkerResource(WoodWasteItem(status = "DISPONIBLE")))
    }

    @Test fun findingUsesYellowForTypeOrStatus() {
        assertEquals(R.drawable.ic_map_pin_yellow, mapMarkerResource(WoodWasteItem(entryType = "HALLAZGO")))
        assertEquals(R.drawable.ic_map_pin_yellow, mapMarkerResource(WoodWasteItem(status = "HALLAZGO")))
    }

    @Test fun reservationTakesPrecedenceAndUsesBlue() {
        assertEquals(R.drawable.ic_map_pin_blue, mapMarkerResource(WoodWasteItem(status = "RESERVADO")))
        assertEquals(R.drawable.ic_map_pin_blue, mapMarkerResource(WoodWasteItem(entryType = "HALLAZGO", status = "reservado")))
    }
}
