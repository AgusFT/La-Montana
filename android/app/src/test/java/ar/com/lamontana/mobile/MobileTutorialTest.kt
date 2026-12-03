package ar.com.lamontana.mobile
import ar.com.lamontana.mobile.model.MobileDestination
import ar.com.lamontana.mobile.model.PointSection
import org.junit.Assert.*
import org.junit.Test

class MobileTutorialTest {
    @Test fun everyOperationalProfileHasHelpAndLoginDoesNot() {
        listOf(MobileDestination.POINT,MobileDestination.BRANCH,MobileDestination.RIDER,MobileDestination.PRINTERS,MobileDestination.PAUSES).forEach {
            assertTrue(mobileGuide(it,true,true)!!.steps.isNotEmpty())
        }
        assertNull(mobileGuide(MobileDestination.LOGIN,false,false))
    }
    @Test fun deliveryOnlyAccountsDoNotGetCashInstructions() {
        val counter=mobileGuide(MobileDestination.BRANCH,false,false)!!
        val manager=mobileGuide(MobileDestination.BRANCH,true,false)!!
        assertNotEquals(counter.key,manager.key)
        assertFalse(counter.steps.any{it.title.contains("Caja")||it.title.contains("Validar")})
        assertTrue(manager.steps.any{it.title.contains("Validar")})
    }
    @Test fun pointHelpIsSpecificToTheSelectedScreen() {
        val guides = PointSection.entries.associateWith { mobileGuide(MobileDestination.POINT, true, false, it)!! }
        assertEquals(4, guides.values.map { it.key }.distinct().size)
        assertTrue(guides.values.all { it.steps.size >= 4 })
        assertTrue(guides.getValue(PointSection.ARRIVING).steps.any { it.text.contains("Incluir en la recepción") })
        assertTrue(guides.getValue(PointSection.READY).steps.any { it.text.contains("código de entrega") })
        assertTrue(guides.getValue(PointSection.DELIVERED).steps.any { it.text.contains("Hoy, Ayer o 7 días") })
        assertTrue(guides.getValue(PointSection.FINANCE).steps.any { it.target == "finance_movements" })
        assertTrue(guides.getValue(PointSection.FINANCE).steps.any { it.target == "finance_income" })
        assertTrue(guides.getValue(PointSection.FINANCE).steps.any { it.target == "finance_outgoing" })
        assertTrue(guides.getValue(PointSection.FINANCE).steps.any { it.target == "finance_remittances" })
        assertTrue(guides.getValue(PointSection.ARRIVING).steps.none { it.target.startsWith("finance_") })
    }
}
