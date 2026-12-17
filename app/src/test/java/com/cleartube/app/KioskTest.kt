package com.cleartube.app

import com.cleartube.app.data.remote.OkHttpDownloader
import org.junit.Test
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

class KioskTest {
    @Test
    fun kiosks() {
        NewPipe.init(OkHttpDownloader(), Localization("en", "US"), ContentCountry("US"))
        val list = ServiceList.YouTube.kioskList
        println("KIOSKS: ${list.availableKiosks} default=${list.defaultKioskId}")
        for (id in list.availableKiosks) {
            runCatching {
                val ex = list.getExtractorById(id, null)
                ex.fetchPage()
                println("KIOSK $id -> ${ex.initialPage.items.size} items, first=${ex.initialPage.items.firstOrNull()?.name}")
            }.onFailure { println("KIOSK $id FAILED: ${it.javaClass.simpleName} ${it.message?.take(120)}") }
        }
    }
}
