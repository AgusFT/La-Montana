package ar.com.lamontana.mobile
import ar.com.lamontana.mobile.model.MobileDestination
import ar.com.lamontana.mobile.model.PointSection
import ar.com.lamontana.mobile.model.BranchSection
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
        assertEquals(counter.key,manager.key)
        assertNull(mobileGuide(MobileDestination.BRANCH,false,false, branchSection=BranchSection.CASH))
        assertTrue(mobileGuide(MobileDestination.BRANCH,true,false, branchSection=BranchSection.CASH)!!.steps.any{it.title.contains("Validaciones")})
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
    @Test fun branchHelpFollowsTheSelectedView() {
        val guides = BranchSection.entries.associateWith {
            mobileGuide(MobileDestination.BRANCH, true, false, branchSection=it)!!
        }
        assertEquals(5, guides.values.map { it.key }.distinct().size)
        assertTrue(guides.getValue(BranchSection.READY).steps.any { it.target == "branch_example_payment" })
        assertTrue(guides.getValue(BranchSection.ARRIVING).steps.any { it.text.contains("físicamente") })
        assertTrue(guides.getValue(BranchSection.DELIVERED).steps.any { it.target == "branch_delivered_period" })
        assertTrue(guides.getValue(BranchSection.CASH).steps.any { it.target == "cash_validations" })
        assertTrue(guides.getValue(BranchSection.CASH).steps.any { it.target == "cash_example_action" })
        assertTrue(guides.getValue(BranchSection.DISPATCH).steps.any { it.target == "branch_dispatch_rider" })
        assertTrue(guides.values.all { it.steps.size >= 4 })
    }
    @Test fun riderHelpFollowsTheSelectedView() {
        val guides = RiderSection.entries.associateWith {
            mobileGuide(MobileDestination.RIDER, false, false, riderSection=it)!!
        }
        assertEquals(4, guides.values.map { it.key }.distinct().size)
        assertTrue(guides.getValue(RiderSection.CURRENT).steps.any { it.target == "rider_summary" })
        assertTrue(guides.getValue(RiderSection.POINTS).steps.any { it.text.contains("recepción física") })
        assertTrue(guides.getValue(RiderSection.HOME).steps.any { it.target == "rider_example_code" })
        assertTrue(guides.getValue(RiderSection.DELIVERED).steps.any { it.text.contains("historial completo") })
        assertTrue(guides.values.all { it.steps.size >= 4 })
    }
}
