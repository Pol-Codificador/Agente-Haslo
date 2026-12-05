package pe.edu.unsa.haslo

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import pe.edu.unsa.haslo.model.PairingQr

class PairingQrTest {
    @Test fun acceptsHasloTunnelQr() {
        val result = PairingQr.parse("""{"app":"Haslo","url":"https://my-haslo.trycloudflare.com","pair_code":"HSL-0123456789ABCDEF"}""")
        assertEquals("https://my-haslo.trycloudflare.com", result.url)
    }
    @Test fun rejectsUntrustedDestinations() {
        for (url in listOf("http://my-haslo.trycloudflare.com", "https://trycloudflare.com.attacker.test", "https://user@my-haslo.trycloudflare.com", "file:///data/private", "https://my-haslo.trycloudflare.com/path")) {
            assertThrows(Exception::class.java) { PairingQr.parse("""{"app":"Haslo","url":"$url","pair_code":"HSL-0123456789ABCDEF"}""") }
        }
    }
}
