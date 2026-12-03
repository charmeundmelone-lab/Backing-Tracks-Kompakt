package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Test
import show.jangregersen.buehne.audio.RuheWache

class RuheWacheTest {
    @Test fun ohneTestdateiFuenfzehnMinuten() = assertEquals(900L, RuheWache.abstandSek(null))
    @Test fun testwertGilt() = assertEquals(20L, RuheWache.abstandSek(" 20\n"))
    @Test fun zuKurzOderUnsinnGibtStandard() {
        assertEquals(900L, RuheWache.abstandSek("1"))
        assertEquals(900L, RuheWache.abstandSek("abc"))
        assertEquals(900L, RuheWache.abstandSek(""))
        assertEquals(900L, RuheWache.abstandSek("99999"))
    }
}
