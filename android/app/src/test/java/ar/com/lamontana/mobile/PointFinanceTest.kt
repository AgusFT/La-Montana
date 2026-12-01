package ar.com.lamontana.mobile

import ar.com.lamontana.mobile.data.PointFinanceApi
import org.junit.Assert.*
import org.junit.Test

class PointFinanceTest {
    @Test fun collectionsUseTheSelectedPeriodAndKeepBankReceiptsSeparate(){
        val api=PointFinanceApi { path->
            assertEquals("/api/punto/finanzas?periodo=SEMANA&pagina=0",path)
            """{"recibido":"45000","efectivo":"25000","transferencia":"20000","directa":"15000",
                "gestionado":"60000","pendiente":"2600","total":1,"movimientos":[{"codigo":"m","cotizacion":"c",
                "pedido":186,"fecha":"2026-11-25T15:00:00Z","importe":"15000","medio":"TRANSFERENCIA",
                "destinoCobro":"La Plata","estado":"PENDIENTE","referencia":"REF-1","puedeVerificar":false}]}"""
        }
        val data=api.collections("SEMANA",0)
        assertEquals("45000",data.amounts.toMap()["Recibido por el punto"])
        assertEquals("15000",data.amounts.toMap()["Directo a sucursal"])
        assertEquals("186",data.movements.single().order)
        assertFalse(data.movements.single().canVerify)
    }
    @Test fun remittanceBalanceIsIndependentOfTheSelectedCollectionPeriod(){
        val api=PointFinanceApi { path->
            assertEquals("/api/punto/rendiciones",path)
            """{"saldo":{"pendiente":"45000","reservado":"15000","disponible":"30000"},"rendiciones":[
                {"fecha":"2026-11-25","importe":"15000","medio":"TRANSFERENCIA","destinatario":"Sucursal","estado":"CONFIRMADA","referencia":"REF-1","motivo":""}],
                "cuentas":[{"cuenta":"1","uso":"RENDICION","medio":"TRANSFERENCIA","nombre":"Sucursal","instrucciones":"Cuenta autorizada"}]}"""
        }
        val data=api.remittances()
        assertEquals("30000",data.available)
        assertEquals("TRANSFERENCIA",data.accounts.single().method)
        assertEquals("REF-1",data.settlements.single().note)
    }
    @Test fun outgoingHistoryUsesLongPeriodsAndPreservesReferenceAndRecipient(){
        val api=PointFinanceApi{path->
            assertEquals("/api/punto/movimientos?tipo=EGRESOS&periodo=SEMESTRE&pagina=1",path)
            """{"total":26,"desde":"2026-07-01","hasta":"2026-12-01","movimientos":[{
                "codigo":"rendicion-1","pedido":null,"importe":"1000.00","medio":"TRANSFERENCIA",
                "destinatario":"Casa Matriz Floresta","estado":"RENDIDO","referencia":"REF-123",
                "fecha":"2026-12-01T15:00:00Z","tipo":"RENDICION","cotizacion":null,
                "entregaDocumentada":false,"puedeVerificar":false,"observacion":"Entrega del mes"}]}"""
        }
        val result=api.movements(true,"SEMESTRE",1)
        assertEquals(26,result.total)
        assertEquals("2026-07-01",result.from)
        assertEquals("RENDIDO",result.movements.single().state)
        assertEquals("Casa Matriz Floresta",result.movements.single().recipient)
        assertEquals("REF-123",result.movements.single().reference)
        assertEquals("",result.movements.single().order)
    }
    @Test fun reportedFundsDoNotStayAvailableWhileAdministrationChecksThem(){
        val api=PointFinanceApi{
            """{"saldo":{"pendiente":"1234","reservado":"1234","confirmado":"500","disponible":"0"},
                "rendiciones":[],"cuentas":[
                {"cuenta":"efectivo","uso":"RENDICION","medio":"EFECTIVO","nombre":"Floresta","instrucciones":"","sucursal":"s1"},
                {"cuenta":"banco","uso":"RENDICION","medio":"TRANSFERENCIA","nombre":"Floresta","instrucciones":"alias.mp","sucursal":"s1"}]}"""
        }
        val view=api.remittances()
        assertEquals("0",view.available)
        assertEquals("1734",view.amounts.toMap()["Rendido acumulado"])
        assertEquals(1,view.accounts.map{it.branch}.distinct().size)
        assertEquals(setOf("EFECTIVO","TRANSFERENCIA"),view.accounts.map{it.method}.toSet())
    }
    @Test fun incomeHistoryUsesDailyPeriodsAndNumericOrderNumbers(){
        val api=PointFinanceApi{path->
            assertEquals("/api/punto/movimientos?tipo=INGRESOS&periodo=HOY&pagina=0",path)
            """{"total":1,"desde":"2026-12-01","hasta":"2026-12-01","movimientos":[{
                "codigo":"cobro","pedido":148,"importe":"1802.00","medio":"TRANSFERENCIA",
                "destinatario":"Floresta","estado":"PENDIENTE","referencia":"REF-148",
                "fecha":"2026-12-01T15:00:00Z","tipo":"AVISO","cotizacion":"cot-148",
                "entregaDocumentada":true,"puedeVerificar":false}]}"""
        }
        val row=api.movements(false,"HOY",0).movements.single()
        assertEquals("148",row.order)
        assertTrue(row.documentedDelivery)
        assertFalse(row.canVerify)
    }
}
