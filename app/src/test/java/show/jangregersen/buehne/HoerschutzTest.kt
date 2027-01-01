package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Test
import show.jangregersen.buehne.audio.Hoerschutz
import show.jangregersen.buehne.audio.Hoerschutz.Lage

/** Der Aufruf in Androids Ton-Dienst gilt nur für das System, in dem er nachgelesen wurde (2.1.2027). */
class HoerschutzTest {
    private val bekannt = "Mudita/Kompakt/Kompakt:12/SP1A.210812.016/20261116:user/dev-keys"

    @Test fun bekanntesSystemMitRecht() = assertEquals(Lage.BEREIT, Hoerschutz.lage(bekannt, recht = true))
    @Test fun ohneRechtErfaehrtJanEs() = assertEquals(Lage.OFFEN, Hoerschutz.lage(bekannt, recht = false))
    @Test fun nachEinemUpdateErfaehrtJanEs() = assertEquals(Lage.OFFEN, Hoerschutz.lage(bekannt.replace("20261116", "20270301"), recht = true))
    @Test fun andereGeraeteBleibenUnberuehrt() {
        assertEquals(Lage.FREMD, Hoerschutz.lage("google/sdk_gphone64_x86_64/emu64xa:15/AE3A/1:userdebug/dev-keys", recht = true))
        assertEquals(Lage.FREMD, Hoerschutz.lage("Nothing/Asteroids/Asteroids:16/BP2A/2:user/release-keys", recht = false))
    }
}
