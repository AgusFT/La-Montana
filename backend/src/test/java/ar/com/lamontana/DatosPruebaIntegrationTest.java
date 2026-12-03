package ar.com.lamontana;

import static org.assertj.core.api.Assertions.*;
import ar.com.lamontana.archivos.ArchivosPrivados;
import ar.com.lamontana.catalogo.*;
import ar.com.lamontana.configuracion.*;
import ar.com.lamontana.configuracion.ConfiguracionController.MedioPago;
import ar.com.lamontana.cotizaciones.CotizacionService;
import ar.com.lamontana.entregas.EntregaService;
import ar.com.lamontana.pagos.PagoService;
import ar.com.lamontana.pagos.PagoController;
import ar.com.lamontana.pagos.PagoService.DestinoCobro;
import ar.com.lamontana.puntos.PuntoRetiroController;
import ar.com.lamontana.puntos.PuntoRetiroService;
import ar.com.lamontana.pedidos.*;
import ar.com.lamontana.produccion.ProduccionService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class DatosPruebaIntegrationTest {
    private static final String ADMIN="admin@prueba.local",CLAVE="MontanaPrueba2026!";
    private static final JsonMapper JSON=JsonMapper.builder().build();
    private int port;

    @Test void cajaUnificadaIdentificaRendicionesYValidaSinDuplicarIngresos() throws Exception {
        Path files=Files.createTempDirectory("lamontana-validaciones-caja-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas",true)){
            var jdbc=app.getBean(JdbcTemplate.class);var admin=login(ADMIN);
            var punto=login("punto.caballito.retiro");var encargado=login("sucursal.floresta");
            var account=get(punto,"/api/punto/rendiciones",200).get("cuentas").get(0);
            String branch=account.get("sucursal").asString(),base="/api/operacion/sucursales/"+branch+"/caja";
            var before=get(admin,base,200).get("resumen");
            UUID report=UUID.randomUUID();
            byte[] proof;
            try(var document=new org.apache.pdfbox.pdmodel.PDDocument();var bytes=new java.io.ByteArrayOutputStream()){
                document.addPage(new org.apache.pdfbox.pdmodel.PDPage());document.save(bytes);proof=bytes.toByteArray();
            }
            sendPoint(punto,"POST","/api/punto/rendiciones",Map.of("operacion",report,"cuenta",account.get("cuenta").asString(),
                "importe","0.03","referencia","MP-VALIDACION-1","receptor","Recepción","comprobante",proof),204);
            var ledger=get(admin,base+"/movimientos?vista=VALIDACIONES",200);
            JsonNode reported=null;
            for(var entry:ledger.get("movimientos"))if(entry.get("codigo").asString().equals(report.toString()))reported=entry;
            assertThat(reported).isNotNull();
            assertThat(reported.get("origen").asString()).contains("Caballito");
            assertThat(reported.get("tipo").asString()).isEqualTo("RENDICION_PUNTO");
            assertThat(reported.get("estado").asString()).isEqualTo("PENDIENTE");
            assertThat(reported.get("puedeValidar").asBoolean()).isTrue();
            assertThat(reported.get("responsable").asString()).isNotBlank();
            assertThat(get(admin,base,200).get("resumen")).isEqualTo(before);
            String route=base+"/validaciones/RENDICION/"+report;
            assertThat(Base64.getDecoder().decode(get(admin,route+"/comprobante",200).get("archivo").asString())).isEqualTo(proof);
            get(punto,base+"/movimientos?vista=VALIDACIONES",403);
            UUID other=jdbc.queryForObject("SELECT codigo_publico FROM lamontana.sucursal WHERE codigo_publico<>? LIMIT 1",UUID.class,UUID.fromString(branch));
            get(admin,"/api/operacion/sucursales/"+other+"/caja/validaciones/RENDICION/"+report+"/comprobante",404);
            var decision=Map.of("operacion",UUID.randomUUID(),"corroborado",true,"accion","CONFIRMAR");
            sendPoint(admin,"POST",route,Map.of("operacion",UUID.randomUUID(),"corroborado",false,"accion","CONFIRMAR"),400);
            sendPoint(login("produccion@prueba.local"),"POST",route,decision,403);
            sendPoint(encargado,"POST",route,decision,204);sendPoint(encargado,"POST",route,decision,204);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.caja_movimiento WHERE codigo=?",Long.class,decision.get("operacion"))).isEqualTo(1);
            var confirmed=get(admin,base+"/movimientos?vista=INGRESOS",200);boolean found=false;
            for(var entry:confirmed.get("movimientos"))if(entry.get("codigo").asString().equals(report.toString())){
                found=true;
                assertThat(entry.get("estado").asString()).isEqualTo("CONFIRMADO");
                assertThat(entry.get("verificador").asString()).contains("Florencia");
                assertThat(entry.get("adjunto").asBoolean()).isTrue();
                assertThat(entry.get("puedeValidar").asBoolean()).isFalse();
            }
            assertThat(found).isTrue();
            assertThat(get(admin,route+"/comprobante",200).get("tipo").asString()).isEqualTo("application/pdf");
            assertThat(get(admin,base+"/movimientos?vista=VALIDACIONES",200).toString()).doesNotContain(report.toString());
            sendPoint(admin,"POST",route,Map.of("operacion",UUID.randomUUID(),"corroborado",true,"accion","RECHAZAR","motivo","Cambio de decisión"),409);
            UUID rejected=UUID.randomUUID();
            sendPoint(punto,"POST","/api/punto/rendiciones",Map.of("operacion",rejected,"cuenta",account.get("cuenta").asString(),"importe","0.01","referencia","MP-VALIDACION-2","receptor","Recepción"),204);
            String rejectRoute=base+"/validaciones/RENDICION/"+rejected;
            sendPoint(admin,"POST",rejectRoute,Map.of("operacion",UUID.randomUUID(),"corroborado",true,"accion","RECHAZAR"),400);
            var reject=Map.of("operacion",UUID.randomUUID(),"corroborado",true,"accion","RECHAZAR","motivo","No figura en la cuenta receptora");
            sendPoint(admin,"POST",rejectRoute,reject,204);sendPoint(admin,"POST",rejectRoute,reject,204);
            assertThat(get(admin,base+"/movimientos?vista=INGRESOS",200).toString()).contains(rejected.toString(),"RECHAZADO","No figura en la cuenta receptora");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.caja_movimiento WHERE codigo=?",Long.class,reject.get("operacion"))).isZero();
            String deliveries="/api/operacion/sucursales/"+branch+"/retiros?bandeja=ENTREGADOS";
            var historical=get(admin,deliveries,200);assertThat(historical.get("total").asLong()).isPositive();
            var day=get(admin,deliveries+"&periodo=HOY",200);
            var week=get(admin,deliveries+"&periodo=SEMANA",200);var month=get(admin,deliveries+"&periodo=MES",200);
            assertThat(week.get("total").asLong()).isBetween(day.get("total").asLong(),historical.get("total").asLong());
            assertThat(month.get("total").asLong()).isBetween(day.get("total").asLong(),historical.get("total").asLong());
            long oldOrder=historical.get("pedidos").get(historical.get("pedidos").size()-1).get("numero").asLong();
            assertThat(get(admin,deliveries+"&periodo=HOY&texto=PED-"+oldOrder,200).get("total").asLong()).isZero();
            get(admin,"/api/operacion/sucursales/"+branch+"/retiros?bandeja=ENTREGADOS&periodo=TODO",400);
            get(admin,base+"/movimientos?vista=INVALIDA",400);
            UUID own=UUID.randomUUID();String point=get(punto,"/api/punto/contexto",200).get("punto").asString();
            sendPoint(admin,"POST","/api/operacion/sucursales/"+branch+"/rendiciones-puntos/informes/"+point,
                Map.of("operacion",own,"cuenta",account.get("cuenta").asString(),"importe","0.01","referencia","MP-AUTOR","receptor","Recepción"),204);
            sendPoint(admin,"POST",base+"/validaciones/RENDICION/"+own,Map.of("operacion",UUID.randomUUID(),"corroborado",true,"accion","CONFIRMAR"),403);
            sendPoint(encargado,"POST",base+"/validaciones/RENDICION/"+own,Map.of("operacion",UUID.randomUUID(),"corroborado",true,"accion","CONFIRMAR"),204);
        }finally{limpiar(files);}
    }

    @Test void actualizarCajaDePruebaConservaDatosYNoDuplicaPermisos() throws Exception {
        Path files=Files.createTempDirectory("lamontana-caja-preservada-");
        try(var pg=postgres()){
            long users,orders,payments,remittances,permissions;String history;
            try(var app=iniciar(pg,files,"pruebas",true)){
                var jdbc=app.getBean(JdbcTemplate.class);
                users=count(jdbc,"usuario");orders=count(jdbc,"pedido");payments=count(jdbc,"pago");
                remittances=count(jdbc,"rendicion_punto");permissions=count(jdbc,"usuario_permiso");
                history=jdbc.queryForObject("SELECT jsonb_agg(to_jsonb(r) ORDER BY r.operacion)::text FROM lamontana.rendicion_punto r",String.class);
                jdbc.update("UPDATE lamontana.entorno_prueba SET version_escenario=5 WHERE unica");
            }
            for(int restart=0;restart<2;restart++)try(var app=iniciar(pg,files,"pruebas",true)){
                var jdbc=app.getBean(JdbcTemplate.class);
                assertThat(count(jdbc,"usuario")).isEqualTo(users);assertThat(count(jdbc,"pedido")).isEqualTo(orders);
                assertThat(count(jdbc,"pago")).isEqualTo(payments);assertThat(count(jdbc,"rendicion_punto")).isEqualTo(remittances);
                assertThat(count(jdbc,"usuario_permiso")).isEqualTo(permissions);
                assertThat(jdbc.queryForObject("SELECT jsonb_agg(to_jsonb(r) ORDER BY r.operacion)::text FROM lamontana.rendicion_punto r",String.class)).isEqualTo(history);
                assertThat(jdbc.queryForObject("SELECT version_escenario FROM lamontana.entorno_prueba WHERE unica",Integer.class)).isEqualTo(6);
            }
        }finally{limpiar(files);}
    }

    @Test void cajaGeneralConsolidaSucursalesYPuntosSinDuplicarRendiciones() throws Exception {
        Path files=Files.createTempDirectory("lamontana-caja-global-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas")){
            var jdbc=app.getBean(JdbcTemplate.class);
            var admin=login(ADMIN);var sucursal=login("sucursal.floresta");
            String url="/api/admin/caja/resumen?desde=2026-01-01&hasta="+LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));
            get(sucursal,url,403);
            var all=get(admin,url,200);var branches=get(admin,url+"&ambito=SUCURSAL",200);var points=get(admin,url+"&ambito=PUNTO",200);
            for(String field:List.of("ingresos","egresos","neto","efectivo","transferencias"))
                assertThat(new BigDecimal(all.get(field).asString()))
                    .isEqualByComparingTo(new BigDecimal(branches.get(field).asString()).add(new BigDecimal(points.get(field).asString())));
            assertThat(all.get("movimientos").asLong()).isEqualTo(branches.get("movimientos").asLong()+points.get("movimientos").asLong());
            assertThat(new BigDecimal(all.get("ingresos").asString()).subtract(new BigDecimal(all.get("egresos").asString())))
                .isEqualByComparingTo(new BigDecimal(all.get("neto").asString()));
            UUID floresta=jdbc.queryForObject("SELECT codigo_publico FROM lamontana.sucursal WHERE codigo='FLORESTA'",UUID.class);
            UUID point=jdbc.queryForObject("SELECT codigo_publico FROM lamontana.punto_entrega ORDER BY id_punto_entrega LIMIT 1",UUID.class);
            var selected=get(admin,url+"&sucursal="+floresta+"&punto="+point,200);
            var selectedBranch=get(admin,url+"&sucursal="+floresta+"&punto="+point+"&ambito=SUCURSAL",200);
            var selectedPoint=get(admin,url+"&sucursal="+floresta+"&punto="+point+"&ambito=PUNTO",200);
            assertThat(selected.get("movimientos").asLong()).isEqualTo(selectedBranch.get("movimientos").asLong()+selectedPoint.get("movimientos").asLong());
            get(admin,"/api/admin/caja/resumen?desde=2026-12-01&hasta=2026-01-01",409);
        }finally{limpiar(files);}
    }

    @Test void cajaComparteSaldoPorSucursalYAislaMovimientosComprobantesYArqueos() throws Exception {
        Path files=Files.createTempDirectory("lamontana-caja-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas")){
            var jdbc=app.getBean(JdbcTemplate.class);
            var admin=login(ADMIN);
            var encargado=login("sucursal.floresta");
            var empleado=login("produccion@prueba.local");
            var punto=login("punto.caballito.retiro");
            UUID floresta=jdbc.queryForObject("SELECT codigo_publico FROM lamontana.sucursal WHERE codigo='FLORESTA'",UUID.class);
            UUID medicina=jdbc.queryForObject("SELECT codigo_publico FROM lamontana.sucursal WHERE codigo='MEDICINA'",UUID.class);
            String base="/api/operacion/sucursales/",caja=base+floresta+"/caja",otra=base+medicina+"/caja";
            assertThat(get(encargado,"/api/operacion/contexto",200).get("cajaSucursal").asString()).isEqualTo(floresta.toString());
            get(encargado,otra,403);get(empleado,caja,403);get(punto,caja,403);
            var inicial=get(encargado,caja,200);
            assertThat(get(admin,caja,200)).isEqualTo(inicial);
            String hoy=inicial.get("hoy").asString(),ayer=LocalDate.parse(hoy).minusDays(1).toString();
            get(encargado,caja+"?desde="+ayer+"&hasta="+ayer,200);
            get(encargado,caja+"?desde="+LocalDate.parse(hoy).minusDays(7)+"&hasta="+hoy,403);
            get(admin,caja+"?desde="+ayer+"&hasta="+ayer,200);
            BigDecimal efectivo=new BigDecimal(inicial.get("resumen").get("efectivoActual").asString());
            UUID op=UUID.randomUUID();
            byte[] comprobante=Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jP1sAAAAASUVORK5CYII=");
            var egreso=new ar.com.lamontana.caja.CajaController.NuevoEgreso(op,
                ar.com.lamontana.caja.CajaService.Tipo.PAGO_PROVEEDOR,ar.com.lamontana.caja.CajaService.Medio.EFECTIVO,
                "120.50","Proveedor","Resmas",comprobante);
            sendPoint(encargado,"POST",otra+"/egresos",egreso,403);
            sendPoint(encargado,"POST",caja+"/egresos",egreso,204);
            sendPoint(encargado,"POST",caja+"/egresos",egreso,204);
            var despues=get(admin,caja,200);
            BigDecimal esperado=efectivo.subtract(new BigDecimal("120.50"));
            assertThat(new BigDecimal(despues.get("resumen").get("efectivoActual").asString())).isEqualByComparingTo(esperado);
            assertThat(get(encargado,caja,200)).isEqualTo(despues);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.caja_egreso WHERE id_operacion=?",Long.class,op)).isEqualTo(1);
            String archivo=caja+"/egresos/"+op+"/comprobante";
            var descarga=encargado.send(HttpRequest.newBuilder(uri(archivo)).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
            assertThat(descarga.statusCode()).isEqualTo(200);
            assertThat(descarga.headers().firstValue("Content-Disposition")).hasValueSatisfying(v->assertThat(v).startsWith("attachment"));
            assertThat(descarga.body()).isEqualTo(comprobante);
            var ledger=get(encargado,caja+"/movimientos?vista=EGRESOS",200);
            assertThat(ledger.get("movimientos").get(0).get("codigo").asString()).isEqualTo(op.toString());
            assertThat(ledger.get("movimientos").get(0).get("importe").asString()).isEqualTo("-120.50");
            assertThat(get(encargado,caja+"/validaciones/REGISTRO/"+op+"/comprobante",200).get("tipo").asString()).isEqualTo("image/png");
            get(encargado,otra+"/egresos/"+op+"/comprobante",403);
            get(admin,otra+"/egresos/"+op+"/comprobante",404);
            var rendicion=new ar.com.lamontana.caja.CajaController.NuevoEgreso(UUID.randomUUID(),
                ar.com.lamontana.caja.CajaService.Tipo.RENDICION,ar.com.lamontana.caja.CajaService.Medio.EFECTIVO,
                "50","Administración","Rendición del día",null);
            sendPoint(admin,"POST",caja+"/egresos",rendicion,204);
            var antesDelCierre=esperado.subtract(new BigDecimal("50"));
            assertThat(new BigDecimal(get(encargado,caja,200).get("resumen").get("efectivoActual").asString()))
                .isEqualByComparingTo(antesDelCierre);
            var arqueo=new ar.com.lamontana.caja.CajaController.NuevoArqueo(UUID.randomUUID(),"0",antesDelCierre.toPlainString(),"Conteo de prueba");
            sendPoint(encargado,"POST",caja+"/arqueos",arqueo,204);
            sendPoint(encargado,"POST",caja+"/arqueos",arqueo,204);
            assertThat(jdbc.queryForObject("SELECT diferencia FROM lamontana.caja_arqueo WHERE id_operacion=?",BigDecimal.class,arqueo.operacion()))
                .isEqualByComparingTo(antesDelCierre.negate());
            var cerrado=get(admin,caja,200);
            assertThat(cerrado.get("totalArqueos").asInt()).isEqualTo(1);
            assertThat(cerrado.get("arqueos").get(0).get("cierraCaja").asBoolean()).isTrue();
            assertThat(new BigDecimal(cerrado.get("resumen").get("efectivoActual").asString())).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(new BigDecimal(cerrado.get("resumen").get("efectivoFinal").asString())).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(new BigDecimal(cerrado.get("resumen").get("efectivoApartado").asString())).isEqualByComparingTo(antesDelCierre);
            var ciclo=get(encargado,caja+"?ciclo=true",200);
            assertThat(new BigDecimal(ciclo.get("resumen").get("efectivoInicial").asString())).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(ciclo.get("movimientos").size()).isZero();
            assertThat(get(encargado,caja+"/movimientos?vista=MOVIMIENTOS&ciclo=true",200).get("total").asLong()).isZero();
            assertThat(get(admin,caja+"/movimientos?vista=MOVIMIENTOS",200).get("total").asLong()).isGreaterThan(0);
        } finally {limpiar(files);}
    }

    @Test void cuentasDePuntosAislanPedidosRecibenLotesYCobranConHistorialDeSeisMeses()throws Exception{
        Path files=Files.createTempDirectory("lamontana-cuentas-puntos-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas")){
            var jdbc=app.getBean(JdbcTemplate.class);var service=app.getBean(ar.com.lamontana.puntos.PuntoRetiroService.class);var delivery=app.getBean(EntregaService.class);
            var cab=login("punto.caballito.retiro");var pal=login("punto.palermo.retiro");var admin=login(ADMIN);String alias="punto.caballito.retiro@prueba.local";
            assertThat(get(cab,"/api/auth/me",200).get("puntoRetiro").asBoolean()).isTrue();assertThat(get(cab,"/api/punto/contexto",200).get("nombre").asString()).isEqualTo("Punto Caballito");
            for(String forbidden:List.of("/api/admin/pedidos","/api/operacion/contexto","/api/operacion/puntos-entrega/disponibilidad","/api/cliente/pedidos"))get(cab,forbidden,403);
            var cash=service.buscar(new ar.com.lamontana.puntos.PuntoRetiroController.Buscar("DISPONIBLES","",0),alias).pedidos().stream().filter(p->p.medio().equals("EFECTIVO")&&new BigDecimal(p.saldo()).signum()>0).findFirst().orElseThrow();
            get(pal,"/api/punto/pedidos/"+cash.pedido(),404);get(cab,"/api/operacion/pedidos/"+cash.pedido(),403);
            var p=app.getBean(PedidoService.class).detalle(cash.pedido(),ADMIN,true);get(cab,"/api/operacion/cotizaciones/"+p.cotizacion()+"/archivos",403);
            assertThatThrownBy(()->app.getBean(PedidoService.class).detalle(cash.pedido(),"punto.palermo.retiro@prueba.local",true)).hasMessageContaining("no está disponible");assertThatThrownBy(()->app.getBean(PagoService.class).vista(p.cotizacion(),"punto.palermo.retiro@prueba.local",true)).hasMessageContaining("acceso");
            var transit=service.buscar(new ar.com.lamontana.puntos.PuntoRetiroController.Buscar("POR_LLEGAR","",0),alias).pedidos();assertThat(transit).isNotEmpty();long before=count(jdbc,"movimiento_entrega");var receive=new ar.com.lamontana.puntos.PuntoRetiroController.Recepcion(UUID.randomUUID(),transit.stream().map(i->new ar.com.lamontana.entregas.EntregaController.PedidoLote(i.pedido(),i.version())).toList());
            sendPoint(cab,"POST","/api/punto/recibir",receive,409);
            assertThat(count(jdbc,"movimiento_entrega")).isEqualTo(before);
            for(var row:transit){
                var assigned=jdbc.queryForMap("""
                    SELECT rr.codigo_publico,u.correo
                    FROM lamontana.recorrido_reparto_pedido rp
                    JOIN lamontana.recorrido_reparto rr USING(id_recorrido)
                    JOIN lamontana.pedido p USING(id_pedido)
                    JOIN lamontana.usuario u ON u.id_usuario=rr.id_repartidor
                    WHERE p.codigo_publico=?
                    """,row.pedido());
                var manifest=Map.of("pedidos",List.of(Map.of("pedido",row.pedido(),"version",row.version())));
                String present="/api/rider/recorridos/"+assigned.get("codigo_publico")+"/presentar";
                sendPoint(cab,"POST",present,manifest,403);
                sendPoint(admin,"POST",present,manifest,403);
                var riderSession=login((String)assigned.get("correo"));
                sendPoint(riderSession,"POST",present,manifest,200);
                sendPoint(riderSession,"POST",present,manifest,200);
                var detail=get(cab,"/api/punto/pedidos/"+row.pedido(),200);
                assertThat(detail.get("pedido").get("puedeRecibir").asBoolean()).isTrue();
                assertThat(detail.get("pedido").get("recorrido").asString()).isEqualTo("EN_VIAJE");
            }
            sendPoint(cab,"POST","/api/punto/recibir",receive,200);sendPoint(cab,"POST","/api/punto/recibir",receive,200);assertThat(count(jdbc,"movimiento_entrega")).isEqualTo(before+transit.size());
            for(var row:transit){
                var detail=get(cab,"/api/punto/pedidos/"+row.pedido(),200);
                assertThat(detail.get("pedido").get("puedeRecibir").asBoolean()).isFalse();
                assertThat(detail.get("pedido").get("recorrido").asString()).isEqualTo("DISPONIBLE_PUNTO");
            }
            var foreign=service.buscar(new ar.com.lamontana.puntos.PuntoRetiroController.Buscar("DISPONIBLES","",0),"punto.palermo.retiro@prueba.local").pedidos().get(0);sendPoint(cab,"POST","/api/punto/recibir",new ar.com.lamontana.puntos.PuntoRetiroController.Recepcion(UUID.randomUUID(),List.of(new ar.com.lamontana.entregas.EntregaController.PedidoLote(foreign.pedido(),foreign.version()))),404);
            String customer=jdbc.queryForObject("SELECT u.correo FROM lamontana.pedido p JOIN lamontana.usuario u ON u.id_usuario=p.id_usuario_creador WHERE p.codigo_publico=?",String.class,cash.pedido());String code=delivery.consultar(cash.pedido(),customer,false).codigo().texto();
            var byCode=sendPoint(cab,"POST","/api/punto/pedidos/buscar",new ar.com.lamontana.puntos.PuntoRetiroController.Buscar("DISPONIBLES",code,0),200);assertThat(byCode.get("total").asInt()).isEqualTo(1);assertThat(byCode.toString()).doesNotContain(code);
            String operacionEntrega="/api/operacion/pedidos/"+cash.pedido()+"/entrega";
            var vistaAdmin=get(admin,operacionEntrega,200);
            assertThat(vistaAdmin.get("cobroEfectivo").isNull()).isTrue();
            assertThat(vistaAdmin.get("bloqueosEntrega").toString()).contains("Punto Caballito");
            long pagosAntes=count(jdbc,"pago"),validacionesAntes=count(jdbc,"validacion_codigo_entrega");
            var cobroAdmin=new ar.com.lamontana.entregas.EntregaController.CobrarEntregar(UUID.randomUUID(),cash.version(),code,cash.saldo(),null,null,true,true);
            assertThat(sendPoint(admin,"POST",operacionEntrega+"/cobrar-efectivo",cobroAdmin,403).toString()).contains("Punto Caballito");
            var entregaAdmin=new ar.com.lamontana.entregas.EntregaController.Recibir(UUID.randomUUID(),cash.version(),code,null,null,true);
            assertThat(sendPoint(admin,"POST",operacionEntrega+"/recibir",entregaAdmin,403).toString()).contains("Punto Caballito");
            assertThat(count(jdbc,"pago")).isEqualTo(pagosAntes);
            assertThat(count(jdbc,"validacion_codigo_entrega")).isEqualTo(validacionesAntes);
            var invalid=new ar.com.lamontana.entregas.EntregaController.CobrarEntregar(UUID.randomUUID(),cash.version(),code.equals("ZZZZZZZZ")?"YYYYYYYY":"ZZZZZZZZ",cash.saldo(),null,null,true,true);assertThat(sendPoint(cab,"POST","/api/punto/pedidos/"+cash.pedido()+"/efectivo-entrega",invalid,200).get("aceptado").asBoolean()).isFalse();
            var command=new ar.com.lamontana.entregas.EntregaController.CobrarEntregar(UUID.randomUUID(),cash.version(),code,cash.saldo(),null,null,true,true);long payments=count(jdbc,"pago");var done=sendPoint(cab,"POST","/api/punto/pedidos/"+cash.pedido()+"/efectivo-entrega",command,200);assertThat(done.get("vista").get("estadoPedido").asString()).isEqualTo("CERRADO");sendPoint(cab,"POST","/api/punto/pedidos/"+cash.pedido()+"/efectivo-entrega",command,200);assertThat(count(jdbc,"pago")).isEqualTo(payments+1);
            var transfer=service.buscar(new ar.com.lamontana.puntos.PuntoRetiroController.Buscar("DISPONIBLES","",0),alias).pedidos().stream().filter(o->o.medio().equals("TRANSFERENCIA")&&new BigDecimal(o.saldo()).signum()>0).findFirst().orElseThrow();
            var pay=new ar.com.lamontana.puntos.PuntoRetiroController.Cobro(UUID.randomUUID(),transfer.version(),ar.com.lamontana.configuracion.ConfiguracionController.MedioPago.TRANSFERENCIA,transfer.saldo(),null,true);sendPoint(cab,"POST","/api/punto/pedidos/"+transfer.pedido()+"/cobrar",pay,409);
            var finances=get(cab,"/api/punto/finanzas",200);
            assertThat(new BigDecimal(finances.get("efectivo").asString())).isPositive();
            assertThat(new BigDecimal(finances.get("transferencia").asString())).isZero();
            assertThat(jdbc.queryForObject("SELECT min(e.fecha) FROM lamontana.evento_financiero e JOIN lamontana.cuenta_punto cp ON cp.id_usuario=e.id_actor",Timestamp.class).toInstant()).isBefore(Instant.now().minus(Duration.ofDays(140)));
            UUID point=UUID.fromString(get(cab,"/api/punto/contexto",200).get("punto").asString());var account=service.cuentas(ADMIN).stream().filter(o->o.punto().equals(point)).findFirst().orElseThrow();sendPoint(admin,"PUT","/api/admin/puntos-entrega/cuentas/"+point,new ar.com.lamontana.puntos.PuntoRetiroController.Cambio(UUID.randomUUID(),account.cuenta().version(),account.cuenta().responsable(),false,false),200);get(cab,"/api/punto/contexto",401);
            UUID fresh=UUID.randomUUID();jdbc.update("INSERT INTO lamontana.punto_entrega(codigo_publico,codigo,id_usuario_creador) SELECT ?,'PUNTO-ENSAYO',id_usuario FROM lamontana.usuario WHERE correo=?",fresh,ADMIN);var alta=new ar.com.lamontana.puntos.PuntoRetiroController.Alta(UUID.randomUUID(),"punto.ensayo.retiro","punto.ensayo@prueba.local","Responsable de ensayo",CLAVE,false);sendPoint(admin,"POST","/api/admin/puntos-entrega/cuentas/"+fresh,alta,200);sendPoint(admin,"POST","/api/admin/puntos-entrega/cuentas/"+fresh,alta,200);sendPoint(admin,"POST","/api/admin/puntos-entrega/cuentas/"+fresh,new ar.com.lamontana.puntos.PuntoRetiroController.Alta(UUID.randomUUID(),"punto.otra.retiro","punto.otra@prueba.local","Otro responsable",CLAVE,false),409);
            var freshLogin=login("punto.ensayo.retiro");assertThat(get(freshLogin,"/api/auth/me",200).get("debeCambiarContrasena").asBoolean()).isTrue();get(freshLogin,"/api/punto/contexto",403);
        }finally{limpiar(files);}
    }

    @Test void escenarioFinancieroOpcionalConservaFondosAlReiniciar()throws Exception{
        Path files=Files.createTempDirectory("lamontana-rendiciones-");
        try(var pg=postgres()){
            long pedidos;
            try(var app=iniciar(pg,files,"pruebas",true)){
                var jdbc=app.getBean(JdbcTemplate.class);
                pedidos=count(jdbc,"pedido");
                assertThat(count(jdbc,"rendicion_punto")).isEqualTo(3);
                var admin=login(ADMIN);
                assertThat(get(admin,"/api/admin/finanzas-puntos/historial?estado=RECHAZADA",200).size()).isEqualTo(1);
                var cab=login("punto.caballito.retiro");
                var saldo=get(cab,"/api/punto/rendiciones",200).get("saldo");
                assertThat(new BigDecimal(saldo.get("reservado").asString())).isPositive();
                assertThat(new BigDecimal(saldo.get("disponible").asString())).isPositive();
                var pal=login("punto.palermo.retiro");
                assertThat(new BigDecimal(get(pal,"/api/punto/rendiciones",200).get("saldo").get("pendiente").asString())).isZero();
                get(cab,"/api/admin/finanzas-puntos",403);
            }
            try(var app=iniciar(pg,files,"pruebas",true)){
                var jdbc=app.getBean(JdbcTemplate.class);
                assertThat(count(jdbc,"pedido")).isEqualTo(pedidos);
                assertThat(count(jdbc,"rendicion_punto")).isEqualTo(3);
            }
        }finally{limpiar(files);}
    }

    @Test void devolucionesYReservasConcurrentesRespetanAlPagadorReal() throws Exception {
        Path archivos=Files.createTempDirectory("lamontana-fondos-punto-");
        try(var pg=postgres();var app=iniciar(pg,archivos,"pruebas",true)){
            var admin=login(ADMIN);
            var punto=login("punto.caballito.retiro");
            var rendiciones=get(punto,"/api/punto/rendiciones",200);
            var cuenta=rendiciones.get("cuentas").get(0).get("cuenta").asString();
            var deuda=new BigDecimal(rendiciones.get("saldo").get("pendiente").asString());
            var movimientos=get(admin,"/api/admin/finanzas-puntos/historial?destino=PUNTO_ENTREGA",200);
            JsonNode cobro=null;
            for(var mov:movimientos){
                if("COBRO".equals(mov.get("tipo").asString())&&"EFECTIVO".equals(mov.get("medio").asString())
                    &&mov.get("referencia").asString().startsWith("SIMULACION-")){cobro=mov;break;}
            }
            assertThat(cobro).isNotNull();
            var codigo=UUID.fromString(cobro.get("codigo").asString());
            var cotizacion=cobro.get("cotizacion").asString();
            var ruta="/api/operacion/cotizaciones/"+cotizacion+"/pagos";
            for(boolean pagoDelPunto:List.of(false,true)){
                var pagos=get(admin,ruta,200).get("pagos");
                long version=0;
                for(var pago:pagos)if(codigo.toString().equals(pago.get("codigoPublico").asString()))version=pago.get("version").asLong();
                var comando=new PagoController.Devolver(UUID.randomUUID(),codigo,version,MedioPago.TRANSFERENCIA,"1.00",
                    "DEV-"+UUID.randomUUID(),Instant.now(),true,"Devolución verificada de prueba",pagoDelPunto);
                sendPoint(admin,"POST",ruta+"/devolver",comando,200);
                sendPoint(admin,"POST",ruta+"/devolver",comando,200);
                if(pagoDelPunto)deuda=deuda.subtract(BigDecimal.ONE);
                assertThat(new BigDecimal(get(punto,"/api/punto/rendiciones",200).get("saldo").get("pendiente").asString()))
                    .isEqualByComparingTo(deuda);
            }
            var egresos=get(punto,"/api/punto/movimientos?tipo=EGRESOS&periodo=MES",200);
            boolean devolucionDelPunto=false;
            for(var egreso:egresos.get("movimientos"))if("DEVOLUCION".equals(egreso.get("tipo").asString())){
                devolucionDelPunto=true;assertThat(egreso.get("estado").asString()).isEqualTo("DEVUELTO");
                assertThat(new BigDecimal(egreso.get("importe").asString())).isEqualByComparingTo("1.00");
            }
            assertThat(devolucionDelPunto).isTrue();
            var saldo=get(punto,"/api/punto/rendiciones",200).get("saldo");
            var token=get(punto,"/api/auth/csrf",200).get("token").asString();
            var primer=informeConcurrente(punto,token,cuenta,saldo.get("disponible").asString());
            var segundo=informeConcurrente(punto,token,cuenta,saldo.get("disponible").asString());
            assertThat(List.of(primer.join().statusCode(),segundo.join().statusCode())).containsExactlyInAnyOrder(204,409);
            assertThat(new BigDecimal(get(punto,"/api/punto/rendiciones",200).get("saldo").get("disponible").asString())).isZero();
        }finally{limpiar(archivos);}
    }
    private java.util.concurrent.CompletableFuture<HttpResponse<String>> informeConcurrente(HttpClient cliente,String token,String cuenta,String disponible) {
        var id=UUID.randomUUID();
        var datos=Map.of("operacion",id,"cuenta",cuenta,"importe",disponible,"referencia","SIM-CONCURRENTE-"+id);
        var solicitud=HttpRequest.newBuilder(uri("/api/punto/rendiciones")).timeout(Duration.ofSeconds(20))
            .header("Content-Type","application/json").header("X-CSRF-TOKEN",token)
            .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(datos))).build();
        return cliente.sendAsync(solicitud,HttpResponse.BodyHandlers.ofString());
    }

    @Test void movimientosDelPuntoSeparanIngresosYRendicionesConPeriodosYPaginacion()throws Exception{
        Path files=Files.createTempDirectory("lamontana-movimientos-punto-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas",true)){
            var jdbc=app.getBean(JdbcTemplate.class);var punto=login("punto.caballito.retiro");
            var otro=login("punto.palermo.retiro");var admin=login(ADMIN);
            String correo="punto.caballito.retiro@prueba.local",base="/api/punto/movimientos";
            var finanzas=app.getBean(ar.com.lamontana.puntos.FinanzasPunto.class);
            var resumen=get(punto,"/api/punto/rendiciones",200);
            UUID cuenta=UUID.fromString(resumen.get("cuentas").get(0).get("cuenta").asString());
            var disponible=new BigDecimal(resumen.get("saldo").get("disponible").asString());
            for(int i=0;i<28;i++)finanzas.informar(new ar.com.lamontana.puntos.FinanzasPunto.Informe(
                UUID.randomUUID(),cuenta,"0.01","HIST-"+UUID.randomUUID(),null,"Detalle de prueba",null),()->correo);
            var saldo=get(punto,"/api/punto/rendiciones",200).get("saldo");
            assertThat(new BigDecimal(saldo.get("disponible").asString())).isEqualByComparingTo(disponible.subtract(new BigDecimal("0.28")));
            var hoy=LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires"));
            var primera=get(punto,base+"?tipo=EGRESOS&periodo=MES&pagina=0",200);
            var segunda=get(punto,base+"?tipo=EGRESOS&periodo=MES&pagina=1",200);
            assertThat(primera.get("desde").asString()).isEqualTo(hoy.withDayOfMonth(1).toString());
            assertThat(primera.get("total").asLong()).isEqualTo(31);
            assertThat(primera.get("movimientos").size()).isEqualTo(25);
            assertThat(segunda.get("movimientos").size()).isEqualTo(6);
            var ids=new HashSet<String>();var estados=new HashSet<String>();
            for(var pagina:List.of(primera,segunda))for(var mov:pagina.get("movimientos")){
                assertThat(ids.add(mov.get("codigo").asString())).isTrue();
                assertThat(mov.get("tipo").asString()).isEqualTo("RENDICION");
                estados.add(mov.get("estado").asString());
            }
            assertThat(estados).containsExactlyInAnyOrder("RENDIDO","REVISAR");
            String rendida=primera.get("movimientos").get(0).get("codigo").asString();
            Instant.parse(primera.get("movimientos").get(0).get("fecha").asString());
            String sucursal=resumen.get("cuentas").get(0).get("sucursal").asString();
            var bandejaAdmin=get(admin,"/api/operacion/sucursales/"+sucursal+"/rendiciones-puntos",200);
            assertThat(bandejaAdmin.toString()).contains(rendida,"PENDIENTE");
            sendPoint(admin,"POST","/api/operacion/sucursales/"+sucursal+"/rendiciones-puntos/"+rendida,
                Map.of("operacion",UUID.randomUUID(),"estado","CONFIRMADA"),204);
            assertThat(new BigDecimal(get(punto,"/api/punto/rendiciones",200).get("saldo").get("disponible").asString()))
                .isEqualByComparingTo(disponible.subtract(new BigDecimal("0.28")));
            assertThat(get(otro,base+"?tipo=EGRESOS&periodo=MES",200).get("total").asLong()).isZero();
            assertThat(get(punto,base+"?tipo=EGRESOS&periodo=SEMESTRE",200).get("desde").asString())
                .isEqualTo(hoy.withDayOfMonth(1).minusMonths(5).toString());
            assertThat(get(punto,base+"?tipo=EGRESOS&periodo=ANIO",200).get("desde").asString()).isEqualTo(hoy.withDayOfYear(1).toString());
            var ingresos=get(punto,base+"?tipo=INGRESOS&periodo=HOY",200);
            assertThat(ingresos.get("total").asLong()).isGreaterThanOrEqualTo(3);
            for(var mov:ingresos.get("movimientos"))assertThat(mov.get("tipo").asString()).isIn("COBRO","AVISO");
            assertThat(get(punto,base+"?tipo=INGRESOS&periodo=AYER",200).get("hasta").asString()).isEqualTo(hoy.minusDays(1).toString());
            get(punto,base+"?tipo=EGRESOS&periodo=HOY",409);
            get(punto,base+"?tipo=INGRESOS&periodo=MES",409);
            get(punto,base+"?tipo=EGRESOS&periodo=MES&pagina=-1",409);
            get(admin,base+"?tipo=EGRESOS&periodo=MES",403);
        }finally{limpiar(files);}
    }

    @Test void puntoValidaCodigoYEntregaTransferenciaConComprobanteEnUnPaso()throws Exception{
        Path files=Files.createTempDirectory("lamontana-punto-un-paso-");
        try(var pg=postgres();var av=new ClamavDePrueba();var app=iniciar(pg,files,"pruebas",false,av.port())){
            var jdbc=app.getBean(JdbcTemplate.class);var punto=login("punto.palermo.retiro");var admin=login(ADMIN);
            var service=app.getBean(PuntoRetiroService.class);var delivery=app.getBean(EntregaService.class);
            var row=service.buscar(new PuntoRetiroController.Buscar("DISPONIBLES","",0),"punto.palermo.retiro@prueba.local")
                .pedidos().stream().filter(p->new BigDecimal(p.saldo()).signum()>0).findFirst().orElseThrow();
            var order=app.getBean(PedidoService.class).detalle(row.pedido(),ADMIN,true);
            var code=delivery.consultar(row.pedido(),row.correo(),false).codigo().texto();
            UUID account=UUID.randomUUID();var config=new HashMap<String,Object>();config.put("operacion",account);
            config.put("punto",service.contexto("punto.palermo.retiro@prueba.local").punto());
            config.put("sucursal",order.oferta().sucursal().codigoPublico());config.put("uso","COBRO_ORIGEN");
            config.put("medio","TRANSFERENCIA");config.put("instrucciones","Cuenta del origen");
            config.put("habilitada",true);config.put("verificaPunto",false);config.put("verificaAdmin",true);
            sendPoint(admin,"POST","/api/admin/finanzas-puntos/configuracion",config,204);
            String base="/api/punto/pedidos/"+row.pedido();long payments=count(jdbc,"pago"),deliveries=count(jdbc,"entrega"),attempts=count(jdbc,"intento_pago");
            var wrong=Map.of("operacion",UUID.randomUUID(),"version",row.version(),
                "codigo",code.equals("ZZZZZZZZ")?"YYYYYYYY":"ZZZZZZZZ");
            assertThat(sendPoint(punto,"POST",base+"/validar-codigo",wrong,200).get("aceptado").asBoolean()).isFalse();
            assertThat(count(jdbc,"intento_pago")).isEqualTo(attempts);
            assertThat(sendPoint(punto,"POST",base+"/validar-codigo",Map.of("operacion",UUID.randomUUID(),"version",row.version(),"codigo",code),200)
                .get("aceptado").asBoolean()).isTrue();
            byte[] pdf;
            try(var document=new org.apache.pdfbox.pdmodel.PDDocument();var bytes=new java.io.ByteArrayOutputStream()){
                document.addPage(new org.apache.pdfbox.pdmodel.PDPage());document.save(bytes);pdf=bytes.toByteArray();
            }
            var incorrect=Map.of("operacion",UUID.randomUUID(),"version",row.version(),"codigo",wrong.get("codigo"),"cuenta",account,
                "importe",row.saldo(),"referencia","Referencia no enviada","confirmado",true,"pdf",pdf);
            assertThat(sendPoint(punto,"POST",base+"/transferencia-entrega",incorrect,200).get("aceptado").asBoolean()).isFalse();
            assertThat(count(jdbc,"intento_pago")).isEqualTo(attempts);
            assertThat(count(jdbc,"entrega")).isEqualTo(deliveries);
            var body=Map.of("operacion",UUID.randomUUID(),"version",row.version(),"codigo",code,"cuenta",account,
                "importe",row.saldo(),"referencia","Transferencia documentada "+UUID.randomUUID(),"confirmado",true,"pdf",pdf);
            var delivered=sendPoint(punto,"POST",base+"/transferencia-entrega",body,200);
            assertThat(delivered.get("aceptado").asBoolean()).isTrue();
            assertThat(delivered.get("vista").get("estadoPedido").asString()).isEqualTo("ENTREGADO");
            assertThat(count(jdbc,"entrega")).isEqualTo(deliveries+1);
            assertThat(count(jdbc,"entrega_aviso_punto")).isEqualTo(1);
            assertThat(count(jdbc,"pago")).isEqualTo(payments);
            String today=LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")).toString();
            var deliveredToday=service.buscar(new PuntoRetiroController.Buscar("ENTREGADOS","PED-"+row.numero(),0,"HOY"),"punto.palermo.retiro@prueba.local");
            assertThat(deliveredToday.pedidos()).anySatisfy(item->{
                assertThat(item.pedido()).isEqualTo(row.pedido());
                assertThat(item.entregaDocumentada()).isTrue();
                assertThat(new BigDecimal(item.saldo())).isPositive();
            });
            assertThat(service.contexto("punto.palermo.retiro@prueba.local").entregadosHoy())
                .isEqualTo(service.buscar(new PuntoRetiroController.Buscar("ENTREGADOS","",0,"HOY"),"punto.palermo.retiro@prueba.local").total());
            assertThat(service.buscar(new PuntoRetiroController.Buscar("ENTREGADOS","PED-"+row.numero(),0,"AYER"),"punto.palermo.retiro@prueba.local").pedidos())
                .noneMatch(item->item.pedido().equals(row.pedido()));
            assertThat(service.buscar(new PuntoRetiroController.Buscar("ENTREGADOS","PED-"+row.numero(),0,"SEMANA"),"punto.palermo.retiro@prueba.local").pedidos())
                .anyMatch(item->item.pedido().equals(row.pedido()));
            assertThat(service.finanzas(today,today,0,"punto.palermo.retiro@prueba.local").movimientos())
                .anySatisfy(item->{assertThat(item.entregaDocumentada()).isTrue();assertThat(item.estado()).isEqualTo("PENDIENTE");assertThat(item.puedeVerificar()).isFalse();});
            assertThat(app.getBean(PagoService.class).vista(order.cotizacion(),ADMIN,true).intentos())
                .anySatisfy(i->assertThat(i.estado()).isEqualTo("PENDIENTE"));
            assertThat(sendPoint(punto,"POST",base+"/transferencia-entrega",body,200).get("aceptado").asBoolean()).isTrue();
            assertThat(count(jdbc,"entrega")).isEqualTo(deliveries+1);
            assertThat(count(jdbc,"intento_pago")).isEqualTo(attempts+1);
            var aviso=app.getBean(PagoService.class).vista(order.cotizacion(),ADMIN,true).intentos().stream()
                .filter(i->i.estado().equals("PENDIENTE")&&i.referencia().equals(body.get("referencia"))).findFirst().orElseThrow();
            var quitar=new HashMap<String,Object>(config);
            quitar.put("operacion",UUID.randomUUID());quitar.put("anterior",account);
            quitar.put("instrucciones","");quitar.put("habilitada",false);quitar.put("verificaAdmin",false);
            sendPoint(admin,"POST","/api/admin/finanzas-puntos/configuracion",quitar,204);
            assertThat(app.getBean(ar.com.lamontana.puntos.FinanzasPunto.class).configuracion(()->ADMIN))
                .filteredOn(i->i.get("punto").equals(config.get("punto"))&&i.get("uso").equals("COBRO_ORIGEN")
                    &&i.get("sucursal").equals(config.get("sucursal")))
                .singleElement().satisfies(i->{assertThat(i.get("habilitada")).isEqualTo(false);assertThat(i.get("instrucciones")).isEqualTo("");});
            var recibir=new ar.com.lamontana.pagos.PagoController.Recibir(UUID.randomUUID(),aviso.codigoPublico(),
                ar.com.lamontana.configuracion.ConfiguracionController.MedioPago.TRANSFERENCIA,row.saldo(),aviso.referencia(),
                null,true,"Verificación posterior al retiro de la cuenta",true);
            String cash="/api/operacion/sucursales/"+order.oferta().sucursal().codigoPublico()+"/caja";
            var validations=get(admin,cash+"/movimientos?vista=VALIDACIONES",200);
            assertThat(validations.toString()).contains(aviso.codigoPublico().toString(),"Punto Palermo","TRANSFERENCIA_INFORMADA");
            String validation=cash+"/validaciones/TRANSFERENCIA/"+aviso.codigoPublico();
            assertThat(get(admin,validation+"/comprobante",200).get("tipo").asString()).isEqualTo("application/pdf");
            var cashDecision=Map.of("operacion",recibir.operacion(),"corroborado",true,"accion","CONFIRMAR");
            sendPoint(admin,"POST",validation,cashDecision,204);sendPoint(admin,"POST",validation,cashDecision,204);
            assertThat(get(admin,cash+"/movimientos?vista=VALIDACIONES",200).toString()).doesNotContain(aviso.codigoPublico().toString());
            assertThat(get(admin,cash+"/movimientos?vista=INGRESOS",200).toString()).contains(aviso.codigoPublico().toString(),"CONFIRMADO");
            assertThat(app.getBean(PagoService.class).vista(order.cotizacion(),ADMIN,true).intentos())
                .filteredOn(i->i.codigoPublico().equals(aviso.codigoPublico())).singleElement()
                .satisfies(i->assertThat(i.estado()).isEqualTo("ACREDITADO"));
        }finally{limpiar(files);}
    }

    @Test void puntoEntregaConComprobanteSinAcreditarLaTransferencia()throws Exception{
        Path files=Files.createTempDirectory("lamontana-entrega-con-aviso-");
        try(var pg=postgres();var av=new ClamavDePrueba();var app=iniciar(pg,files,"pruebas",false,av.port())){
            var jdbc=app.getBean(JdbcTemplate.class);
            var service=app.getBean(PuntoRetiroService.class);
            var delivery=app.getBean(EntregaService.class);
            var payments=app.getBean(PagoService.class);
            String correo="punto.palermo.retiro@prueba.local";
            var punto=login("punto.palermo.retiro");var admin=login(ADMIN);
            var row=service.buscar(new PuntoRetiroController.Buscar("DISPONIBLES","",0),correo).pedidos().stream()
                .filter(p->new BigDecimal(p.saldo()).signum()>0).findFirst().orElseThrow();
            var pedido=app.getBean(PedidoService.class).detalle(row.pedido(),ADMIN,true);
            String codigo=delivery.consultar(row.pedido(),row.correo(),false).codigo().texto();
            UUID cuenta=UUID.randomUUID();
            var config=new HashMap<String,Object>();config.put("operacion",cuenta);config.put("punto",service.contexto(correo).punto());
            config.put("sucursal",pedido.oferta().sucursal().codigoPublico());config.put("uso","COBRO_ORIGEN");
            config.put("medio","TRANSFERENCIA");config.put("instrucciones","Cuenta de origen de prueba");
            config.put("habilitada",true);config.put("verificaPunto",false);config.put("verificaAdmin",true);
            sendPoint(admin,"POST","/api/admin/finanzas-puntos/configuracion",config,204);
            String base="/api/punto/pedidos/"+row.pedido();
            sendPoint(punto,"POST",base+"/avisos",Map.of("operacion",UUID.randomUUID(),"version",row.version(),
                "cuenta",cuenta,"importe",row.saldo(),"referencia","Aviso de entrega "+UUID.randomUUID()),200);
            UUID aviso=service.ficha(row.pedido(),correo).avisoPendiente();
            assertThat(aviso).isNotNull();assertThat(service.ficha(row.pedido(),correo).comprobanteValido()).isFalse();
            var entrega=new PuntoRetiroController.EntregarConAviso(UUID.randomUUID(),row.version(),aviso,codigo,true);
            sendPoint(punto,"POST",base+"/entrega-con-aviso",entrega,409);
            byte[] pdf;
            try(var document=new org.apache.pdfbox.pdmodel.PDDocument();var bytes=new java.io.ByteArrayOutputStream()){
                var page=new org.apache.pdfbox.pdmodel.PDPage();document.addPage(page);
                try(var content=new org.apache.pdfbox.pdmodel.PDPageContentStream(document,page)){
                    content.addRect(50,50,200,100);content.fill();
                }
                document.save(bytes);pdf=bytes.toByteArray();
            }
            long pagos=count(jdbc,"pago"),entregas=count(jdbc,"entrega");
            var wrong=new PuntoRetiroController.EntregarConAviso(UUID.randomUUID(),row.version(),aviso,"ZZZZZZZZ".equals(codigo)?"YYYYYYYY":"ZZZZZZZZ",true);
            var wrongCombined=Map.of("operacion",wrong.operacion(),"version",wrong.version(),"aviso",aviso,
                "codigo",wrong.codigo(),"confirmado",true,"pdf",pdf);
            assertThat(sendPoint(punto,"POST",base+"/comprobante-entrega",wrongCombined,200).get("aceptado").asBoolean()).isFalse();
            assertThat(service.ficha(row.pedido(),correo).comprobanteValido()).isTrue();
            assertThat(count(jdbc,"entrega")).isEqualTo(entregas);
            var combined=Map.of("operacion",entrega.operacion(),"version",entrega.version(),"aviso",aviso,
                "codigo",codigo,"confirmado",true,"pdf",pdf);
            var done=sendPoint(punto,"POST",base+"/comprobante-entrega",combined,200);
            assertThat(done.get("vista").get("estadoPedido").asString()).isEqualTo("ENTREGADO");
            sendPoint(punto,"POST",base+"/comprobante-entrega",combined,200);
            assertThat(count(jdbc,"entrega_aviso_punto")).isEqualTo(1);
            assertThat(count(jdbc,"entrega")).isEqualTo(entregas+1);
            assertThat(count(jdbc,"pago")).isEqualTo(pagos);
            assertThat(payments.vista(pedido.cotizacion(),ADMIN,true).intentos()).anySatisfy(i->assertThat(i.estado()).isEqualTo("PENDIENTE"));
            sendPoint(punto,"POST",base+"/entrega-con-aviso",new PuntoRetiroController.EntregarConAviso(UUID.randomUUID(),row.version(),aviso,codigo,true),409);
        }finally{limpiar(files);}
    }

    @Test void puntoCobraConMedioRealYSeparaElDestinoDeLaTransferencia()throws Exception{
        Path files=Files.createTempDirectory("lamontana-destino-cobro-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas")){
            var jdbc=app.getBean(JdbcTemplate.class);
            var service=app.getBean(PuntoRetiroService.class);
            var delivery=app.getBean(EntregaService.class);
            var payments=app.getBean(PagoService.class);
            var pedidos=app.getBean(PedidoService.class);
            record Caso(String punto,MedioPago elegido,MedioPago recibido,DestinoCobro destino){}
            for(var caso:List.of(
                new Caso("caballito",MedioPago.TRANSFERENCIA,MedioPago.EFECTIVO,DestinoCobro.PUNTO_ENTREGA),
                new Caso("caballito",MedioPago.EFECTIVO,MedioPago.TRANSFERENCIA,DestinoCobro.PUNTO_ENTREGA),
                new Caso("palermo",MedioPago.EFECTIVO,MedioPago.TRANSFERENCIA,DestinoCobro.SUCURSAL_ORIGEN))){
                String usuario="punto."+caso.punto()+".retiro";
                String correo=usuario+"@prueba.local";
                var sesion=login(usuario);
                var row=service.buscar(new PuntoRetiroController.Buscar("DISPONIBLES","",0),correo).pedidos().stream()
                    .filter(p->p.medio().equals(caso.elegido().name())&&new BigDecimal(p.saldo()).signum()>0)
                    .findFirst().orElseThrow();
                String ficha="/api/punto/pedidos/"+row.pedido(),ruta=ficha+"/cobro-entrega";

                var pedido=pedidos.detalle(row.pedido(),ADMIN,true);
                String cliente=row.correo();
                String codigo=delivery.consultar(row.pedido(),cliente,false).codigo().texto();
                boolean transferencia=caso.recibido()==MedioPago.TRANSFERENCIA;
                String referencia=transferencia?"Transferencia de prueba "+UUID.randomUUID():null;
                boolean enOrigen=caso.destino()==DestinoCobro.SUCURSAL_ORIGEN;
                if(enOrigen)payments.informar(pedido.cotizacion(),new PagoController.Informar(
                    UUID.randomUUID(),row.saldo(),referencia,"Transferencia informada antes del retiro"),cliente);
                var antes=service.finanzas("","",0,correo);
                long cobros=count(jdbc,"pago");
                if(transferencia){
                    var admin=login(ADMIN);
                    var cuenta=UUID.randomUUID();var config=new HashMap<String,Object>();
                    config.put("operacion",cuenta);config.put("punto",service.contexto(correo).punto());
                    config.put("verificaAdmin",true);config.put("uso",enOrigen?"COBRO_ORIGEN":"COBRO_PUNTO");config.put("medio","TRANSFERENCIA");
                    config.put("instrucciones","Cuenta simulada de integración");config.put("habilitada",true);config.put("verificaPunto",!enOrigen);
                    if(enOrigen)config.put("sucursal",pedido.oferta().sucursal().codigoPublico());
                    sendPoint(admin,"POST","/api/admin/finanzas-puntos/configuracion",config,204);
                    var aviso=Map.of("operacion",UUID.randomUUID(),"cuenta",cuenta,"version",row.version(),"importe",row.saldo(),"referencia",referencia);
                    sendPoint(sesion,"POST",ficha+"/avisos",aviso,200);
                    sendPoint(sesion,"POST",ficha+"/avisos",aviso,200);
                    assertThat(service.ficha(row.pedido(),correo).transferenciaPendiente()).isTrue();
                    assertThat(service.ficha(row.pedido(),correo).mediosSaldo()).isEmpty();
                    assertThat(count(jdbc,"pago")).isEqualTo(cobros);
                    var intento=payments.vista(pedido.cotizacion(),ADMIN,true).intentos().stream().filter(i->referencia.equals(i.referencia())).findFirst().orElseThrow();
                    var confirm=Map.of("operacion",UUID.randomUUID(),"cotizacion",pedido.cotizacion(),"aviso",intento.codigoPublico());
                    sendPoint(sesion,"POST","/api/punto/finanzas/verificar",confirm,enOrigen?403:204);
                    if(enOrigen){
                        var recepcion=new PagoController.Recibir(UUID.randomUUID(),intento.codigoPublico(),MedioPago.TRANSFERENCIA,row.saldo(),referencia,null,true,"Verificación en cuenta de origen",true);
                        payments.recibir(pedido.cotizacion(),recepcion,ADMIN);payments.recibir(pedido.cotizacion(),recepcion,ADMIN);
                    }else sendPoint(sesion,"POST","/api/punto/finanzas/verificar",confirm,204);
                    var entrega=new ar.com.lamontana.entregas.EntregaController.Recibir(UUID.randomUUID(),service.ficha(row.pedido(),correo).entrega().version(),codigo,null,null,true);
                    assertThat(sendPoint(sesion,"POST",ficha+"/entregar",entrega,200).get("aceptado").asBoolean()).isTrue();
                }else{
                    var cobro=new PuntoRetiroController.CobrarEntrega(UUID.randomUUID(),row.version(),codigo,caso.recibido(),row.saldo(),caso.destino(),referencia,null,true);
                    assertThat(sendPoint(sesion,"POST",ruta,cobro,200).get("vista").get("estadoPedido").asString()).isEqualTo("CERRADO");
                    assertThat(sendPoint(sesion,"POST",ruta,cobro,200).get("aceptado").asBoolean()).isTrue();
                }
                assertThat(count(jdbc,"pago")).isEqualTo(cobros+1);
                var vista=payments.vista(pedido.cotizacion(),cliente,false);
                if(enOrigen)assertThat(vista.intentos()).anySatisfy(i->{
                    assertThat(i.referencia()).isEqualTo(referencia);
                    assertThat(i.estado()).isEqualTo("ACREDITADO");
                });
                var pago=vista.pagos().stream().filter(p->p.destinoCobro()!=null).findFirst().orElseThrow();
                assertThat(pago.medio()).isEqualTo(caso.recibido().name());
                assertThat(pago.destinoCobro().tipo()).isEqualTo(caso.destino());
                assertThat(pago.destinoCobro().nombre()).isNotBlank();
                assertThat(get(sesion,ficha,200).get("pagos").toString()).contains(caso.destino().name());
                var caja=jdbc.query("SELECT s.codigo_publico FROM lamontana.caja_movimiento m JOIN lamontana.sucursal s USING(id_sucursal) WHERE m.codigo=?",
                    (r,n)->r.getObject(1,UUID.class),pago.codigoPublico());
                assertThat(caja).isEqualTo(enOrigen?List.of(pedido.oferta().sucursal().codigoPublico()):List.of());
                var despues=service.finanzas("","",0,correo);
                BigDecimal cambio=new BigDecimal(transferencia?despues.transferencia():despues.efectivo())
                    .subtract(new BigDecimal(transferencia?antes.transferencia():antes.efectivo()));
                assertThat(cambio).isEqualByComparingTo(enOrigen?BigDecimal.ZERO:new BigDecimal(row.saldo()));
                if(!transferencia){
                    var branch=pedido.oferta().sucursal().codigoPublico();
                    var admin=login(ADMIN);UUID cuenta=UUID.randomUUID();
                    sendPoint(admin,"POST","/api/admin/finanzas-puntos/configuracion",Map.of("operacion",cuenta,"punto",service.contexto(correo).punto(),"sucursal",branch,"uso","RENDICION","medio","TRANSFERENCIA","instrucciones","Simulada","habilitada",true,"verificaPunto",false),204);
                    var inicial=get(sesion,"/api/punto/rendiciones",200).get("saldo");BigDecimal fondos=new BigDecimal(inicial.get("disponible").asString());
                    String base="/api/operacion/sucursales/"+branch+"/rendiciones-puntos";
                    for(String resultado:List.of("RECHAZADA","CONFIRMADA")){
                        UUID op=UUID.randomUUID();var informe=Map.of("operacion",op,"cuenta",cuenta,"importe",fondos.toPlainString(),"referencia","Rendición de prueba "+op);
                        sendPoint(sesion,"POST","/api/punto/rendiciones",informe,204);sendPoint(sesion,"POST","/api/punto/rendiciones",informe,204);
                        var reservado=get(sesion,"/api/punto/rendiciones",200).get("saldo");
                        assertThat(new BigDecimal(reservado.get("disponible").asString())).isZero();
                        assertThat(new BigDecimal(reservado.get("pendiente").asString())).isEqualByComparingTo(fondos);
                        sendPoint(sesion,"POST","/api/punto/rendiciones",Map.of("operacion",UUID.randomUUID(),"cuenta",cuenta,"importe","1","referencia","exceso"),409);
                        var decision=Map.of("operacion",UUID.randomUUID(),"estado",resultado,"motivo","Verificación de prueba");
                        sendPoint(sesion,"POST",base+"/"+op,decision,403);
                        sendPoint(admin,"POST",base+"/"+op,decision,204);sendPoint(admin,"POST",base+"/"+op,decision,204);
                        var disponible=get(sesion,"/api/punto/rendiciones",200).get("saldo").get("disponible").asString();
                        assertThat(new BigDecimal(disponible)).isEqualByComparingTo(resultado.equals("CONFIRMADA")?BigDecimal.ZERO:fondos);
                    }
                    get(admin,"/api/admin/finanzas-puntos/historial",200);get(admin,"/api/admin/finanzas-puntos",200);
                    var pagoServicio=Map.of("operacion",UUID.randomUUID(),"tipo","PAGO_PUNTO_ENTREGA","medio","TRANSFERENCIA","importe","80000","punto",service.contexto(correo).punto(),"referencia","Servicio de prueba","destinatario","Responsable","concepto","Servicio de retiros");
                    sendPoint(admin,"POST","/api/operacion/sucursales/"+branch+"/caja/egresos",pagoServicio,204);
                    assertThat(new BigDecimal(get(sesion,"/api/punto/rendiciones",200).get("saldo").get("pendiente").asString())).isZero();
                    assertThat(count(jdbc,"pago")).isEqualTo(cobros+1);
                }
            }
        }finally{limpiar(files);}
    }

    @Test void efectivoAlEntregarRegistra155CierraYNoDuplicaNiCobraConCodigoErroneo()throws Exception{
        Path files=Files.createTempDirectory("lamontana-cobro-entrega-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas")){
            var jdbc=app.getBean(JdbcTemplate.class);var orders=app.getBean(PedidoService.class);var delivery=app.getBean(EntregaService.class);var payments=app.getBean(PagoService.class);
            UUID id=jdbc.queryForObject("SELECT p.codigo_publico FROM lamontana.pedido p JOIN lamontana.pedido_actual pa USING(id_pedido) JOIN lamontana.cotizacion c ON c.id_cotizacion=pa.id_cotizacion WHERE p.estado='LISTO_PARA_ENTREGA' AND c.oferta->>'medioPago'='EFECTIVO' AND c.oferta->>'modalidad'='RETIRO_SUCURSAL' ORDER BY p.id_pedido DESC LIMIT 1",UUID.class);
            var view=delivery.consultar(id,ADMIN,true);
            for(int step=0;step<3;step++){var next=view.acciones().stream().filter(a->a.habilitada()).findFirst();if(next.isEmpty())break;view=delivery.mover(id,new ar.com.lamontana.entregas.EntregaController.Movimiento(UUID.randomUUID(),view.version(),next.get().accion(),null,true),ADMIN);}
            var p=orders.detalle(id,ADMIN,true);String client=jdbc.queryForObject("SELECT u.correo FROM lamontana.pedido p JOIN lamontana.usuario u ON u.id_usuario=p.id_usuario_creador WHERE p.codigo_publico=?",String.class,id);
            String code=delivery.consultar(id,client,false).codigo().texto();var funds=payments.vista(p.cotizacion(),ADMIN,true).pagos().get(0);
            payments.devolver(p.cotizacion(),new ar.com.lamontana.pagos.PagoController.Devolver(UUID.randomUUID(),funds.codigoPublico(),funds.version(),ar.com.lamontana.configuracion.ConfiguracionController.MedioPago.EFECTIVO,"155.00","Devolución de ensayo "+UUID.randomUUID(),Instant.now(),true,"Preparar saldo real pendiente para verificar cobro al entregar."),ADMIN);
            view=delivery.consultar(id,ADMIN,true);assertThat(view.saldo()).isEqualTo("155.00");assertThat(view.cobroEfectivo().habilitado()).isTrue();assertThat(view.cobroEfectivo().puedeCerrar()).isTrue();
            long before=count(jdbc,"pago"),events=count(jdbc,"evento_financiero");final long version=view.version();
            var invalid=new ar.com.lamontana.entregas.EntregaController.CobrarEntregar(UUID.randomUUID(),version,code.equals("ZZZZZZZZ")?"YYYYYYYY":"ZZZZZZZZ","155.00",null,null,true,true);
            assertThat(delivery.cobrarEntregar(id,invalid,ADMIN).aceptado()).isFalse();assertThat(delivery.cobrarEntregar(id,invalid,ADMIN).aceptado()).isFalse();assertThat(count(jdbc,"pago")).isEqualTo(before);assertThat(count(jdbc,"evento_financiero")).isEqualTo(events);
            var command=new ar.com.lamontana.entregas.EntregaController.CobrarEntregar(UUID.randomUUID(),version,code,"155.00",null,null,true,true);assertThat(app.getBean(jakarta.validation.Validator.class).validate(command)).isEmpty();
            assertThatThrownBy(()->delivery.cobrarEntregar(id,new ar.com.lamontana.entregas.EntregaController.CobrarEntregar(UUID.randomUUID(),version,code,"154.00",null,null,true,true),ADMIN)).hasMessageContaining("saldo cambió");
            assertThatThrownBy(()->delivery.cobrarEntregar(id,command,"produccion@prueba.local")).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);assertThat(count(jdbc,"pago")).isEqualTo(before);
            jdbc.execute("CREATE FUNCTION lamontana.fallar_entrega_efectivo_test() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'fallo de entrega tras cobro'; END $$");jdbc.execute("CREATE TRIGGER fallar_entrega_efectivo_test BEFORE INSERT ON lamontana.entrega FOR EACH ROW EXECUTE FUNCTION lamontana.fallar_entrega_efectivo_test()");
            try{assertThatThrownBy(()->delivery.cobrarEntregar(id,command,ADMIN)).hasStackTraceContaining("fallo de entrega tras cobro");assertThat(count(jdbc,"pago")).isEqualTo(before);assertThat(count(jdbc,"evento_financiero")).isEqualTo(events);assertThat(delivery.consultar(id,ADMIN,true).saldo()).isEqualTo("155.00");}finally{jdbc.execute("DROP TRIGGER fallar_entrega_efectivo_test ON lamontana.entrega");jdbc.execute("DROP FUNCTION lamontana.fallar_entrega_efectivo_test()");}
            var result=delivery.cobrarEntregar(id,command,ADMIN);assertThat(result.aceptado()).isTrue();assertThat(result.vista().estadoPedido()).isEqualTo("CERRADO");assertThat(result.vista().saldo()).isEqualTo("0.00");assertThat(result.vista().reciboEfectivo().importe()).isEqualTo("155.00");assertThat(result.vista().reciboEfectivo().responsable()).isNotBlank();assertThat(result.vista().reciboEfectivo().fecha()).isNotNull();
            assertThat(delivery.cobrarEntregar(id,command,ADMIN).aceptado()).isTrue();assertThat(count(jdbc,"pago")).isEqualTo(before+1);assertThat(count(jdbc,"evento_financiero")).isEqualTo(events+2);
            assertThat(delivery.consultar(id,ADMIN,true).reciboEfectivo()).isEqualTo(result.vista().reciboEfectivo());
            var financial=payments.vista(p.cotizacion(),ADMIN,true);assertThat(financial.historial().stream().filter(e->e.referencia()!=null&&e.referencia().equals(result.vista().reciboEfectivo().referencia()))).hasSize(2);assertThat(financial.pedidoCerrado()).isTrue();
            assertThatThrownBy(()->delivery.cobrarEntregar(id,new ar.com.lamontana.entregas.EntregaController.CobrarEntregar(command.operacion(),version,code,"155.00","Otro receptor",null,true,true),ADMIN)).hasMessageContaining("otros datos");
        }finally{limpiar(files);}
    }

    @Test void ausenciaDomiciliariaConservaReservaCodigoYPermiteReintentoAuditable()throws Exception{
        Path files=Files.createTempDirectory("lamontana-ausencia-domicilio-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas")){
            var jdbc=app.getBean(JdbcTemplate.class);var orders=app.getBean(PedidoService.class);var delivery=app.getBean(EntregaService.class);
            UUID id=jdbc.queryForObject("SELECT p.codigo_publico FROM lamontana.pedido p JOIN lamontana.reserva_entrega r USING(id_pedido) WHERE p.estado='LISTO_PARA_ENTREGA' AND r.estado='ACTIVA' AND r.modalidad='ENVIO_DOMICILIO' AND lamontana.estado_logistico(p.id_pedido)='EN_VIAJE' AND lamontana.saldo_entrega_cubierto(p.id_pedido) ORDER BY p.id_pedido DESC LIMIT 1",UUID.class);
            var p=orders.detalle(id,ADMIN,true);String client=jdbc.queryForObject("SELECT u.correo FROM lamontana.pedido p JOIN lamontana.usuario u ON u.id_usuario=p.id_usuario_creador WHERE p.codigo_publico=?",String.class,id);
            var original=delivery.consultar(id,client,false).codigo();assertThat(original.texto()).isNotBlank();long before=count(jdbc,"movimiento_entrega");
            var command=new ar.com.lamontana.entregas.EntregaController.Movimiento(UUID.randomUUID(),p.version(),ar.com.lamontana.entregas.EntregaController.Accion.CLIENTE_AUSENTE,null,true);
            var absent=delivery.mover(id,command,ADMIN);assertThat(absent.estadoLogistico()).isEqualTo("CLIENTE_AUSENTE");assertThat(absent.estadoPedido()).isEqualTo("LISTO_PARA_ENTREGA");assertThat(absent.entrega()).isNull();assertThat(delivery.consultar(id,client,false).codigo().texto()).isEqualTo(original.texto());
            delivery.mover(id,command,ADMIN);assertThat(count(jdbc,"movimiento_entrega")).isEqualTo(before+1);assertThat(absent.historial().get(absent.historial().size()-1).actor()).isNotBlank();assertThat(absent.historial().get(absent.historial().size()-1).fecha()).isNotNull();
            var summary=orders.listarGlobal(0,"LISTO_PARA_ENTREGA","MOVIMIENTO_DESC",ADMIN).elementos().stream().filter(o->o.codigoPublico().equals(id)).findFirst().orElseThrow();assertThat(summary.situacionOperativa()).isEqualTo("CLIENTE_AUSENTE");assertThat(summary.ultimoMovimiento().accion()).isEqualTo("CLIENTE_AUSENTE");assertThat(summary.accionEntrega()).isNull();
            assertThatThrownBy(()->delivery.recibir(id,new ar.com.lamontana.entregas.EntregaController.Recibir(UUID.randomUUID(),absent.version(),original.texto(),null,null,true),ADMIN)).hasMessageContaining("recorrido");
            var retry=delivery.mover(id,new ar.com.lamontana.entregas.EntregaController.Movimiento(UUID.randomUUID(),absent.version(),ar.com.lamontana.entregas.EntregaController.Accion.REINTENTAR_ENTREGA,null,true),ADMIN);assertThat(retry.estadoLogistico()).isEqualTo("EN_VIAJE");assertThat(delivery.consultar(id,client,false).codigo().texto()).isEqualTo(original.texto());
            var cliente=login(client);
            String resumenPath="/api/cliente/pedidos/resumen";
            var antes=get(cliente,resumenPath,200);
            assertThat(antes.get("actual").get("estadoLogistico").asString()).isEqualTo("EN_VIAJE");
            var received=delivery.recibir(id,new ar.com.lamontana.entregas.EntregaController.Recibir(UUID.randomUUID(),retry.version(),original.texto(),null,null,true),ADMIN);assertThat(received.aceptado()).isTrue();assertThat(received.vista().estadoPedido()).isEqualTo("ENTREGADO");
            var despues=get(cliente,resumenPath,200);
            assertThat(despues.get("total").asLong()).isEqualTo(antes.get("total").asLong());
            assertThat(despues.get("activos").get("total").asLong()).isEqualTo(antes.get("activos").get("total").asLong()-1);
            assertThat(despues.get("activos").get("elementos")).noneMatch(o->o.get("codigoPublico").asString().equals(id.toString()));
            assertThat(despues.get("actual").isNull()||!despues.get("actual").get("codigoPublico").asString().equals(id.toString())).isTrue();
            assertThat(get(cliente,"/api/cliente/pedidos?estado=ENTREGADO&vista=HISTORIAL",200).get("elementos"))
                .anyMatch(o->o.get("codigoPublico").asString().equals(id.toString()));
            assertThat(delivery.cerrar(id,new ar.com.lamontana.entregas.EntregaController.Cerrar(UUID.randomUUID(),received.vista().version(),null,true),ADMIN).estadoPedido()).isEqualTo("CERRADO");
        }finally{limpiar(files);}
    }

    @Test void bandejaOperativaYDespachoConjuntoConservanCalidadVersionYAuditoria()throws Exception{
        Path files=Files.createTempDirectory("lamontana-bandeja-despacho-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas")){
            var jdbc=app.getBean(JdbcTemplate.class);var orders=app.getBean(PedidoService.class);var delivery=app.getBean(EntregaService.class);
            var production=orders.listarGlobal(0,"EN_PRODUCCION","MOVIMIENTO_DESC",ADMIN);
            assertThat(production.elementos()).isNotEmpty();assertThat(production.elementos()).extracting(PedidoService.Resumen::situacionOperativa).contains("REIMPRESION_REQUERIDA");assertThat(production.elementos()).allSatisfy(p->{assertThat(p.ultimoMovimiento().fecha()).isNotNull();assertThat(p.situacionDesde()).isNotNull();assertThat(p.accionEntrega()).isNull();});
            var ascending=orders.listarGlobal(0,null,"MOVIMIENTO_ASC",ADMIN).elementos();
            assertThat(ascending).isSortedAccordingTo(Comparator.comparing(p->p.ultimoMovimiento().fecha()));
            var ready=orders.listarGlobal(0,"LISTO_PARA_ENTREGA",ADMIN).elementos();
            var candidates=ready.stream().filter(p->p.accionEntrega()!=null).toList();assertThat(candidates).hasSizeGreaterThanOrEqualTo(2);
            var porPreparar=orders.listarGlobal(0,"LISTO_PARA_ENTREGA","MOVIMIENTO_ASC","PREPARAR_ENVIO",ADMIN);
            assertThat(porPreparar.elementos()).isNotEmpty().allMatch(p->"PREPARAR_ENVIO".equals(p.accionEntrega()));
            var seguimiento=orders.listarGlobal(0,"LISTO_PARA_ENTREGA","MOVIMIENTO_ASC","SEGUIMIENTO",ADMIN);
            assertThat(seguimiento.elementos()).isNotEmpty().allMatch(p->p.accionEntrega()==null);
            for(var p:candidates)if(p.accionEntrega().equals("PREPARAR_ENVIO"))delivery.mover(p.codigoPublico(),new ar.com.lamontana.entregas.EntregaController.Movimiento(UUID.randomUUID(),p.version(),ar.com.lamontana.entregas.EntregaController.Accion.PREPARAR_ENVIO,null,true),ADMIN);
            var prepared=orders.listarGlobal(0,"LISTO_PARA_ENTREGA",ADMIN).elementos().stream().filter(p->"SALIR_REPARTO".equals(p.accionEntrega())).limit(2).toList();assertThat(prepared).hasSize(2);
            var porDespachar=orders.listarGlobal(0,"LISTO_PARA_ENTREGA","MOVIMIENTO_ASC","SALIR_REPARTO",ADMIN);
            assertThat(porDespachar.elementos()).hasSizeGreaterThanOrEqualTo(2).allMatch(p->"SALIR_REPARTO".equals(p.accionEntrega()));
            var entries=prepared.stream().map(p->new ar.com.lamontana.entregas.EntregaController.PedidoLote(p.codigoPublico(),p.version())).toList();
            long before=count(jdbc,"movimiento_entrega");
            UUID rider=jdbc.queryForObject("SELECT u.codigo_publico FROM lamontana.usuario u JOIN lamontana.cuenta_repartidor cr USING(id_usuario) WHERE u.estado='ACTIVO' AND cr.activa LIMIT 1",UUID.class);
            assertThatThrownBy(()->delivery.moverLote(new ar.com.lamontana.entregas.EntregaController.MovimientoLote(UUID.randomUUID(),ar.com.lamontana.entregas.EntregaController.Accion.SALIR_REPARTO,entries,null),ADMIN)).hasMessageContaining("rider");
            assertThatThrownBy(()->delivery.mover(entries.get(0).pedido(),new ar.com.lamontana.entregas.EntregaController.Movimiento(UUID.randomUUID(),entries.get(0).version(),ar.com.lamontana.entregas.EntregaController.Accion.SALIR_REPARTO,null,true),ADMIN)).hasMessageContaining("rider");
            assertThat(count(jdbc,"movimiento_entrega")).isEqualTo(before);
            var invalid=new ArrayList<>(entries);var last=entries.get(1);invalid.set(1,new ar.com.lamontana.entregas.EntregaController.PedidoLote(last.pedido(),last.version()-1));
            assertThatThrownBy(()->delivery.moverLote(new ar.com.lamontana.entregas.EntregaController.MovimientoLote(UUID.randomUUID(),ar.com.lamontana.entregas.EntregaController.Accion.SALIR_REPARTO,invalid,rider),ADMIN)).hasMessageContaining("cambió");assertThat(count(jdbc,"movimiento_entrega")).isEqualTo(before);
            var notReady=production.elementos().get(0);invalid.set(1,new ar.com.lamontana.entregas.EntregaController.PedidoLote(notReady.codigoPublico(),notReady.version()));
            assertThatThrownBy(()->delivery.moverLote(new ar.com.lamontana.entregas.EntregaController.MovimientoLote(UUID.randomUUID(),ar.com.lamontana.entregas.EntregaController.Accion.SALIR_REPARTO,invalid,rider),ADMIN)).hasMessageContaining("calidad");assertThat(count(jdbc,"movimiento_entrega")).isEqualTo(before);
            var command=new ar.com.lamontana.entregas.EntregaController.MovimientoLote(UUID.randomUUID(),ar.com.lamontana.entregas.EntregaController.Accion.SALIR_REPARTO,entries,rider);
            // A failure in the final group audit must roll back every order and automatic code.
            jdbc.execute("CREATE FUNCTION lamontana.fallar_lote_test() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'fallo de auditoría de lote'; END $$");
            jdbc.execute("CREATE TRIGGER fallar_lote_test BEFORE INSERT ON lamontana.lote_movimiento_entrega FOR EACH ROW EXECUTE FUNCTION lamontana.fallar_lote_test()");
            try{assertThatThrownBy(()->delivery.moverLote(command,ADMIN)).hasStackTraceContaining("fallo de auditoría de lote");assertThat(count(jdbc,"movimiento_entrega")).isEqualTo(before);}finally{jdbc.execute("DROP TRIGGER fallar_lote_test ON lamontana.lote_movimiento_entrega");jdbc.execute("DROP FUNCTION lamontana.fallar_lote_test()");}
            var result=delivery.moverLote(command,ADMIN);assertThat(result.cantidad()).isEqualTo(2);assertThat(delivery.moverLote(command,ADMIN)).isEqualTo(result);assertThat(count(jdbc,"movimiento_entrega")).isEqualTo(before+2);
            assertThat(result.repartidor().codigoPublico()).isEqualTo(rider);assertThat(result.recorrido()).isNotNull();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.recorrido_reparto_pedido rp JOIN lamontana.recorrido_reparto r USING(id_recorrido) WHERE r.codigo_publico=?",Long.class,result.recorrido())).isEqualTo(2L);
            for(var entry:entries){var view=delivery.consultar(entry.pedido(),ADMIN,true);assertThat(view.estadoLogistico()).isEqualTo("EN_VIAJE");assertThat(view.codigo()).isNotNull();assertThat(view.historial().get(view.historial().size()-1).motivo()).contains(command.operacion().toString());}
            assertThat(jdbc.queryForObject("SELECT actor_nombre FROM lamontana.lote_movimiento_entrega WHERE id_operacion=?",String.class,command.operacion())).isNotBlank();
            assertThatThrownBy(()->delivery.moverLote(command,"cliente1@prueba.local")).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        }finally{limpiar(files);}
    }

    @Test void operacionDiariaDeImpresorasYPuntosNoReescribeElMotor()throws Exception{
        Path files=Files.createTempDirectory("lamontana-operacion-diaria-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas")){
            var jdbc=app.getBean(JdbcTemplate.class);var printers=app.getBean(ar.com.lamontana.produccion.OperacionImpresoraService.class);var production=app.getBean(ar.com.lamontana.produccion.ProduccionService.class);var points=app.getBean(DisponibilidadPuntoService.class);
            String versions=jdbc.queryForObject("SELECT jsonb_agg(to_jsonb(c) ORDER BY numero_version)::text FROM lamontana.configuracion_version c",String.class);
            var approved=jdbc.query("SELECT codigo_publico FROM lamontana.pedido WHERE estado='APROBADO' ORDER BY id_pedido DESC",(r,n)->r.getObject(1,UUID.class));
            UUID order=null,printer=null,item=null;int sheets=0;
            for(UUID candidate:approved){var view=production.consultar(candidate,ADMIN);for(var i:view.items())if(i.puedeIniciar())for(var p:i.impresoras())if(p.compatible()){order=candidate;printer=p.codigoPublico();item=i.codigoPublico();sheets=app.getBean(PedidoService.class).detalle(candidate,ADMIN,true).oferta().items().stream().filter(o->o.codigoPublico().equals(i.codigoPublico())).findFirst().orElseThrow().precio().hojas();break;}if(order!=null)break;}
            assertThat(order).isNotNull();final UUID target=printer,orderId=order,itemId=item;
            var initial=printers.estado(target);var count=new ar.com.lamontana.produccion.OperacionImpresoraController.Cambio(UUID.randomUUID(),initial.version(),ar.com.lamontana.produccion.OperacionImpresoraController.Accion.CONTAR,sheets+500,"");
            var counted=printers.cambiar(target,count,ADMIN);printers.cambiar(target,count,ADMIN);assertThat(printers.estado(target).hojas()).isEqualTo(sheets+500);
            var disabled=printers.cambiar(target,new ar.com.lamontana.produccion.OperacionImpresoraController.Cambio(UUID.randomUUID(),counted.version(),ar.com.lamontana.produccion.OperacionImpresoraController.Accion.DESHABILITAR,null,""),ADMIN);
            long orderVersion=production.consultar(orderId,ADMIN).version();var start=new ar.com.lamontana.produccion.ProduccionController.Inicio(UUID.randomUUID(),orderVersion,itemId,target,"",true);
            assertThatThrownBy(()->production.iniciar(orderId,start,ADMIN)).hasMessageContaining("disponibilidad");
            printers.cambiar(target,new ar.com.lamontana.produccion.OperacionImpresoraController.Cambio(UUID.randomUUID(),disabled.version(),ar.com.lamontana.produccion.OperacionImpresoraController.Accion.HABILITAR,null,""),ADMIN);
            production.iniciar(orderId,start,ADMIN);production.iniciar(orderId,start,ADMIN);assertThat(printers.estado(target).hojas()).isEqualTo(500);assertThat(printers.historial(target,0,ADMIN).eventos().stream().filter(e->e.accion().equals("ASIGNAR_TRABAJO"))).hasSize(1);
            var beforeFailure=printers.estado(target);jdbc.execute("CREATE FUNCTION lamontana.fallar_papel_test() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'fallo de auditoría de papel'; END $$");jdbc.execute("CREATE TRIGGER fallar_papel_test BEFORE INSERT ON lamontana.evento_operacion_impresora FOR EACH ROW EXECUTE FUNCTION lamontana.fallar_papel_test()");
            try{assertThatThrownBy(()->printers.cambiar(target,new ar.com.lamontana.produccion.OperacionImpresoraController.Cambio(UUID.randomUUID(),beforeFailure.version(),ar.com.lamontana.produccion.OperacionImpresoraController.Accion.RECARGAR,25,""),ADMIN)).hasStackTraceContaining("fallo de auditoría");assertThat(printers.estado(target)).isEqualTo(beforeFailure);}finally{jdbc.execute("DROP TRIGGER fallar_papel_test ON lamontana.evento_operacion_impresora");jdbc.execute("DROP FUNCTION lamontana.fallar_papel_test()");}
            var point=points.listar(ADMIN).puntos().get(0);var state=point.disponibilidad();var next=state.estado().equals("HABILITADO")?DisponibilidadPuntoController.Estado.DESHABILITADO:DisponibilidadPuntoController.Estado.HABILITADO;
            var change=new DisponibilidadPuntoController.Cambiar(UUID.randomUUID(),state.version(),next);points.cambiar(point.codigoPublico(),change,ADMIN);points.cambiar(point.codigoPublico(),change,ADMIN);assertThat(points.historial(point.codigoPublico(),0,ADMIN).eventos()).isNotEmpty();
            assertThatThrownBy(()->printers.listar("caja@prueba.local")).hasMessageContaining("acceso");assertThatThrownBy(()->points.listar("caja@prueba.local")).hasMessageContaining("permiso");
            assertThat(jdbc.queryForObject("SELECT jsonb_agg(to_jsonb(c) ORDER BY numero_version)::text FROM lamontana.configuracion_version c",String.class)).isEqualTo(versions);
        }finally{limpiar(files);}
    }

    @Test void cobroSimpleConservaAuditoriaYNoDuplicaUnaConfirmacion() throws Exception {
        Path files=Files.createTempDirectory("lamontana-cobro-simple-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas")){
            var jdbc=app.getBean(JdbcTemplate.class);var pagos=app.getBean(PagoService.class);
            UUID quote=jdbc.queryForObject("SELECT c.codigo_publico FROM lamontana.cotizacion c JOIN lamontana.pedido_actual pa USING(id_cotizacion) JOIN lamontana.pedido p USING(id_pedido) WHERE p.estado='PENDIENTE_REVISION' AND c.total>coalesce((SELECT sum(a.neto) FROM lamontana.aplicacion_pago_neta a WHERE a.id_cotizacion=c.id_cotizacion),0) ORDER BY p.id_pedido DESC LIMIT 1",UUID.class);
            var before=pagos.vista(quote,ADMIN,true);BigDecimal amount=new BigDecimal(before.pendiente()).add(new BigDecimal("50.00"));UUID op=UUID.randomUUID();
            var command=new ar.com.lamontana.pagos.PagoController.Recibir(op,null,ar.com.lamontana.configuracion.ConfiguracionController.MedioPago.TRANSFERENCIA,amount.toPlainString(),null,null,true,"",true);
            long paymentsBeforeFailure=count(jdbc,"pago"),eventsBeforeFailure=count(jdbc,"evento_financiero");
            jdbc.execute("CREATE FUNCTION lamontana.fallar_aplicacion_prueba() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'fallo de aplicación para comprobar rollback'; END $$");
            jdbc.execute("CREATE TRIGGER fallar_aplicacion_prueba BEFORE INSERT ON lamontana.aplicacion_pago_cotizacion FOR EACH ROW EXECUTE FUNCTION lamontana.fallar_aplicacion_prueba()");
            try{assertThatThrownBy(()->pagos.recibir(quote,command,ADMIN)).hasStackTraceContaining("fallo de aplicación");assertThat(count(jdbc,"pago")).isEqualTo(paymentsBeforeFailure);assertThat(count(jdbc,"evento_financiero")).isEqualTo(eventsBeforeFailure);}
            finally{jdbc.execute("DROP TRIGGER fallar_aplicacion_prueba ON lamontana.aplicacion_pago_cotizacion");jdbc.execute("DROP FUNCTION lamontana.fallar_aplicacion_prueba()");}
            long countBefore=count(jdbc,"pago");var result=pagos.recibir(quote,command,ADMIN);
            assertThat(count(jdbc,"pago")).isEqualTo(countBefore+1);assertThat(result.pendiente()).isEqualTo("0.00");
            var received=result.pagos().stream().filter(p->p.referencia().equals("Registro interno "+op)).findFirst().orElseThrow();
            assertThat(received.disponible()).isEqualTo("50.00");assertThat(received.recibidoEn()).isNotNull();
            var receipt=result.historial().stream().filter(e->e.tipo().equals("RECIBIR")&&e.referencia().equals(received.referencia())).findFirst().orElseThrow();
            assertThat(receipt.actor()).isNotBlank();assertThat(receipt.fecha()).isNotNull();assertThat(receipt.importe()).isEqualTo(amount.setScale(2).toPlainString());assertThat(receipt.medio()).isEqualTo("TRANSFERENCIA");
            assertThat(result.historial().stream().filter(e->e.tipo().equals("APLICAR")&&received.referencia().equals(e.referencia()))).hasSize(1);
            long events=count(jdbc,"evento_financiero");pagos.recibir(quote,command,ADMIN);assertThat(count(jdbc,"pago")).isEqualTo(countBefore+1);assertThat(count(jdbc,"evento_financiero")).isEqualTo(events);
            var conflict=new ar.com.lamontana.pagos.PagoController.Recibir(op,null,command.medio(),"1.00",null,null,true,"",true);
            assertThatThrownBy(()->pagos.recibir(quote,conflict,ADMIN)).hasMessageContaining("otros datos");
        }finally{limpiar(files);}
    }

    @Test void seisMesesSonConsultablesPorAdminCajaYLosCuatroClientesYPersistenAlReiniciar() throws Exception {
        Path files=Files.createTempDirectory("lamontana-seis-meses-");
        try(var pg=postgres()) {
            ConfigurableApplicationContext app=iniciar(pg,files,"pruebas");
            try {
                var jdbc=app.getBean(JdbcTemplate.class);
                assertThat(count(jdbc,"usuario")).isEqualTo(11);
                assertThat(count(jdbc,"sucursal")).isEqualTo(3);
                assertThat(count(jdbc,"punto_entrega")).isEqualTo(2);
                assertThat(count(jdbc,"configuracion_version")).isEqualTo(4);
                assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.configuracion_version WHERE estado='HISTORICA'",Integer.class)).isEqualTo(3);
                assertThat(count(jdbc,"pedido")).isGreaterThanOrEqualTo(120);
                assertThat(jdbc.queryForObject("SELECT min(confirmada_en) FROM lamontana.pedido",java.sql.Timestamp.class).toInstant()).isBefore(Instant.now().minus(Duration.ofDays(150)));
                assertThat(jdbc.queryForList("SELECT DISTINCT estado FROM lamontana.pedido",String.class)).containsExactlyInAnyOrder("PENDIENTE_REVISION","CORRECCION_SOLICITADA","APROBADO","EN_PRODUCCION","LISTO_PARA_ENTREGA","ENTREGADO","CERRADO","CANCELADO","RECHAZADO");
                comprobarCatalogo(app);
                comprobarConfiguraciones(app);
                comprobarPedidosYCaja(app);
                comprobarHttp(app);
                comprobarContinuacion(app);
                long pedidos=count(jdbc,"pedido"),pagos=count(jdbc,"pago");
                app.close();app=iniciar(pg,files,"pruebas");
                assertThat(count(app.getBean(JdbcTemplate.class),"pedido")).isEqualTo(pedidos);
                assertThat(count(app.getBean(JdbcTemplate.class),"pago")).isEqualTo(pagos);
                assertThat(count(app.getBean(JdbcTemplate.class),"configuracion_version")).isEqualTo(4);
                System.out.println("ESCENARIO_VERIFICADO pedidos="+pedidos+", pagos="+pagos+", papeles=27 variantes, tarifas=54 por revisión, versiones=4");
            } finally {app.close();}
        } finally {limpiar(files);}
    }

    @Test void ridersRecorridosYKioscosConservanLaCadenaCompletaDeCustodia() throws Exception {
        Path files=Files.createTempDirectory("lamontana-riders-recorridos-");
        try(var pg=postgres();var app=iniciar(pg,files,"pruebas")){
            var jdbc=app.getBean(JdbcTemplate.class);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.cuenta_repartidor WHERE activa",Long.class)).isEqualTo(2L);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.recorrido_reparto WHERE estado='EN_REPARTO'",Integer.class)).isGreaterThanOrEqualTo(2);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.recorrido_reparto WHERE estado='FINALIZADO'",Integer.class)).isPositive();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.historial_estado_pedido h WHERE h.accion='SALIR_REPARTO' AND NOT EXISTS(SELECT 1 FROM lamontana.recorrido_reparto_pedido rp WHERE rp.id_pedido=h.id_pedido)",Integer.class)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.evento_recorrido_reparto WHERE accion='ASIGNAR_E_INICIAR'",Long.class)).isEqualTo(count(jdbc,"recorrido_reparto"));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.historial_estado_pedido h JOIN lamontana.cuenta_punto cp ON cp.id_usuario=h.id_actor WHERE h.accion IN ('LLEGAR_PUNTO','ENTREGAR')",Integer.class)).isPositive();
            String rider=jdbc.queryForObject("SELECT u.correo FROM lamontana.recorrido_reparto rr JOIN lamontana.usuario u ON u.id_usuario=rr.id_repartidor WHERE rr.estado='EN_REPARTO' ORDER BY rr.fecha_asignacion DESC LIMIT 1",String.class);
            var session=login(rider);var profile=get(session,"/api/auth/me",200);assertThat(profile.get("repartidor").asBoolean()).isTrue();assertThat(profile.get("puntoRetiro").asBoolean()).isFalse();
            var admin=login(ADMIN);var available=get(admin,"/api/operacion/repartidores",200);assertThat(available.size()).isEqualTo(2);
            get(login("cliente1@prueba.local"),"/api/operacion/repartidores",403);get(login("punto.caballito.retiro"),"/api/operacion/repartidores",403);get(session,"/api/operacion/repartidores",403);
            var employees=get(admin,"/api/admin/empleados",200);int enabled=0;for(var employee:employees)if(employee.get("repartidor").asBoolean())enabled++;assertThat(enabled).isEqualTo(2);
            var route=get(session,"/api/rider/recorridos/activo",200);assertThat(route.get("pedidos").size()).isPositive();assertThat(route.get("asignadoPor").asString()).isNotBlank();
            for(var order:route.get("pedidos"))assertThat(jdbc.queryForObject("SELECT u.correo FROM lamontana.recorrido_reparto_pedido rp JOIN lamontana.recorrido_reparto rr USING(id_recorrido) JOIN lamontana.usuario u ON u.id_usuario=rr.id_repartidor JOIN lamontana.pedido p USING(id_pedido) WHERE p.codigo_publico=?",String.class,UUID.fromString(order.get("codigoPublico").asString()))).isEqualTo(rider);
            get(login("punto.caballito.retiro"),"/api/rider/recorridos/activo",403);
            assertThat(get(session,"/api/operacion/contexto",200).get("sucursales").size()).isZero();
            var propio=login(ADMIN);
            assertThat(sendPoint(propio,"POST","/api/admin/reparto/propio",Map.of(),200).get("aceptado").asBoolean()).isTrue();
            assertThat(get(propio,"/api/auth/me",200).get("repartidor").asBoolean()).isTrue();
            assertThat(get(propio,"/api/rider/recorridos",200).size()).isZero();
            var pedido=route.get("pedidos").get(0);
            sendPoint(propio,"POST","/api/rider/pedidos/"+pedido.get("codigoPublico").asString()+"/parada",
                Map.of("operacion",UUID.randomUUID(),"version",pedido.get("version").asLong(),
                    "accion","LLEGAR_PUNTO","confirmado",true),403);
            var punto=jdbc.queryForMap("""
                SELECT p.codigo_publico,p.version,u.correo FROM lamontana.pedido p
                JOIN lamontana.reserva_entrega re USING(id_pedido)
                JOIN lamontana.recorrido_reparto_pedido rp USING(id_pedido)
                JOIN lamontana.recorrido_reparto rr USING(id_recorrido)
                JOIN lamontana.usuario u ON u.id_usuario=rr.id_repartidor
                WHERE rr.estado='EN_REPARTO' AND re.estado='ACTIVA' AND re.modalidad='RETIRO_PUNTO_ENTREGA'
                  AND lamontana.estado_logistico(p.id_pedido)='EN_VIAJE' LIMIT 1
                """);
            var pointId=punto.get("codigo_publico");
            sendPoint(login((String)punto.get("correo")),"POST","/api/rider/pedidos/"+pointId+"/parada",
                Map.of("operacion",UUID.randomUUID(),"version",punto.get("version"),"accion","LLEGAR_PUNTO","confirmado",true),200);
            assertThat(jdbc.queryForObject("""
                SELECT rp.presentado_en IS NOT NULL AND lamontana.estado_logistico(p.id_pedido)='EN_VIAJE'
                FROM lamontana.recorrido_reparto_pedido rp JOIN lamontana.pedido p USING(id_pedido)
                WHERE p.codigo_publico=?
                """,Boolean.class,pointId)).isTrue();
            var domicilio=jdbc.queryForMap("""
                SELECT p.codigo_publico,p.version,u.correo rider,u.nombre nombre_rider,c.correo cliente FROM lamontana.pedido p
                JOIN lamontana.reserva_entrega re USING(id_pedido)
                JOIN lamontana.recorrido_reparto_pedido rp USING(id_pedido)
                JOIN lamontana.recorrido_reparto rr USING(id_recorrido)
                JOIN lamontana.usuario u ON u.id_usuario=rr.id_repartidor
                JOIN lamontana.usuario c ON c.id_usuario=p.id_usuario_creador
                WHERE rr.estado='EN_REPARTO' AND re.estado='ACTIVA' AND re.modalidad='ENVIO_DOMICILIO'
                  AND lamontana.estado_logistico(p.id_pedido)='EN_VIAJE'
                  AND lamontana.saldo_entrega_cubierto(p.id_pedido) LIMIT 1
                """);
            UUID homeId=(UUID)domicilio.get("codigo_publico");
            var clienteDomicilio=login((String)domicilio.get("cliente"));
            String detalleDomicilio="/api/cliente/pedidos/"+homeId;
            var pedidoEnViaje=get(clienteDomicilio,detalleDomicilio,200);
            assertThat(pedidoEnViaje.get("nombreRepartidor").asString()).isEqualTo(domicilio.get("nombre_rider"));
            assertThat(pedidoEnViaje.toString()).doesNotContain((String)domicilio.get("rider"));
            String clientePunto=jdbc.queryForObject("""
                SELECT u.correo FROM lamontana.pedido p JOIN lamontana.usuario u ON u.id_usuario=p.id_usuario_creador
                WHERE p.codigo_publico=?
                """,String.class,pointId);
            assertThat(get(login(clientePunto),"/api/cliente/pedidos/"+pointId,200).get("nombreRepartidor").isNull()).isTrue();
            String codigo=app.getBean(EntregaService.class).consultar(homeId,(String)domicilio.get("cliente"),false).codigo().texto();
            var entregado=sendPoint(login((String)domicilio.get("rider")),"POST","/api/rider/pedidos/"+homeId+"/entregar",
                Map.of("operacion",UUID.randomUUID(),"version",domicilio.get("version"),"codigo",codigo,"confirmado",true),200);
            assertThat(entregado.get("aceptado").asBoolean()).isTrue();
            assertThat(jdbc.queryForObject("SELECT estado FROM lamontana.pedido WHERE codigo_publico=?",String.class,homeId)).isEqualTo("ENTREGADO");
            assertThat(get(clienteDomicilio,detalleDomicilio,200).get("nombreRepartidor").isNull()).isTrue();
            UUID branch=jdbc.queryForObject("SELECT codigo_publico FROM lamontana.sucursal WHERE estado='ACTIVA' ORDER BY id_sucursal LIMIT 1",UUID.class);
            var created=sendPoint(admin,"POST","/api/admin/empleados",new ar.com.lamontana.organizacion.EmpleadoController.NuevoEmpleado("Rider","Ensayo","rider.ensayo@prueba.local",CLAVE,List.of(branch),List.of(),true),201);
            assertThat(get(admin,"/api/operacion/repartidores",200).size()).isEqualTo(3);
            var organization=app.getBean(ar.com.lamontana.organizacion.OrganizacionService.class);UUID code=UUID.fromString(created.get("codigoPublico").asString());
            var employee=organization.empleados().stream().filter(e->e.codigoPublico().equals(code)).findFirst().orElseThrow();assertThat(employee.repartidor()).isTrue();
            sendPoint(admin,"PUT","/api/admin/empleados/"+code,new ar.com.lamontana.organizacion.EmpleadoController.EdicionEmpleado(employee.nombre(),employee.apellido(),employee.correo(),"DESACTIVADO",employee.version(),employee.sucursales(),employee.permisos(),true),200);
            assertThat(get(admin,"/api/operacion/repartidores",200).size()).isEqualTo(2);
        }finally{limpiar(files);}
    }

    @Test void actualizarEscenarioDosConservaElHistorialYAgregaPuntosYRidersUnaSolaVez() throws Exception {
        Path files=Files.createTempDirectory("lamontana-actualizar-puntos-");
        try(var pg=postgres()) {
            ConfigurableApplicationContext app=iniciar(pg,files,"pruebas");
            try {
                var jdbc=app.getBean(JdbcTemplate.class);
                long last=jdbc.queryForObject("SELECT max(id_pedido) FROM lamontana.pedido",Long.class);
                String history=jdbc.queryForObject("SELECT jsonb_agg(to_jsonb(h) ORDER BY h.id_evento)::text FROM lamontana.historial_estado_pedido h",String.class);
                long orders=count(jdbc,"pedido"),payments=count(jdbc,"pago");
                jdbc.update("UPDATE lamontana.entorno_prueba SET version_escenario=2");
                app.close();app=iniciar(pg,files,"pruebas");jdbc=app.getBean(JdbcTemplate.class);
                assertThat(count(jdbc,"pedido")).isEqualTo(orders+6);
                assertThat(count(jdbc,"pago")).isEqualTo(payments);
                assertThat(jdbc.queryForObject("SELECT jsonb_agg(to_jsonb(h) ORDER BY h.id_evento)::text FROM lamontana.historial_estado_pedido h WHERE h.id_pedido<=?",String.class,last)).isEqualTo(history);
                assertThat(count(jdbc,"cuenta_punto")).isEqualTo(2);
                assertThat(count(jdbc,"usuario")).isEqualTo(11);
                app.close();app=iniciar(pg,files,"pruebas");jdbc=app.getBean(JdbcTemplate.class);
                assertThat(count(jdbc,"pedido")).isEqualTo(orders+6);
                assertThat(count(jdbc,"pago")).isEqualTo(payments);
                assertThat(jdbc.queryForObject("SELECT version_escenario FROM lamontana.entorno_prueba",Integer.class)).isEqualTo(6);
                assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.cuenta_repartidor WHERE activa",Long.class)).isEqualTo(2L);assertThat(count(jdbc,"recorrido_reparto")).isPositive();
            }finally{app.close();}
        }finally{limpiar(files);}
    }

    @Test void elPerfilNormalNoPrecargaDatos() throws Exception {
        Path files=Files.createTempDirectory("lamontana-sin-escenario-");
        try(var pg=postgres();var app=iniciar(pg,files,"normal")) {
            var jdbc=app.getBean(JdbcTemplate.class);
            assertThat(count(jdbc,"usuario")).isZero();assertThat(count(jdbc,"pedido")).isZero();
            assertThat(jdbc.queryForObject("SELECT to_regclass('lamontana.entorno_prueba') IS NULL",Boolean.class)).isTrue();
        } finally {limpiar(files);}
    }

    @Test void laBaseAnteriorSeConservaYRequiereReinicioExplicito() throws Exception {
        Path files=Files.createTempDirectory("lamontana-escenario-anterior-");
        try(var pg=postgres()) {
            try(var app=iniciar(pg,files,"normal")) {
                var jdbc=app.getBean(JdbcTemplate.class);
                jdbc.execute("CREATE TABLE lamontana.entorno_prueba(unica boolean PRIMARY KEY,cargado_en timestamptz DEFAULT now())");
                jdbc.update("INSERT INTO lamontana.entorno_prueba(unica) VALUES(true)");
            }
            assertThatThrownBy(()->{try(var ignored=iniciar(pg,files,"pruebas")) {}}).hasStackTraceContaining("reiniciar-datos.sh");
            try(var app=iniciar(pg,files,"normal")) {
                var jdbc=app.getBean(JdbcTemplate.class);
                assertThat(count(jdbc,"entorno_prueba")).isEqualTo(1);assertThat(count(jdbc,"usuario")).isZero();
            }
        } finally {limpiar(files);}
    }

    private void comprobarCatalogo(ConfigurableApplicationContext app) {
        var estado=app.getBean(CatalogoService.class).estado();
        assertThat(estado.formatos()).hasSize(7);assertThat(estado.papelesHabilitados()).hasSize(27);
        assertThat(estado.papeles().stream().map(p->p.gramaje().intValue())).containsExactlyInAnyOrder(75,80,90,130,170,250);
        assertThat(estado.actual().tarifas()).hasSize(54);
        var servicio=estado.servicios().stream().filter(s->s.codigo().equals("IMPRESION")).findFirst().orElseThrow().codigoPublico();
        for(var tarifa:estado.actual().tarifas()) {
            assertThat(tarifa.nombre()).isNotBlank();assertThat(tarifa.grupo()).isNotNull();assertThat(tarifa.modoDobleFaz()).isNotNull();
            for(boolean duplex:new boolean[]{false,true}) {
                var item=new EvaluadorPrecioItem.Item(servicio,tarifa.formato(),tarifa.papel(),tarifa.color(),5,2,duplex,List.of());
                assertThat(new BigDecimal(app.getBean(EvaluadorPrecioItem.class).calcular(estado,item).subtotal())).isPositive();
            }
        }
        var opciones=app.getBean(CotizacionService.class).opciones("cliente1@prueba.local");
        assertThat(opciones.disponible()).isTrue();assertThat(opciones.formatos()).hasSize(7);assertThat(opciones.papeles()).hasSize(6);
        assertThat(opciones.modalidades()).hasSize(3);assertThat(opciones.puntos()).hasSize(2);
        var activa=app.getBean(OfertaOperativaService.class).leer().configuracion();
        var revision=app.getBean(RevisionConfiguracionService.class).revisarPreparacion(activa.codigoPublico(),ADMIN);
        assertThat(revision.bloqueos()).describedAs(revision.hallazgos().toString()).isZero();
    }

    private void comprobarConfiguraciones(ConfigurableApplicationContext app) {
        var service=app.getBean(HistorialConfiguracionService.class);
        var listado=service.listar("","TODOS","ANTIGUAS",0,ADMIN);
        assertThat(listado.versiones().total()).isEqualTo(4);
        for(var fila:listado.versiones().elementos()) {
            var detalle=service.detalle(fila.codigo(),ADMIN);assertThat(detalle.modulos()).hasSize(5);
            assertThat(detalle.revisionComercial()).isNotNull();assertThat(detalle.activador()).isNotNull();
            assertThat(service.auditoria(fila.codigo(),0,ADMIN).total()).isGreaterThanOrEqualTo(6);
            if(fila.numero()>1)assertThat(detalle.predecesora()).isNotNull();
        }
        for(int i=1;i<4;i++)assertThat(service.comparar(listado.versiones().elementos().get(i-1).codigo(),listado.versiones().elementos().get(i).codigo(),ADMIN).modificadas()).isGreaterThanOrEqualTo(3);
    }

    private void comprobarPedidosYCaja(ConfigurableApplicationContext app) throws Exception {
        var jdbc=app.getBean(JdbcTemplate.class);var pedidos=app.getBean(PedidoService.class);
        var pagos=app.getBean(PagoService.class);var produccion=app.getBean(ProduccionService.class);var entregas=app.getBean(EntregaService.class);
        assertThat(pedidos.listarGlobal(0,null,ADMIN).total()).isEqualTo(count(jdbc,"pedido"));
        for(String estado:jdbc.queryForList("SELECT DISTINCT estado FROM lamontana.pedido",String.class))assertThat(pedidos.listarGlobal(0,estado,ADMIN).total()).isPositive();
        for(UUID id:jdbc.queryForList("SELECT codigo_publico FROM lamontana.pedido ORDER BY id_pedido",UUID.class)) {
            var p=pedidos.detalle(id,ADMIN,true);assertThat(p.historial()).isNotEmpty();assertThat(p.archivos()).hasSize(p.oferta().items().size());
            var caja=pagos.vista(p.cotizacion(),ADMIN,true);assertThat(new BigDecimal(caja.pendiente())).isNotNegative();
            produccion.consultar(id,ADMIN);entregas.consultar(id,ADMIN,true);app.getBean(CorreccionPedidoService.class).consultar(id,ADMIN,true);
            if(p.estado().equals("CERRADO")) {
                assertThat(new BigDecimal(caja.aplicado())).isEqualByComparingTo(p.oferta().total());
                assertThat(entregas.consultar(id,ADMIN,true).cierre()).isNotNull();
                for(var pdf:p.archivos())assertThat(app.getBean(ArchivosPrivados.class).original(pdf.archivo(),pdf.sha256(),pdf.bytes())).exists();
            }
        }
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT date_trunc('month',fecha)) FROM lamontana.evento_financiero",Integer.class)).isGreaterThanOrEqualTo(6);
        assertThat(count(jdbc,"reembolso")).isGreaterThan(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM (SELECT id_cotizacion FROM lamontana.pago GROUP BY id_cotizacion HAVING count(*)>1) p",Integer.class)).isGreaterThan(10);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.cotizacion c WHERE jsonb_array_length(c.oferta->'items')<>(SELECT count(*) FROM lamontana.cotizacion_item i WHERE i.id_cotizacion=c.id_cotizacion)",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM (SELECT fecha,lag(fecha) OVER (PARTITION BY id_pedido ORDER BY id_evento) anterior FROM lamontana.historial_estado_pedido) h WHERE fecha<anterior",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.pago_disponible WHERE disponible<0 OR aplicado<0 OR devuelto<0",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT sum(importe-aplicado-devuelto-disponible) FROM lamontana.pago_disponible",BigDecimal.class)).isEqualByComparingTo(BigDecimal.ZERO);
        for(UUID sucursal:jdbc.queryForList("SELECT codigo_publico FROM lamontana.sucursal",UUID.class))assertThat(pagos.bandeja(sucursal,0,"caja@prueba.local").total()).isPositive();
    }

    private void comprobarHttp(ConfigurableApplicationContext app) throws Exception {
        var admin=login(ADMIN);var catalogo=get(admin,"/api/admin/catalogo",200);
        assertThat(catalogo.get("papelesHabilitados").size()).isEqualTo(27);assertThat(catalogo.get("actual").get("tarifas").size()).isEqualTo(54);
        assertThat(get(admin,"/api/admin/configuracion/historial",200).get("versiones").get("total").asInt()).isEqualTo(4);
        var jdbc=app.getBean(JdbcTemplate.class);
        var caja=login("caja@prueba.local");var produccion=login("produccion@prueba.local");
        for(UUID sucursal:jdbc.queryForList("SELECT codigo_publico FROM lamontana.sucursal",UUID.class)) {
            assertThat(get(admin,"/api/operacion/sucursales/"+sucursal+"/pagos",200).get("total").asInt()).isPositive();
            assertThat(get(caja,"/api/operacion/sucursales/"+sucursal+"/pagos",200).get("total").asInt()).isPositive();
            get(produccion,"/api/operacion/sucursales/"+sucursal+"/pedidos",200);
        }
        for(int i=1;i<=4;i++) {
            var cliente=login("cliente"+i+"@prueba.local");var lista=get(cliente,"/api/cliente/pedidos",200);
            assertThat(lista.get("total").asInt()).isGreaterThan(20);
            var opciones=get(cliente,"/api/cliente/cotizaciones/opciones",200);assertThat(opciones.get("disponible").asBoolean()).isTrue();
            assertThat(opciones.get("papeles").get(0).get("gramaje").asInt()).isPositive();
            for(var pedido:lista.get("elementos"))get(cliente,"/api/cliente/pedidos/"+pedido.get("codigoPublico").asString(),200);
            var historicos=get(cliente,"/api/cliente/pedidos?estado=CERRADO",200);
            assertThat(historicos.get("total").asInt()).isPositive();
            var p=get(cliente,"/api/cliente/pedidos/"+historicos.get("elementos").get(0).get("codigoPublico").asString(),200);
            String base="/api/cliente/cotizaciones/"+p.get("cotizacion").asString()+"/archivos/"+p.get("archivos").get(0).get("archivo").asString();
            var pdf=cliente.send(HttpRequest.newBuilder(uri(base+"/original")).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
            assertThat(pdf.statusCode()).isEqualTo(200);assertThat(new String(Arrays.copyOf(pdf.body(),5),java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
            var preview=cliente.send(HttpRequest.newBuilder(uri(base+"/paginas/1")).GET().build(),HttpResponse.BodyHandlers.ofByteArray());assertThat(preview.statusCode()).isEqualTo(200);
            get(cliente,"/api/admin/pedidos",403);
            UUID ajeno=jdbc.queryForObject("SELECT p.codigo_publico FROM lamontana.pedido p JOIN lamontana.usuario u ON u.id_usuario=p.id_usuario_creador WHERE u.correo<>? LIMIT 1",UUID.class,"cliente"+i+"@prueba.local");
            get(cliente,"/api/cliente/pedidos/"+ajeno,404);
        }
    }

    private void comprobarContinuacion(ConfigurableApplicationContext app) {
        var jdbc=app.getBean(JdbcTemplate.class);var pedidos=app.getBean(PedidoService.class);var revision=app.getBean(RevisionPedidoService.class);
        UUID id=jdbc.queryForObject("SELECT codigo_publico FROM lamontana.pedido WHERE estado='APROBADO' ORDER BY id_pedido DESC LIMIT 1",UUID.class);
        var p=pedidos.detalle(id,ADMIN,true);var produccion=app.getBean(ProduccionService.class);var vista=produccion.consultar(id,ADMIN);
        var item=vista.items().get(0);assertThat(item.puedeIniciar()).isTrue();
        var iniciada=produccion.iniciar(id,new ar.com.lamontana.produccion.ProduccionController.Inicio(UUID.randomUUID(),p.version(),item.codigoPublico(),item.impresoras().get(0).codigoPublico(),"Continuación real del escenario precargado",true),ADMIN);
        assertThat(iniciada.estado()).isEqualTo("EN_PRODUCCION");
        UUID pendiente=jdbc.queryForObject("SELECT codigo_publico FROM lamontana.pedido WHERE estado='PENDIENTE_REVISION' ORDER BY id_pedido DESC LIMIT 1",UUID.class);
        var pp=pedidos.detalle(pendiente,ADMIN,true);
        var revisada=revision.decidir(pendiente,new RevisionPedidoController.Decision(UUID.randomUUID(),pp.version(),RevisionPedidoController.Accion.REVISAR,true,"PDF de prueba comprobado",null),ADMIN);
        assertThat(revisada.version()).isGreaterThan(pp.version());
    }

    private EmbeddedPostgres postgres() throws Exception {return EmbeddedPostgres.builder().setServerConfig("unix_socket_directories", "").start();}
    private ConfigurableApplicationContext iniciar(EmbeddedPostgres pg,Path files,String perfil) {return iniciar(pg,files,perfil,false);}
    private ConfigurableApplicationContext iniciar(EmbeddedPostgres pg,Path files,String perfil,boolean finanzas) {
        return iniciar(pg,files,perfil,finanzas,3310);
    }
    private ConfigurableApplicationContext iniciar(EmbeddedPostgres pg,Path files,String perfil,boolean finanzas,int antivirusPort) {
        var app=new SpringApplicationBuilder(LaMontanaApplication.class).run("--server.port=0","--lamontana.pruebas.finanzas="+finanzas,"--spring.profiles.active="+perfil,"--spring.datasource.url="+pg.getJdbcUrl("postgres","postgres"),"--spring.datasource.username=postgres","--spring.datasource.password=","--lamontana.archivos.directorio="+files,"--lamontana.pruebas.clave="+CLAVE,"--lamontana.archivos.antivirus.port="+antivirusPort);
        port=Integer.parseInt(app.getEnvironment().getProperty("local.server.port"));return app;
    }
    private long count(JdbcTemplate jdbc,String tabla){return jdbc.queryForObject("SELECT count(*) FROM lamontana."+tabla,Long.class);}
    private URI uri(String path){return URI.create("http://127.0.0.1:"+port+path);}
    private JsonNode get(HttpClient c,String path,int status) throws Exception {
        var r=c.send(HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(20)).GET().build(),HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).withFailMessage("%s: esperado %s, recibido %s: %s",path,status,r.statusCode(),r.body()).isEqualTo(status);
        return r.body().isBlank()?JSON.nullNode():JSON.readTree(r.body());
    }
    private JsonNode sendPoint(HttpClient c,String method,String path,Object body,int expected)throws Exception{
        var token=get(c,"/api/auth/csrf",200).get("token").asString();var response=c.send(HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(20)).header("Content-Type","application/json").header("X-CSRF-TOKEN",token).method(method,HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());assertThat(response.statusCode()).withFailMessage("%s: esperado %s, recibido %s: %s",path,expected,response.statusCode(),response.body()).isEqualTo(expected);return response.body().isBlank()?JSON.nullNode():JSON.readTree(response.body());
    }
    private HttpClient login(String correo) throws Exception {
        var c=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();var token=get(c,"/api/auth/csrf",200).get("token").asString();
        var r=c.send(HttpRequest.newBuilder(uri("/api/auth/login")).header("Content-Type","application/x-www-form-urlencoded").header("X-CSRF-TOKEN",token).POST(HttpRequest.BodyPublishers.ofString("username="+URLEncoder.encode(correo,java.nio.charset.StandardCharsets.UTF_8)+"&password="+URLEncoder.encode(CLAVE,java.nio.charset.StandardCharsets.UTF_8))).build(),HttpResponse.BodyHandlers.ofString());assertThat(r.statusCode()).isEqualTo(200);return c;
    }
    private void limpiar(Path files) throws Exception {try(var paths=Files.walk(files)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
}
