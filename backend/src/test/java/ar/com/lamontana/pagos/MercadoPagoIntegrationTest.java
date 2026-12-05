package ar.com.lamontana.pagos;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import ar.com.lamontana.configuracion.*;
import ar.com.lamontana.configuracion.ConfiguracionController.MedioPago;
import ar.com.lamontana.configuracion.EntregaConfiguracionController.Modalidad;
import ar.com.lamontana.cotizaciones.CotizacionService;
import ar.com.lamontana.organizacion.OrganizacionService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class MercadoPagoIntegrationTest {
    static final String ORIGIN="https://imprenta.example.org",OWNER="admin@example.test",ADMIN="gerencia@example.test",CLIENTE="lector@example.test";
    static final String TOKEN="cuenta-ficticia-para-prueba",SECRET="firma-ficticia-de-ensayo";
    static final JsonMapper json=JsonMapper.builder().build();
    @TempDir Path temp;
    private JdbcTemplate db; private TransactionTemplate tx; private PagoService pagos;
    private OrganizacionService org; private Simulado api; private MercadoPagoService mp;
    private UUID quote,cid;

    static class Simulado extends MercadoPagoApi {
        Map<String,Object> orden;List<Map<String,Object>> refunds=new ArrayList<>();
        boolean perderOrden,perderDevolucion,rechazar,conflictoOrden,transaccionInexistente;int envios;
        Runnable alConsultarPago;
        Boolean cobertura;
        String ordenNueva="ORD987";
        int cancelaciones;
        boolean perderCancelacion;
        Simulado(String key){super(key);}
        @Override JsonNode contracargo(String token,String id,String vendedor){
            assertEquals("123",vendedor);return consultar(token,"/v1/chargebacks/"+id);
        }
        @Override JsonNode consultar(String token,String path){
            if(path.startsWith("/v1/orders?")){
                var params=new HashMap<String,String>();
                for(String pair:path.substring(path.indexOf('?')+1).split("&")){
                    var kv=pair.split("=",2);params.put(kv[0],kv[1]);
                }
                assertEquals(orden.get("external_reference"),params.get("external_reference"));
                var begin=Instant.parse(params.get("begin_date"));var end=Instant.parse(params.get("end_date"));
                assertTrue(end.isAfter(begin)&&Duration.between(begin,end).compareTo(Duration.ofDays(30))<=0);
                return json.valueToTree(Map.of("data",List.of(Map.of("id",orden.get("id")))));
            }
            if(path.equals("/users/me"))return json.valueToTree(Map.of("id",123,"site_id","MLA"));
            if(path.startsWith("/v1/chargebacks/")){
                var caso=new HashMap<String,Object>(Map.of("id","123","payments",List.of("123456"),"amount",30000,
                    "currency","ARS","date_last_updated",Instant.now().toString()));
                caso.put("coverage_applied",cobertura);return json.valueToTree(caso);
            }
            if(path.equals("/v1/payments/123456")&&alConsultarPago!=null){
                Runnable tarea=alConsultarPago;alConsultarPago=null;tarea.run();
                return json.valueToTree(Map.of("id","123456","collector_id","123","live_mode",true));
            }
            if(path.equals("/v1/payments/123456"))return json.valueToTree(Map.of("id","123456","collector_id","123","live_mode",true,"currency_id","ARS",
                "external_reference",orden.get("external_reference"),"transaction_amount","30000","fee_details",List.of(Map.of("fee_payer","collector","amount","100.50")),"transaction_details",Map.of("net_received_amount","29899.50")));
            assertEquals("/v1/orders/"+orden.get("id"),path);return json.valueToTree(orden);
        }
        @Override JsonNode enviar(String token,String path,UUID op,Object body){
            if(path.equals("/v1/orders")){
                var entrada=(Map<?,?>)body;
                if(orden==null){
                    orden=new HashMap<>();
                    for(String field:List.of("total_amount","external_reference","type"))orden.put(field,entrada.get(field));
                    orden.putAll(Map.of("user_id","123","id",token.startsWith("TEST-")?"ORDTST987":ordenNueva,"currency","ARS","status","created",
                        "checkout_url","https://www.mercadopago.com.ar/checkout/v1/redirect?order_id="+ordenNueva));
                }
                assertEquals(orden.get("external_reference"),op.toString());
                if(perderOrden){perderOrden=false;throw new ErrorProveedor(503,"");}
                if(conflictoOrden){conflictoOrden=false;throw new ErrorProveedor(409,"idempotency_key_already_used");}
                return json.valueToTree(orden);
            }
            if(path.equals("/v1/orders/ORD987/cancel")){
                assertNull(body);cancelaciones++;orden.put("status","canceled");
                if(perderCancelacion){perderCancelacion=false;throw new ErrorProveedor(503,"");}
                return json.valueToTree(orden);
            }
            assertEquals("/v1/orders/ORD987/refund",path);envios++;
            if(transaccionInexistente)throw new ErrorProveedor(404,"transaction_not_found");
            if(rechazar){rechazar=false;throw new ErrorProveedor(400,"insufficient_funds");}
            if(perderDevolucion){perderDevolucion=false;throw new ErrorProveedor(503,"");}
            var b=json.valueToTree(body);
            String monto=b.path("transactions").isArray()?b.path("transactions").path(0).path("amount").asString():orden.get("total_amount").toString();
            externa(monto,"REF"+op.toString().replace("-",""));
            return json.valueToTree(Map.of("id","ORD987","transactions",Map.of("refunds",refunds)));
        }
        void acreditar(){orden.put("total_paid_amount",orden.get("total_amount"));orden.put("status","processed");orden.put("status_detail","accredited");
            orden.put("transactions",Map.of("payments",List.of(Map.of("id",orden.get("id").equals("ORDTST987")?"PAYTST123":"PAY123","amount",orden.get("total_amount"),"status","processed",
                "status_detail","accredited","reference",Map.of("id","123456"))),"refunds",refunds));}
        Map<String,Object> externa(String importe,String id){var r=new HashMap<String,Object>(Map.of("id",id,"transaction_id","PAY123","status","processed","amount",importe,"date_created",Instant.now().toString()));refunds.add(r);return r;}
    }
    private String firma(String id)throws Exception{
        String ts=Long.toString(Instant.now().getEpochSecond());
        var mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        return "ts="+ts+",v1="+HexFormat.of().formatHex(mac.doFinal(("id:"+id.toLowerCase(Locale.ROOT)+";request-id:solicitud;ts:"+ts+";").getBytes(StandardCharsets.UTF_8)));
    }
    private void aviso(String id,String tipo)throws Exception{mp.aviso(cid,id,"solicitud",firma(id),json.valueToTree(Map.of("type",tipo,"live_mode",true)));}
    private void usuario(String email,String rol){db.update("""
        INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado)
        SELECT gen_random_uuid(),id_rol,?,'solo-fixture','Cuenta','Prueba','ACTIVO' FROM lamontana.rol WHERE codigo=?
        """,email,rol);}
    private void preparar(EmbeddedPostgres pg)throws Exception{
        var ds=pg.getPostgresDatabase();db=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        Flyway.configure().dataSource(ds).schemas("lamontana").target("43").load().migrate();
        db.execute(new ClassPathResource("migraciones/pedido-con-pago.sql").getContentAsString(StandardCharsets.UTF_8));
        Flyway.configure().dataSource(ds).schemas("lamontana").load().migrate();
        db.update("UPDATE lamontana.usuario SET es_administrador_propietario=true WHERE correo=?",OWNER);
        usuario(ADMIN,"ADMIN_ADMIN");usuario(CLIENTE,"CLIENTE");usuario("operador@example.test","EMPLEADO");usuario("soporte@example.test","ADMIN_ADMIN");
        db.update("UPDATE lamontana.usuario SET es_soporte=true,correo='soporteyg@yg-soluciones.com' WHERE correo='soporte@example.test'");
        db.update("INSERT INTO lamontana.usuario_permiso(id_usuario,id_permiso,id_usuario_otorgante) SELECT u.id_usuario,p.id_permiso,a.id_usuario FROM lamontana.usuario u,lamontana.permiso p,lamontana.usuario a WHERE u.correo=? AND p.codigo=\'REGISTRAR_DEVOLUCION\' AND a.correo=?","operador@example.test",OWNER);
        var branch=db.queryForObject("SELECT codigo_publico FROM lamontana.sucursal",UUID.class);
        var c=new CotizacionService.Condiciones(true,false,"0.00","10000.00","20000.00","ANTES_APROBACION_Y_PRODUCCION",List.of(MedioPago.MERCADO_PAGO),List.of(),null);
        var oferta=new CotizacionService.Oferta(UUID.randomUUID(),1,UUID.randomUUID(),1,new OfertaOperativaService.Sucursal(branch,"Centro","CABA"),List.of(),Modalidad.RETIRO_SUCURSAL,null,null,"Centro",MedioPago.MERCADO_PAGO,"30000.00","0.00","30000.00",c,null,List.of(MedioPago.EFECTIVO,MedioPago.MERCADO_PAGO),true);
        quote=db.queryForObject("""
           INSERT INTO lamontana.cotizacion(codigo_publico,id_usuario_creador,id_sucursal,id_configuracion_version,id_catalogo_revision,estado,
            generada_en,aceptada_en,vigente_hasta,subtotal,costo_entrega,total,oferta)
           SELECT gen_random_uuid(),(SELECT id_usuario FROM lamontana.usuario WHERE correo=?),id_sucursal,id_configuracion_version,
            id_catalogo_revision,'VIGENTE',now(),now(),now()+interval '1 day',30000,0,30000,?::jsonb FROM lamontana.cotizacion LIMIT 1 RETURNING codigo_publico
           """,UUID.class,CLIENTE,json.writeValueAsString(oferta));
        org=new OrganizacionService(db,null,null);var oper=mock(OfertaOperativaService.class);
        when(oper.leer()).thenReturn(new OfertaOperativaService.Contexto(null,null,List.of(),List.of(),List.of()));
        pagos=new PagoService(db,org,oper,new EvaluadorFinanciero(),new CoberturaPagos(db),new CobroPedidoService(db));
        Path key=temp.resolve("maestra");Files.write(key,new SecureRandom().generateSeed(32));api=new Simulado(key.toString());mp=new MercadoPagoService(db,pagos,org,api,tx,ORIGIN);
        cid=mp.vincular(OWNER,TOKEN,SECRET,true).cuenta();
        assertThrows(ResponseStatusException.class,()->mp.cambiar(OWNER,cid,true));
        assertThrows(ResponseStatusException.class,()->mp.aviso(cid,"simulado","solicitud","invalida",json.createObjectNode()));
        aviso("ORDSIMULADOR","order");assertTrue(mp.cambiar(OWNER,cid,true).activa());
        assertFalse(new String(db.queryForObject("SELECT token FROM lamontana.mp_cuenta WHERE id=?",byte[].class,cid),StandardCharsets.UTF_8).contains(TOKEN));
    }
    private UUID cobrar()throws Exception{
        var op=UUID.randomUUID();api.perderOrden=true;
        assertThrows(MercadoPagoApi.ErrorProveedor.class,()->mp.checkout(quote,op,"SALDO",CLIENTE));
        mp=new MercadoPagoService(db,pagos,org,api,tx,ORIGIN);
        api.conflictoOrden=true;
        assertNotNull(mp.checkout(quote,op,"SALDO",CLIENTE).checkout());assertNotNull(mp.checkout(quote,UUID.randomUUID(),"SALDO",CLIENTE).checkout());
        assertEquals(1,db.queryForObject("SELECT count(*) FROM lamontana.mp_orden",Integer.class));
        api.acreditar();api.orden.put("currency","USD");assertThrows(ResponseStatusException.class,()->aviso("ORD987","order"));api.orden.put("currency","ARS");
        var a=CompletableFuture.runAsync(()->{try{aviso("ORD987","order");}catch(Exception e){throw new RuntimeException(e);}});
        aviso("ORD987","order");a.get(10,TimeUnit.SECONDS);
        assertEquals("30000.00",db.queryForObject("SELECT importe FROM lamontana.caja_movimiento WHERE medio='MERCADO_PAGO'",String.class));
        return db.queryForObject("SELECT pago FROM lamontana.mp_orden",UUID.class);
    }
    private MercadoPagoService.Devolucion devolver(String amount){return new MercadoPagoService.Devolucion(UUID.randomUUID(),amount,"Devolución solicitada");}
    @Test void recuperaElEnlaceYConservaElContracargoQueLlegaAntesDelCobro() throws Exception {
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);var id=UUID.randomUUID();api.perderOrden=true;
            assertThrows(MercadoPagoApi.ErrorProveedor.class,()->mp.checkout(quote,id,"SALDO",CLIENTE));
            aviso("ORD987","order");
            var checkout=mp.checkout(quote,id,"SALDO",CLIENTE);
            assertEquals("PENDIENTE",checkout.estado());assertNotNull(checkout.checkout());
            api.acreditar();aviso("123","topic_chargebacks");aviso("ORD987","order");
            UUID pago=db.queryForObject("SELECT pago FROM lamontana.mp_orden",UUID.class);
            assertEquals(0,pagos.saldoReembolso(pago).signum());
            assertThrows(ResponseStatusException.class,()->mp.devolver(pago,devolver("1"),ADMIN));
        }
    }
    @Test void recuperaPorReferenciaUnaCreacionAnteriorAlPlazoDeReenvio() throws Exception {
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);var op=UUID.randomUUID();api.perderOrden=true;
            assertThrows(MercadoPagoApi.ErrorProveedor.class,()->mp.checkout(quote,op,"SALDO",CLIENTE));
            db.update("UPDATE lamontana.mp_orden SET creada=now()-interval '16 hours',estado='EN_REVISION' WHERE id=?",op);
            mp.pendientes();
            var resultado=mp.checkout(quote,UUID.randomUUID(),"SALDO",CLIENTE);
            assertEquals("PENDIENTE",resultado.estado());assertNotNull(resultado.checkout());
            assertEquals(1,db.queryForObject("SELECT count(*) FROM lamontana.mp_orden",Integer.class));
        }
    }
    @Test void conservaDisputaSiSeAcreditaMientrasSeConsultaElPagoSinReferencia() throws Exception {
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);mp.checkout(quote,UUID.randomUUID(),"SALDO",CLIENTE);api.acreditar();
            api.alConsultarPago=()->{
                try{aviso("ORD987","order");}catch(Exception e){throw new IllegalStateException(e);}
            };
            aviso("123","topic_chargebacks");
            var pago=db.queryForObject("SELECT pago FROM lamontana.mp_orden",UUID.class);
            assertEquals(0,pagos.saldoReembolso(pago).signum());
        }
    }
    @Test void rechazoDefinitivoLiberaLaReservaYLaOrdenDisputadaBloqueaAmbasVias() throws Exception {
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);var pago=cobrar();api.transaccionInexistente=true;
            assertEquals("RECHAZADA",mp.devolver(pago,devolver("30000"),ADMIN).estado());
            assertEquals(0,new BigDecimal("30000").compareTo(pagos.saldoReembolso(pago)));
            api.orden.put("status","charged_back");api.orden.put("status_detail","settled");
            api.orden.put("transactions",Map.of("chargebacks",List.of(Map.of("id","CBK01"))));
            aviso("ORD987","order");
            assertEquals("CBK01",db.queryForObject("SELECT contracargo FROM lamontana.mp_orden",String.class));
            assertEquals(0,pagos.saldoReembolso(pago).signum());
            assertEquals(1,api.envios);
        }
    }
    @Test void alRestaurarConOtraClaveExigeRevincularAntesDeActivar() throws Exception {
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);byte[] otra=new byte[32];new SecureRandom().nextBytes(otra);
            Path archivo=temp.resolve("otra-clave");Files.write(archivo,otra);api=new Simulado(archivo.toString());
            mp=new MercadoPagoService(db,pagos,org,api,tx,ORIGIN);mp.comprobarClaveInstalada();
            assertTrue(mp.estado(OWNER).requiereVinculacion());assertFalse(mp.estado(OWNER).activa());
            assertFalse(db.queryForObject("SELECT activa FROM lamontana.mp_cuenta WHERE actual",Boolean.class));
            assertThrows(ResponseStatusException.class,()->mp.cambiar(OWNER,cid,true));
            cid=mp.vincular(OWNER,TOKEN,SECRET,true).cuenta();aviso("ORDSIMULADOR","order");
            assertTrue(mp.cambiar(OWNER,cid,true).activa());assertFalse(mp.estado(OWNER).requiereVinculacion());
        }
    }
    @Test void cobroRepetidoYDevolucionesCompartenSaldo()throws Exception{
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);var pago=cobrar();
            for(String correo:List.of(CLIENTE,"soporteyg@yg-soluciones.com","operador@example.test"))
                assertThrows(ResponseStatusException.class,()->mp.devolver(pago,devolver("1"),correo));
            var vista=pagos.vista(quote,ADMIN,true);long version=vista.pagos().get(0).version();
            assertTrue(vista.pagos().get(0).puedeOrdenarDevolucion());
            tx.executeWithoutResult(s->pagos.devolver(quote,new PagoController.Devolver(UUID.randomUUID(),pago,version,MedioPago.EFECTIVO,"10000","recibo-101",Instant.now(),true,"Efectivo entregado"),ADMIN));
            assertThrows(ResponseStatusException.class,()->mp.devolver(pago,devolver("20001"),ADMIN));
            api.rechazar=true;assertEquals("RECHAZADA",mp.devolver(pago,devolver("100"),ADMIN).estado());
            var d=devolver("5000");assertEquals("CONFIRMADA",mp.devolver(pago,d,ADMIN).estado());mp.devolver(pago,d,ADMIN);
            api.externa("3000","REFEXTERNO");aviso("ORD987","order");aviso("ORD987","order");
            assertEquals(0,new BigDecimal("12000").compareTo(pagos.saldoReembolso(pago)));
            api.perderDevolucion=true;var ultima=devolver("12000");assertEquals("ENVIANDO",mp.devolver(pago,ultima,OWNER).estado());
            assertEquals(0,pagos.saldoReembolso(pago).signum());
            var v=pagos.vista(quote,ADMIN,true).pagos().get(0).version();
            assertThrows(ResponseStatusException.class,()->tx.executeWithoutResult(s->pagos.devolver(quote,new PagoController.Devolver(UUID.randomUUID(),pago,v,MedioPago.EFECTIVO,"1","recibo-102",Instant.now(),true,"Ajuste"),ADMIN)));
            db.update("UPDATE lamontana.mp_devolucion SET ultimo_envio=now()-interval '5 minutes' WHERE id=?",ultima.operacion());
            mp=new MercadoPagoService(db,pagos,org,api,tx,ORIGIN);mp.pendientes();
            assertEquals("CONFIRMADA",db.queryForObject("SELECT estado FROM lamontana.mp_devolucion WHERE id=?",String.class,ultima.operacion()));
            assertEquals("0.00",pagos.vista(quote,ADMIN,true).aplicado());
            assertEquals("29899.50",db.queryForObject("SELECT neto FROM lamontana.mp_orden",String.class));
            var interna=pagos.vista(quote,ADMIN,true).operacionesDigitales().stream().filter(o->o.neto()!=null).findFirst().orElseThrow();
            assertEquals("29899.50",interna.neto());
            var cliente=pagos.vista(quote,CLIENTE,false).operacionesDigitales();
            assertFalse(cliente.isEmpty());assertTrue(cliente.stream().allMatch(o->o.comision()==null&&o.neto()==null&&o.revision()==null));
            assertFalse(mp.estado(OWNER).webhook().contains(TOKEN));
        }
    }
    @Test void devolucionesSimultaneasEnCajaYEnMercadoPagoRespetanElSaldo() throws Exception {
        try (var pg = EmbeddedPostgres.builder().start()) {
            preparar(pg);
            var pago = cobrar();
            long version = pagos.vista(quote, ADMIN, true).pagos().get(0).version();
            var manual = new PagoController.Devolver(UUID.randomUUID(), pago, version, MedioPago.TRANSFERENCIA,
                "20000", "transferencia-321", Instant.now(), true, "Transferencia entregada");
            var digital = devolver("20000");
            var inicio = new CyclicBarrier(2);
            var executor = Executors.newFixedThreadPool(2);
            try {
                var desdeCaja = executor.submit(() -> {
                    inicio.await(10, TimeUnit.SECONDS);
                    return intentaDevolucion(() -> tx.executeWithoutResult(s -> pagos.devolver(quote, manual, ADMIN)));
                });
                var desdeMercadoPago = executor.submit(() -> {
                    inicio.await(10, TimeUnit.SECONDS);
                    return intentaDevolucion(() -> assertEquals("CONFIRMADA", mp.devolver(pago, digital, OWNER).estado()));
                });
                assertNotEquals(desdeCaja.get(15, TimeUnit.SECONDS), desdeMercadoPago.get(15, TimeUnit.SECONDS));
            } finally {
                executor.shutdownNow();
            }
            assertEquals(0, new BigDecimal("10000").compareTo(pagos.saldoReembolso(pago)));
            assertEquals("20000.00", pagos.vista(quote, ADMIN, true).pagos().get(0).devuelto());
        }
    }

    private boolean intentaDevolucion(Runnable accion) {
        try {
            accion.run();
            return true;
        } catch (ResponseStatusException error) {
            assertEquals(409, error.getStatusCode().value());
            return false;
        }
    }

    @Test void pruebaAisladaYAvisoTardio()throws Exception{
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);
            assertEquals(0,new BigDecimal("10000").compareTo(tx.execute(s->pagos.importeCheckout(quote,CLIENTE,"SENA"))));
            cid=mp.vincular(OWNER,"TEST-credencial-ficticia",SECRET,false).cuenta();
            aviso("simulado","order");mp.cambiar(OWNER,cid,true);
            mp.checkout(quote,UUID.randomUUID(),"SENA",CLIENTE);api.acreditar();
            mp.aviso(cid,"ORDTST987","solicitud",firma("ORDTST987"),json.valueToTree(Map.of("type","order","live_mode",false)));
            assertEquals("PRUEBA_APROBADA",db.queryForObject("SELECT estado FROM lamontana.mp_orden",String.class));
            assertEquals(0,db.queryForObject("SELECT count(*) FROM lamontana.pago WHERE medio='MERCADO_PAGO'",Integer.class));
            api.orden=null;cid=mp.vincular(OWNER,TOKEN,SECRET,true).cuenta();aviso("simulado","order");mp.cambiar(OWNER,cid,true);
            mp.checkout(quote,UUID.randomUUID(),"SALDO",CLIENTE);api.acreditar();
            ReflectionTestUtils.setField(pagos,"clock",Clock.offset(Clock.systemUTC(),Duration.ofDays(3)));
            aviso("ORD987","order");
            assertEquals("30000.00",pagos.vista(quote,ADMIN,true).pagos().get(0).disponible());
            assertEquals("0.00",pagos.vista(quote,ADMIN,true).aplicado());
        }
    }
    @Test void confirmacionPerdidaSeConciliaPorIdSinReenviarDinero()throws Exception{
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);var p=cobrar();api.perderDevolucion=true;var d=devolver("120");
            assertEquals("ENVIANDO",mp.devolver(p,d,ADMIN).estado());
            api.externa("120","REFPENDIENTE");aviso("ORD987","order");
            assertThrows(ResponseStatusException.class,()->mp.conciliarDevolucion(d.operacion(),"NOEXISTE",ADMIN));
            assertEquals("CONFIRMADA",mp.conciliarDevolucion(d.operacion(),"REFPENDIENTE",ADMIN).estado());
            mp.conciliarDevolucion(d.operacion(),"REFPENDIENTE",ADMIN);
            assertEquals(1,api.envios);assertEquals("120.00",pagos.vista(quote,ADMIN,true).pagos().get(0).devuelto());
        }
    }
    @Test void rotarConservaLaOrdenYElCambioDeConceptoVerificaLaCancelacion()throws Exception{
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);UUID sena=UUID.randomUUID();
            var primera=mp.checkout(quote,sena,"SENA",CLIENTE);
            cid=mp.vincular(OWNER,TOKEN,SECRET,true).cuenta();
            aviso("simulado","order");mp.cambiar(OWNER,cid,true);
            assertEquals(primera.checkout(),mp.checkout(quote,UUID.randomUUID(),"SENA",CLIENTE).checkout());
            var cambio=mp.checkout(quote,UUID.randomUUID(),"SALDO",CLIENTE);
            assertEquals("CAMBIO_REQUERIDO",cambio.estado());assertEquals(sena,cambio.anterior());
            assertEquals(1,db.queryForObject("SELECT count(*) FROM lamontana.mp_orden",Integer.class));
            api.perderCancelacion=true;
            assertThrows(MercadoPagoApi.ErrorProveedor.class,()->mp.checkout(quote,UUID.randomUUID(),"SALDO",CLIENTE,sena));
            assertEquals("CANCELED",mp.checkout(quote,UUID.randomUUID(),"SALDO",CLIENTE,sena).estado());
            assertEquals(1,api.cancelaciones);
            api.orden=null;api.ordenNueva="ORD988";
            assertNotEquals(primera.checkout(),mp.checkout(quote,UUID.randomUUID(),"SALDO",CLIENTE).checkout());
            assertEquals(1,db.queryForObject("SELECT count(*) FROM lamontana.mp_orden WHERE estado='PENDIENTE'",Integer.class));
        }
    }
    @Test void restauracionDetieneLosReintentosInclusoConLaMismaClave()throws Exception{
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);var pago=cobrar();api.perderDevolucion=true;var d=devolver("5000");
            mp.devolver(pago,d,ADMIN);
            db.update("UPDATE lamontana.mp_devolucion SET estado='RESERVADA',creada=now()-interval '7 days' WHERE id=?",d.operacion());
            api.externa("5000","REFRESTAURADA");
            var marca=temp.resolve("pagos-restaurados");Files.writeString(marca,UUID.randomUUID().toString());
            ReflectionTestUtils.setField(mp,"archivoRestauracion",marca.toString());mp.comprobarClaveInstalada();
            assertFalse(mp.estado(OWNER).activa());mp.pendientes();
            aviso("simulado","order");mp.cambiar(OWNER,cid,true);mp.comprobarClaveInstalada();mp.pendientes();
            assertTrue(mp.estado(OWNER).activa());
            assertEquals(1,api.envios);assertEquals("CONFIRMADA",mp.conciliarDevolucion(d.operacion(),"REFRESTAURADA",ADMIN).estado());
            assertEquals("5000.00",pagos.vista(quote,ADMIN,true).pagos().get(0).devuelto());
        }
    }
    @Test void contracargoGanadoLiberaElSaldoYUnaPerdidaSeAsientaUnaVez()throws Exception{
        for(boolean favorable:List.of(true,false)){
            try(var pg=EmbeddedPostgres.builder().start()){
                preparar(pg);var pago=cobrar();api.cobertura=null;aviso("123","topic_chargebacks");
                assertEquals(0,pagos.saldoReembolso(pago).signum());
                api.cobertura=favorable;aviso("123","topic_chargebacks");aviso("123","topic_chargebacks");
                api.orden.put("status","charged_back");aviso("ORD987","order");
                assertEquals(favorable?"30000.00":"0.00",pagos.saldoReembolso(pago).toPlainString());
                assertEquals(favorable?"0.00":"30000.00",pagos.vista(quote,CLIENTE,false).pendiente());
                assertEquals(favorable?0:1,db.queryForObject("SELECT count(*) FROM lamontana.caja_movimiento WHERE tipo='DEVOLUCION'",Integer.class));
            }
        }
    }
    @Test void laFechaEfectivaYDosDevolucionesParcialesSeConservan()throws Exception{
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);var pago=cobrar();
            var primera=devolver("5000");mp.devolver(pago,primera,ADMIN);mp.devolver(pago,primera,ADMIN);mp.devolver(pago,devolver("5000"),ADMIN);
            assertEquals(2,api.envios);assertEquals("10000.00",pagos.vista(quote,ADMIN,true).pagos().get(0).devuelto());
            var fecha=Instant.now().minus(Duration.ofDays(3)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
            api.externa("250","REFANTES").put("date_created",fecha.toString());
            api.externa("300","REFSINFECHA").remove("date_created");aviso("ORD987","order");
            assertEquals(fecha,db.queryForObject("SELECT fecha FROM lamontana.caja_movimiento WHERE concepto='REFANTES'",java.sql.Timestamp.class).toInstant());
            var sinFecha=db.queryForObject("SELECT id FROM lamontana.mp_devolucion WHERE remota='REFSINFECHA' AND estado='FECHA_PENDIENTE'",UUID.class);
            assertEquals(0,db.queryForObject("SELECT count(*) FROM lamontana.caja_movimiento WHERE concepto='REFSINFECHA'",Integer.class));
            assertEquals("CONFIRMADA",mp.conciliarDevolucion(sinFecha,"REFSINFECHA",ADMIN,fecha).estado());
            assertEquals(fecha,db.queryForObject("SELECT fecha FROM lamontana.caja_movimiento WHERE concepto='REFSINFECHA'",java.sql.Timestamp.class).toInstant());
        }
    }
    @Test void totalRotacionYContracargo()throws Exception{
        try(var pg=EmbeddedPostgres.builder().start()){
            preparar(pg);var p=cobrar();
            var local=new MercadoPagoService(db,pagos,org,api,tx,"");
            assertFalse(local.estado(OWNER).activa());assertThrows(ResponseStatusException.class,()->local.devolver(p,devolver("1"),ADMIN));
            assertThrows(ResponseStatusException.class,()->mp.estado(ADMIN));
            mp.vincular(OWNER,TOKEN,SECRET,true);
            assertEquals("CONFIRMADA",mp.devolver(p,devolver("30000"),ADMIN).estado());aviso("123","topic_chargebacks");
            assertTrue(db.queryForObject("SELECT revision FROM lamontana.mp_orden",String.class).contains("Contracargo"));
            var wrong=temp.resolve("otra");Files.write(wrong,new SecureRandom().generateSeed(32));
            var bytes=api.sellar("privado","cuenta:token");assertEquals("privado",new MercadoPagoApi(temp.resolve("maestra").toString()).abrir(bytes,"cuenta:token"));
            assertThrows(ResponseStatusException.class,()->new MercadoPagoApi(wrong.toString()).abrir(bytes,"cuenta:token"));
        }
    }
}
