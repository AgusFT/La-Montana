package ar.com.lamontana.mobile
import ar.com.lamontana.mobile.model.MobileDestination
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
}
