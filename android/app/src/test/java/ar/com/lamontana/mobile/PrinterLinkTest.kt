package ar.com.lamontana.mobile

import ar.com.lamontana.mobile.data.printerAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PrinterLinkTest {
    @Test fun publicInstallationNeedsHttpsAndOnlyTheWebOrigin() {
        assertEquals("https://imprenta.ejemplo.com", printerAddress(" https://Imprenta.Ejemplo.com/ ", false))
        assertEquals("https://imprenta.ejemplo.com:8443", printerAddress("https://imprenta.ejemplo.com:8443", false))
        listOf("http://imprenta.ejemplo.com", "https://u:p@imprenta.ejemplo.com",
            "https://imprenta.ejemplo.com/api", "https://imprenta.ejemplo.com/?token=1",
            "https://imprenta.ejemplo.com/#fragment", "imprenta.ejemplo.com").forEach {
            assertThrows(IllegalArgumentException::class.java) { printerAddress(it, false) }
        }
    }

    @Test fun emulatorCanUseHttpOnlyInDebug() {
        assertEquals("http://10.0.2.2:3100", printerAddress("http://10.0.2.2:3100", true))
    }
}
