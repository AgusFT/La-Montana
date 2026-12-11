package ar.com.lamontana.pagos;

import ar.com.lamontana.organizacion.OrganizacionService;
import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@Service
class MercadoPagoService {
    private final JdbcTemplate db;
    private final PagoService pagos;
    private final OrganizacionService org;
    private final MercadoPagoApi api;
    private final TransactionTemplate tx;
    private final String origen;
    MercadoPagoService(JdbcTemplate db,PagoService pagos,OrganizacionService org,MercadoPagoApi api,
                       TransactionTemplate tx,@Value("${LM_PUBLIC_ORIGIN:}") String origen){
        this.db=db;this.pagos=pagos;this.org=org;this.api=api;this.tx=tx;
        this.origen=origenValido(origen)?origen:"";
    }
    static boolean origenValido(String origen){
        if(origen==null||!origen.matches("https://(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}"))return false;
        return !origen.matches(".*\\.(local|localhost|internal|invalid|test|lan|home|example)$");
    }
    private static void exigir(boolean ok,String mensaje){if(!ok)throw new ResponseStatusException(HttpStatus.CONFLICT,mensaje);}
    private void publico(){exigir(!origen.isEmpty(),"Configurá el origen HTTPS público en el servidor.");}
    private record Cuenta(UUID id,String vendedor,boolean produccion,String origen,byte[] token,byte[] firma,boolean activa,boolean aviso){}
    private Cuenta leerCuenta(ResultSet rs,int n)throws SQLException{
        return new Cuenta(rs.getObject("id",UUID.class),rs.getString("vendedor"),rs.getBoolean("produccion"),rs.getString("origen"),
            rs.getBytes("token"),rs.getBytes("firma"),rs.getBoolean("activa"),rs.getTimestamp("aviso")!=null);
    }
    private Cuenta cuenta(UUID id){
        return db.query("SELECT * FROM lamontana.mp_cuenta WHERE id=?",this::leerCuenta,id).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
    private Cuenta actual(){return db.query("SELECT * FROM lamontana.mp_cuenta WHERE actual",this::leerCuenta).stream().findFirst().orElse(null);}
    private String token(Cuenta c){return api.abrir(c.token(),c.id()+":token");}
    private boolean credencialesLegibles(Cuenta cuenta){
        try{
            token(cuenta);
            api.abrir(cuenta.firma(),cuenta.id()+":firma");
            return true;
        }catch(ResponseStatusException e){
            if(e.getStatusCode()!=HttpStatus.SERVICE_UNAVAILABLE)throw e;
            return false;
        }
    }
    @Value("${LM_MP_RESTORE_FILE:}")
    private String archivoRestauracion="";
    @EventListener(ApplicationStartedEvent.class)
    void comprobarClaveInstalada(){
        tx.executeWithoutResult(s->{
            pagos.bloquear();
            if(!archivoRestauracion.isEmpty() && java.nio.file.Files.exists(java.nio.file.Path.of(archivoRestauracion))){
                String marca;
                try{marca=java.nio.file.Files.readString(java.nio.file.Path.of(archivoRestauracion)).strip();}
                catch(java.io.IOException e){throw new IllegalStateException("No se pudo verificar la restauración de pagos.",e);}
                if(db.update("""
                    INSERT INTO lamontana.mp_restauracion(id,desde,hasta) SELECT ?,
                    greatest((SELECT max(fecha) FROM lamontana.evento_financiero),(SELECT max(creada) FROM lamontana.mp_cuenta),
                        (SELECT max(creada) FROM lamontana.mp_orden),now()-interval '5 years'+interval '1 day')-interval '5 minutes',now()
                    ON CONFLICT DO NOTHING
                    """,UUID.fromString(marca))==1){
                    db.update("UPDATE lamontana.mp_orden SET restaurada=true WHERE transaccion IS NULL AND estado IN ('CREANDO','PENDIENTE','EN_REVISION')");
                    db.update("UPDATE lamontana.mp_orden SET consultada=NULL WHERE pago IS NOT NULL");
                    db.update("UPDATE lamontana.mp_cuenta SET activa=false,aviso=NULL WHERE actual");
                    db.update("UPDATE lamontana.mp_devolucion SET estado='EN_REVISION',restaurada=true WHERE estado IN ('RESERVADA','ENVIANDO','EN_REVISION','FECHA_PENDIENTE')");
                }
            }
            prepararBusquedas();
            var c=actual();
            if(c!=null&&!credencialesLegibles(c))
                db.update("UPDATE lamontana.mp_cuenta SET activa=false,aviso=NULL WHERE id=?",c.id());
        });
    }
    record Estado(boolean publico,String vendedor,boolean produccion,boolean aviso,boolean activa,String webhook,UUID cuenta,boolean requiereVinculacion){}
    Estado estado(String correo){
        org.exigirAdministrador(correo,true);Cuenta c=actual();
        boolean coincide=c!=null&&c.origen().equals(origen)&&!origen.isEmpty();
        boolean recuperar=c!=null&&!credencialesLegibles(c);
        return new Estado(!origen.isEmpty(),c==null?null:c.vendedor(),c!=null&&c.produccion(),coincide&&!recuperar&&c.aviso(),
            coincide&&!recuperar&&c.activa(),coincide&&!recuperar?origen+"/api/mercado-pago/avisos/"+c.id():null,c==null?null:c.id(),recuperar);
    }
    Estado vincular(String correo,String token,String firma,boolean produccion){
        org.exigirAdministrador(correo,true);publico();
        exigir(token!=null&&token.matches("[A-Za-z0-9_-]{12,512}")&&firma!=null&&firma.matches("[!-~]{16,256}"),"Revisá el Access Token y la clave de firma.");
        JsonNode me=api.consultar(token,"/users/me");
        String vendedor=me.path("id").asString("");
        boolean prueba=token.startsWith("TEST-")||me.path("tags").valueStream().anyMatch(t->"test_user".equals(t.asString("")));
        exigir(vendedor.matches("[0-9]{1,20}")&&"MLA".equals(me.path("site_id").asString("")),"Se requiere una cuenta argentina verificada por Mercado Pago.");
        exigir(produccion!=prueba,"La cuenta o sus credenciales pertenecen a otro entorno.");
        tx.executeWithoutResult(status->{
            pagos.bloquear();org.exigirAdministrador(correo,true);
            // Conservar los vínculos y las firmas históricas; un token rotado del mismo receptor sirve para consultar sus órdenes.
            for(Cuenta vieja:db.query("SELECT * FROM lamontana.mp_cuenta WHERE vendedor=? AND produccion=?",this::leerCuenta,vendedor,produccion)){
                db.update("UPDATE lamontana.mp_cuenta SET token=? WHERE id=?",api.sellar(token,vieja.id()+":token"),vieja.id());
            }
            UUID id=UUID.randomUUID();
            db.update("UPDATE lamontana.mp_cuenta SET actual=false,activa=false WHERE actual");
            db.update("INSERT INTO lamontana.mp_cuenta(id,vendedor,produccion,origen,token,firma) VALUES (?,?,?,?,?,?)",
                id,vendedor,produccion,origen,api.sellar(token,id+":token"),api.sellar(firma,id+":firma"));
            prepararBusquedas();
        });
        return estado(correo);
    }
    Estado cambiar(String correo,UUID id,boolean activar){
        org.exigirAdministrador(correo,true);
        tx.executeWithoutResult(s->{
            pagos.bloquear();
            if(activar){
                publico();
                exigir(credencialesLegibles(cuenta(id)),"Volvé a vincular la cuenta para usar la clave de esta instalación.");
            }
            int filas=activar?db.update("UPDATE lamontana.mp_cuenta SET activa=true WHERE actual AND id=? AND aviso IS NOT NULL AND origen=?",id,origen)
                :db.update("UPDATE lamontana.mp_cuenta SET actual=false,activa=false WHERE actual AND id=?",id);
            exigir(filas==1,"Revisá la cuenta y enviá primero una notificación firmada al origen configurado.");
        });
        return estado(correo);
    }
    private record Orden(UUID id,UUID cuenta,UUID cotizacion,String concepto,BigDecimal importe,String correo,String retorno,
        String remota,String checkout,String transaccion,UUID pago,String estado,Instant creada){}
    private Orden leerOrden(ResultSet rs,int n)throws SQLException{
        return new Orden(rs.getObject("id",UUID.class),rs.getObject("cuenta",UUID.class),rs.getObject("cotizacion",UUID.class),
            rs.getString("concepto"),rs.getBigDecimal("importe"),rs.getString("correo"),rs.getString("retorno"),rs.getString("remota"),
            rs.getString("checkout"),rs.getString("transaccion"),rs.getObject("pago",UUID.class),rs.getString("estado"),rs.getTimestamp("creada").toInstant());
    }
    private Orden orden(UUID id){return db.queryForObject("SELECT * FROM lamontana.mp_orden WHERE id=?",this::leerOrden,id);}
    record Resultado(String estado,String checkout,UUID anterior){
        Resultado(String estado,String checkout){this(estado,checkout,null);}
    }
    private record IntentoCheckout(Orden orden,boolean cambiar){}
    Resultado checkout(UUID quote,UUID operacion,String concepto,String correo){
        return checkout(quote,operacion,concepto,correo,null);
    }
    Resultado checkout(UUID quote,UUID operacion,String concepto,String correo,UUID cancelar){
        return checkout(quote,operacion,concepto,correo,cancelar,null);
    }
    Resultado checkout(UUID quote,UUID operacion,String concepto,String correo,UUID cancelar,String parcial){
        publico();
        if(cancelar!=null){
            pagos.autorizarIntento(quote,correo,false);
            return cancelarIdentificada(quote,cancelar);
        }
        IntentoCheckout intento=tx.execute(s->{
            pagos.bloquear();pagos.autorizarIntento(quote,correo,false);
            Cuenta c=actual();
            exigir(c!=null&&c.activa()&&c.origen().equals(origen),"El cobro online está desactivado.");
            BigDecimal elegido=null;
            if("PARCIAL".equals(concepto)){
                exigir(parcial!=null && parcial.matches("[0-9]{1,15}(\\.[0-9]{1,2})?"),"Ingresá el importe parcial en pesos.");
                elegido=new BigDecimal(parcial).setScale(2);
                exigir(elegido.signum()>0,"El importe parcial debe ser positivo.");
            }
            var repetida=db.query("SELECT * FROM lamontana.mp_orden WHERE id=?",this::leerOrden,operacion);
            if(!repetida.isEmpty()){
                var o=repetida.get(0);var original=cuenta(o.cuenta());
                exigir(o.cotizacion().equals(quote)&&o.concepto().equals(concepto)&&original.produccion()==c.produccion()
                    && original.vendedor().equals(c.vendedor())&&origen.equals(original.origen())
                    && (elegido==null||elegido.compareTo(o.importe())==0),"El intento pertenece a otro pago o entorno. Actualizá los pagos.");
                if(!Set.of("CREANDO","PENDIENTE","EN_REVISION").contains(o.estado()))return new IntentoCheckout(o,false);
            }
            BigDecimal tope=pagos.importeCheckout(quote,correo,concepto),importe=elegido==null?tope:elegido;
            exigir(importe.compareTo(tope)<=0,"El importe parcial supera el saldo permitido.");
            exigir(importe.toPlainString().length()<=18,"El importe supera el límite de Mercado Pago.");
            if(!repetida.isEmpty())return new IntentoCheckout(repetida.get(0),importe.compareTo(repetida.get(0).importe())!=0);
            var previas=db.query("""
                SELECT o.* FROM lamontana.mp_orden o JOIN lamontana.mp_cuenta c ON c.id=o.cuenta
                WHERE o.cotizacion=? AND c.produccion=? AND o.transaccion IS NULL AND o.estado IN ('CREANDO','PENDIENTE','EN_REVISION')
                ORDER BY o.creada,o.id LIMIT 2
                """,this::leerOrden,quote,c.produccion());
            if(!previas.isEmpty()){
                var o=previas.get(0);var original=cuenta(o.cuenta());
                boolean cambio=previas.size()>1||!c.vendedor().equals(original.vendedor())||!origen.equals(original.origen())
                    ||!concepto.equals(o.concepto())||importe.compareTo(o.importe())!=0;
                return new IntentoCheckout(o,cambio);
            }
            if(c.produccion()){
                var faltante=db.queryForObject("SELECT coalesce(sum(importe),0) FROM lamontana.mp_reserva_cobro WHERE cotizacion=?",BigDecimal.class,quote);
                exigir(importe.add(faltante).compareTo(pagos.importeCheckout(quote,correo,"SALDO"))<=0,
                    "Hay un cobro en revisión que compromete este saldo.");
            }
            db.update("INSERT INTO lamontana.mp_orden(id,cuenta,cotizacion,concepto,importe,correo,retorno) VALUES (?,?,?,?,?,?,?)",
                operacion,c.id(),quote,concepto,importe,correo,origen+"/cliente/cotizaciones/"+quote);
            return new IntentoCheckout(orden(operacion),false);
        });
        Orden pedido=intento.orden();
        if(Set.of("CREANDO","PENDIENTE","EN_REVISION").contains(pedido.estado())){
            if(intento.cambiar())return new Resultado("CAMBIO_REQUERIDO",null,pedido.id());
        }
        if(pedido.remota()==null && Set.of("CREANDO","EN_REVISION").contains(pedido.estado()))crearOrden(pedido);
        else if("CREANDO".equals(pedido.estado())||("PENDIENTE".equals(pedido.estado())&&(pedido.checkout()==null||!cuenta(pedido.cuenta()).activa())))actualizar(pedido);
        var o=orden(pedido.id());
        if(o.remota()!=null && o.checkout()==null && Set.of("CREANDO","PENDIENTE","EN_REVISION").contains(o.estado()))return new Resultado("CAMBIO_REQUERIDO",null,o.id());
        return new Resultado(o.estado(),"PENDIENTE".equals(o.estado())?o.checkout():null);
    }
    Resultado cancelarEnCaja(UUID quote,UUID operacion,String correo){
        pagos.autorizarIntento(quote,correo,true);
        if(org.contexto(correo).permisos().stream().noneMatch(p->Set.of("REGISTRAR_COBRO","ACREDITAR_PAGO").contains(p)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return cancelarIdentificada(quote,operacion);
    }
    private Resultado cancelarIdentificada(UUID quote,UUID operacion){
        var ordenes=db.query("SELECT * FROM lamontana.mp_orden WHERE id=? AND cotizacion=?",this::leerOrden,operacion,quote);
        exigir(ordenes.size()==1,"El intento no corresponde a este pedido.");
        return cancelarCheckout(ordenes.get(0));
    }
    private Resultado cancelarCheckout(Orden o){
        var c=cuenta(o.cuenta());
        var info=o.remota()==null?buscarOrden(o,c):api.consultar(token(c),"/v1/orders/"+o.remota());
        exigir(info!=null,"El proveedor todavía no confirmó el intento anterior. Volvé a consultar.");
        conciliar(o,c,info);
        if(Set.of("created","action_required").contains(info.path("status").asString(""))){
            String ruta="/v1/orders/"+info.path("id").asString();
            UUID clave=UUID.nameUUIDFromBytes(("cancelar:"+o.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            try{api.enviar(token(c),ruta+"/cancel",clave,null);}
            catch(MercadoPagoApi.ErrorProveedor error){if(error.codigo!=409)throw error;}
            conciliar(o,c,api.consultar(token(c),ruta));
        }
        return new Resultado(orden(o.id()).estado(),null);
    }
    private void crearOrden(Orden o){
        var configurada=cuenta(o.cuenta());
        if(db.queryForObject("SELECT restaurada FROM lamontana.mp_orden WHERE id=?",Boolean.class,o.id())||!configurada.activa()||!origen.equals(configurada.origen())||o.creada().isBefore(Instant.now().minus(Duration.ofHours(12)))){
            var encontrada=buscarOrden(o,configurada);
            if(encontrada!=null)conciliar(o,configurada,encontrada);
            else if(o.creada().isBefore(Instant.now().minus(Duration.ofHours(13))))
                db.update("UPDATE lamontana.mp_orden SET estado='SIN_ORDEN',revision='El proveedor no encontró la referencia de creación.' WHERE id=? AND remota IS NULL",o.id());
            return;
        }
        var c=configurada;String importe=o.importe().toPlainString();
        var body=Map.of("type","online","processing_mode","manual","total_amount",importe,"external_reference",o.id().toString(),
            "payer",Map.of("email",o.correo()),"items",List.of(Map.of("external_code",o.cotizacion().toString(),"title","Impresión · "+o.concepto(),"unit_price",importe,"quantity",1)),
            "config",Map.of("online",Map.of("success_url",o.retorno(),"failure_url",o.retorno(),"pending_url",o.retorno(),"auto_return","all")));
        JsonNode info;
        try {info=api.enviar(token(c),"/v1/orders",o.id(),body);}
        catch(MercadoPagoApi.ErrorProveedor error){
            if(error.codigo!=409)throw error;
            info=buscarOrden(o,c);
            if(info==null)throw error;
        }
        conciliar(o,c,info);
    }
    private JsonNode buscarOrden(Orden o,Cuenta c){
        Instant desde=o.creada().minus(Duration.ofMinutes(5)).truncatedTo(ChronoUnit.SECONDS);
        Instant limite=o.creada().plus(Duration.ofHours(13));
        Instant ahora=Instant.now();
        Instant hasta=(ahora.isBefore(limite)?ahora:limite).truncatedTo(ChronoUnit.SECONDS);
        var resultados=api.consultar(token(c),"/v1/orders?external_reference="+o.id()+"&begin_date="+desde+"&end_date="+hasta).path("data");
        exigir(resultados.isArray()&&resultados.size()<=1,"El proveedor no pudo identificar una única orden para esta referencia.");
        if(resultados.isEmpty())return null;
        String id=resultados.path(0).path("id").asString("");
        exigir(MercadoPagoApi.recurso(id),"La referencia remota de la orden es inválida.");
        return api.consultar(token(c),"/v1/orders/"+id);
    }
    private static void verificar(Orden o,Cuenta c,JsonNode info){
        String id=info.path("id").asString("");
        exigir(MercadoPagoApi.recurso(id)&&id.startsWith("ORD")&&id.startsWith("ORDTST")!=c.produccion()
            &&(o.remota()==null||id.equals(o.remota()))&&c.vendedor().equals(info.path("user_id").asString(""))
            &&o.id().toString().equals(info.path("external_reference").asString(""))&&"ARS".equals(info.path("currency").asString(""))
            &&"online".equals(info.path("type").asString(""))&&o.importe().compareTo(MercadoPagoApi.dinero(info,"total_amount"))==0,
            "La orden recibida requiere revisar entorno, comercio, referencia, moneda e importe.");
    }
    void aviso(UUID cuenta,String id,String request,String firma,JsonNode aviso){
        publico();Cuenta c=cuenta(cuenta);
        if(!origen.equals(c.origen())||!MercadoPagoApi.firmaValida(api.abrir(c.firma(),c.id()+":firma"),id,request,firma,Instant.now()))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        // La firma autentica ID y entrega. El cuerpo nunca decide un asiento ni identifica un pago por sí solo.
        db.update("UPDATE lamontana.mp_cuenta SET aviso=now() WHERE id=?",cuenta);
        String tipo=aviso.path("type").asString("");
        if(!"order".equals(tipo)){
            if(Set.of("chargebacks","topic_chargebacks").contains(tipo))contracargo(c,id);
            return;
        }
        id=id.toUpperCase(Locale.ROOT);
        if(!id.startsWith("ORD")||aviso.path("live_mode").asBoolean(!c.produccion())!=c.produccion())return;
        // El simulador y otras ventas del comercio también entregan eventos firmados sin orden local.
        if(!db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM lamontana.mp_orden o JOIN lamontana.mp_cuenta c ON c.id=o.cuenta
              WHERE c.vendedor=? AND c.produccion=? AND (o.remota=? OR o.remota IS NULL AND o.estado IN ('CREANDO','EN_REVISION')))
            """,Boolean.class,c.vendedor(),c.produccion(),id) && !db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM lamontana.mp_busqueda_restaurada WHERE cuenta=?)",Boolean.class,c.id()))return;
        JsonNode info=api.consultar(token(c),"/v1/orders/"+id);
        UUID referencia;
        try{referencia=UUID.fromString(info.path("external_reference").asString(""));}
        catch(IllegalArgumentException e){return;}
        if(!db.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.mp_orden WHERE id=?)",Boolean.class,referencia)){
            var creada=fechaProveedor(info,"created_date","date_created");
            if(id.equals(info.path("id").asString("")) && creada!=null && db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM lamontana.mp_busqueda_restaurada b JOIN lamontana.mp_restauracion r ON b.restauracion=r.id
                  WHERE b.cuenta=? AND ? BETWEEN r.desde AND r.hasta)
                """,Boolean.class,c.id(),Timestamp.from(creada)))detectarRecuperada(c,info);
            return;
        }
        var o=orden(referencia);var original=cuenta(o.cuenta());
        if(!id.equals(info.path("id").asString(""))||!original.vendedor().equals(c.vendedor())||original.produccion()!=c.produccion())return;
        conciliar(o,original,info);
    }
    private void contracargo(Cuenta c,String id){
        JsonNode info=api.contracargo(token(c),id,c.vendedor());
        if(!id.equals(info.path("id").asString(""))||info.path("live_mode").isBoolean()&&info.path("live_mode").asBoolean()!=c.produccion())return;
        for(var p:info.path("payments")){
            String ref=p.isObject()?p.path("id").asString(""):p.asString("");
            if(!MercadoPagoApi.recurso(ref))continue;
            if(marcarContracargo(c,id,ref,null,info)>0)continue;
            // El aviso puede preceder a la acreditación local. Consultar la referencia del pago del comercio.
            JsonNode pago=api.consultar(token(c),"/v1/payments/"+ref);
            if(!ref.equals(pago.path("id").asString("")) || !c.vendedor().equals(pago.path("collector_id").asString(""))
                || !pago.path("live_mode").isBoolean() || pago.path("live_mode").asBoolean()!=c.produccion())continue;
            String referencia=pago.path("external_reference").asString("");
            if(referencia.isEmpty()){
                if(db.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM lamontana.mp_orden o JOIN lamontana.mp_cuenta c ON c.id=o.cuenta
                      WHERE c.vendedor=? AND c.produccion=? AND coalesce(o.pago_externo,'')='' AND o.estado IN ('CREANDO','PENDIENTE','ACREDITADA','PRUEBA_APROBADA','EN_REVISION'))
                    """,Boolean.class,c.vendedor(),c.produccion()))
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Falta identificar el pago del contracargo.");
                // La acreditación pudo completarse durante la consulta HTTP.
                marcarContracargo(c,id,ref,null,info);
                continue;
            }
            UUID operacion;
            try{operacion=UUID.fromString(referencia);}catch(IllegalArgumentException ajena){continue;}
            marcarContracargo(c,id,ref,operacion,info);
        }
    }
    private int marcarContracargo(Cuenta cuenta,String id,String ref,UUID operacion,JsonNode info){
        return tx.execute(s->{
            pagos.bloquear();
            var ordenes=db.query("""
                SELECT o.* FROM lamontana.mp_orden o JOIN lamontana.mp_cuenta c ON o.cuenta=c.id
                WHERE c.vendedor=? AND c.produccion=? AND (o.pago_externo=? OR (o.id=? AND coalesce(o.pago_externo,'')=''))
                """,this::leerOrden,cuenta.vendedor(),cuenta.produccion(),ref,operacion);
            var cobertura=info.path("coverage_applied");
            BigDecimal monto=MercadoPagoApi.dinero(info,"amount");
            boolean montoIndividual=info.path("payments").size()==1&&"ARS".equals(info.path("currency").asString(""))&&monto.signum()>0;
            Instant fecha=fechaProveedor(info,"date_last_updated");
            for(var o:ordenes){
                db.update("""
                    INSERT INTO lamontana.mp_contracargo AS anterior(orden,caso,cobertura,importe,fecha) VALUES (?,?,?,?,?)
                    ON CONFLICT (orden,caso) DO UPDATE SET cobertura=coalesce(anterior.cobertura,excluded.cobertura),
                    importe=coalesce(excluded.importe,anterior.importe),fecha=coalesce(excluded.fecha,anterior.fecha)
                    WHERE NOT anterior.asentado AND (anterior.cobertura IS NULL OR anterior.cobertura=excluded.cobertura)
                    """,o.id(),id,cobertura.isBoolean()?cobertura.asBoolean():null,montoIndividual?monto:null,fecha==null?null:Timestamp.from(fecha));
                aplicarContracargos(o,cuenta);
            }
            return ordenes.size();
        });
    }
    private void aplicarContracargos(Orden o,Cuenta cuenta){
        var casos=db.queryForList("SELECT * FROM lamontana.mp_contracargo WHERE orden=? ORDER BY caso",o.id());
        if(casos.isEmpty())return;
        String pendiente=null,mensaje=null;
        for(var caso:casos){
            String id=(String)caso.get("caso");
            Boolean favorable=(Boolean)caso.get("cobertura");
            if(favorable==null){pendiente=id;continue;}
            if(!favorable && !(Boolean)caso.get("asentado")){
                var monto=(BigDecimal)caso.get("importe");
                var fecha=(Timestamp)caso.get("fecha");
                if(cuenta.produccion() && (o.pago()==null||monto==null||fecha==null||
                    !pagos.asentarDevolucionDigital(o.pago(),UUID.randomUUID(),"Contracargo "+id,monto,
                        "Débito por contracargo resuelto en contra de la imprenta.",null,fecha.toInstant(),true))){
                    pendiente=id;continue;
                }
                db.update("UPDATE lamontana.mp_contracargo SET asentado=true WHERE orden=? AND caso=?",o.id(),id);
            }
            mensaje="Contracargo "+id+(favorable?" resuelto a favor de la imprenta.":" resuelto en contra de la imprenta.");
        }
        db.update("UPDATE lamontana.mp_orden SET contracargo=?,revision=? WHERE id=?",pendiente,
            pendiente==null?mensaje:"Contracargo "+pendiente+" pendiente de conciliación.",o.id());
    }
    private void conciliar(Orden original,Cuenta c,JsonNode info){
        verificar(original,c,info);
        tx.executeWithoutResult(s->{
            pagos.bloquear();var o=orden(original.id());verificar(o,c,info);
            String remoto=info.path("id").asString(""),estado=info.path("status").asString(""),detalle=info.path("status_detail").asString("");
            db.update("UPDATE lamontana.mp_orden SET remota=?,consultada=now() WHERE id=?",remoto,o.id());
            if(o.transaccion()==null && Set.of("CREANDO","PENDIENTE","EN_REVISION").contains(o.estado())
                && Set.of("created","action_required").contains(estado) && !info.path("checkout_url").asString("").isEmpty()){
                String enlace=MercadoPagoApi.checkout(info);
                db.update("""
                    UPDATE lamontana.mp_orden SET checkout=?,estado='PENDIENTE',restaurada=false WHERE id=? AND contracargo IS NULL
                      AND NOT EXISTS(SELECT 1 FROM lamontana.mp_orden otra WHERE otra.id<>? AND otra.cotizacion=? AND otra.cuenta=?
                        AND otra.estado IN ('CREANDO','PENDIENTE'))
                    """,enlace,o.id(),o.id(),o.cotizacion(),o.cuenta());
            }
            var disputas=info.path("transactions").path("chargebacks");
            for(var disputa:disputas){
                String caso=disputa.path("case_id").asString("");
                if(caso.matches("[0-9]{1,25}"))
                    db.update("INSERT INTO lamontana.mp_contracargo(orden,caso) VALUES (?,?) ON CONFLICT DO NOTHING",o.id(),caso);
            }
            if(!disputas.isEmpty() || estado.equals("charged_back") || detalle.contains("chargeback")){
                if(db.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.mp_contracargo WHERE orden=?)",Boolean.class,o.id())){
                    aplicarContracargos(o,c);
                }else{
                    db.update("""
                        UPDATE lamontana.mp_orden SET contracargo=coalesce(contracargo,?,remota),
                        revision='Contracargo del proveedor. Revisá este cobro.',
                        estado=CASE WHEN transaccion IS NULL THEN 'EN_REVISION' ELSE estado END WHERE id=?
                        """,disputas.valueStream().map(cb->cb.path("id").asString("")).filter(MercadoPagoApi::recurso).findFirst().orElse(null),o.id());
                }
            }
            List<JsonNode> confirmados=info.path("transactions").path("payments").valueStream()
                .filter(p->Set.of("accredited","refunded","partially_refunded").contains(p.path("status_detail").asString(""))&&
                    Set.of("processed","refunded").contains(p.path("status").asString(""))).toList();
            if(o.transaccion()==null&&!confirmados.isEmpty()){
                var p=confirmados.get(0);String trans=p.path("id").asString("");
                if(confirmados.size()!=1||!MercadoPagoApi.recurso(trans)||MercadoPagoApi.dinero(p,"amount").compareTo(o.importe())!=0||
                    !Set.of("processed","refunded").contains(estado)||!Set.of("accredited","refunded","partially_refunded").contains(detalle)||
                    ("accredited".equals(detalle)&&MercadoPagoApi.dinero(info,"total_paid_amount").compareTo(o.importe())!=0)){
                    revisar(o,"Los importes o las transacciones del proveedor requieren conciliación.");return;
                }
                UUID pago=c.produccion()?UUID.randomUUID():null;
                Instant fecha=Instant.now();
                try{fecha=Instant.parse(info.path("last_updated_date").asString(""));}catch(java.time.format.DateTimeParseException ignored){}
                boolean completo=pago==null||pagos.acreditarDigital(o.cotizacion(),pago,o.importe(),trans,fecha);
                db.update("UPDATE lamontana.mp_orden SET estado=?,transaccion=?,pago=?,pago_externo=?,revision=CASE WHEN contracargo IS NULL THEN ? ELSE revision END WHERE id=?",
                    pago==null?"PRUEBA_APROBADA":"ACREDITADA",trans,pago,p.path("reference").path("id").asString(""),
                    completo?null:"Cobro confirmado con dinero sin aplicar. Revisá el pedido y el excedente.",o.id());
                o=orden(o.id());
            }else if(o.transaccion()==null&&Set.of("expired","canceled","cancelled","failed").contains(estado)){
                db.update("UPDATE lamontana.mp_orden SET estado=? WHERE id=?",estado.toUpperCase(Locale.ROOT),o.id());
            }
            if(o.transaccion()!=null || Set.of("expired","canceled","cancelled","failed").contains(estado))
                db.update("UPDATE lamontana.mp_orden SET restaurada=false WHERE id=?",o.id());
            if(o.transaccion()!=null){
                for(var ref:info.path("transactions").path("refunds"))registrarReembolso(o,ref,null);
                if(db.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.mp_contracargo WHERE orden=? AND cobertura=false AND NOT asentado)",Boolean.class,o.id()))
                    aplicarContracargos(o,c);
            }
        });
    }
    private void liquidacion(Orden o,Cuenta c,JsonNode info){
        if(!c.produccion())return;
        for(var p:info.path("transactions").path("payments")){
            if(!p.path("id").asString("").equals(o.transaccion()))continue;
            String ref=p.path("reference").path("id").asString("");
            if(!ref.matches("[0-9]{1,25}"))ref=p.path("reference_id").asString("");
            String referenciaInformada=p.path("reference_id").asString(p.path("reference").path("id").asString(""));
            if(MercadoPagoApi.recurso(referenciaInformada))
                db.update("UPDATE lamontana.mp_orden SET referencia_liquidacion=? WHERE id=?",referenciaInformada,o.id());
            String aviso="Liquidación pendiente de verificar con Mercado Pago.";
            if(!Set.of("accredited","partially_refunded","refunded").contains(p.path("status_detail").asString("")))continue;
            try{
                if(!ref.matches("[0-9]{1,25}")){
                    var busqueda=api.consultar(token(c),"/v1/payments/search?external_reference="+o.id()+"&limit=2");
                    var candidatos=busqueda.path("results");
                    if(candidatos.size()==1 && busqueda.path("paging").path("total").asInt(-1)==1)
                        ref=candidatos.path(0).path("id").asString("");
                }
                if(!ref.matches("[0-9]{1,25}")){
                    db.update("UPDATE lamontana.mp_orden SET revision=coalesce(revision,?) WHERE id=?",aviso,o.id());continue;
                }
                var pago=api.consultar(token(c),"/v1/payments/"+ref);
                if(!ref.equals(pago.path("id").asString(""))||!c.vendedor().equals(pago.path("collector_id").asString(""))
                    ||!pago.path("live_mode").asBoolean(false)||!"ARS".equals(pago.path("currency_id").asString(""))
                    ||!o.id().toString().equals(pago.path("external_reference").asString(""))
                    ||o.importe().compareTo(MercadoPagoApi.dinero(pago,"transaction_amount"))!=0){
                    db.update("UPDATE lamontana.mp_orden SET revision=coalesce(revision,?) WHERE id=?",aviso,o.id());continue;
                }
                db.update("UPDATE lamontana.mp_orden SET pago_externo=?,revision=CASE WHEN revision=? THEN NULL ELSE revision END WHERE id=?",ref,aviso,o.id());
                for(var reembolso:info.path("transactions").path("refunds")){
                    String referencia=reembolso.path("reference_id").asString("");
                    if(referencia.isEmpty())continue;
                    for(var registrado:pago.path("refunds")){
                        var fecha=fechaProveedor(registrado,"date_created");
                        if(fecha!=null && referencia.equals(registrado.path("id").asString("")) &&
                            ref.equals(registrado.path("payment_id").asString("")) &&
                            MercadoPagoApi.dinero(registrado,"amount").compareTo(MercadoPagoApi.dinero(reembolso,"amount"))==0){
                            tx.executeWithoutResult(s->{pagos.bloquear();registrarReembolso(orden(o.id()),reembolso,fecha);});
                        }
                    }
                }
                var neto=MercadoPagoApi.dinero(pago.path("transaction_details"),"net_received_amount");
                BigDecimal comision=null;
                if(pago.path("fee_details").isArray()){
                    comision=BigDecimal.ZERO;
                    for(var fee:pago.path("fee_details"))if("collector".equals(fee.path("fee_payer").asString(""))){
                        var monto=MercadoPagoApi.dinero(fee,"amount");
                        if(monto.signum()<0){comision=null;break;}
                        comision=comision.add(monto);
                    }
                }
                db.update("UPDATE lamontana.mp_orden SET comision=coalesce(?,comision),neto=coalesce(?,neto) WHERE id=? AND transaccion=?",
                    comision,neto.signum()<0?null:neto,o.id(),p.path("id").asString(""));
            }catch(MercadoPagoApi.ErrorProveedor e){db.update("UPDATE lamontana.mp_orden SET revision=coalesce(revision,?) WHERE id=?",aviso,o.id());}
        }
    }
    private void revisar(Orden o,String motivo){db.update("UPDATE lamontana.mp_orden SET revision=? WHERE id=?",motivo,o.id());}
    record Devolucion(UUID operacion,String importe,String motivo){}
    Resultado devolver(UUID pago,Devolucion in,String correo){
        org.exigirAdministrador(correo,false);publico();
        exigir(in.operacion()!=null&&in.importe()!=null&&in.importe().matches("[0-9]{1,17}(\\.[0-9]{1,2})?")&&in.motivo()!=null&&
            !in.motivo().isBlank()&&in.motivo().length()<=300,"Completá importe y motivo de la devolución.");
        var monto=new BigDecimal(in.importe());exigir(monto.signum()>0,"El importe debe ser positivo.");
        var o=db.query("SELECT * FROM lamontana.mp_orden WHERE pago=?",this::leerOrden,pago).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        exigir(origen.equals(cuenta(o.cuenta()).origen()),"Revisá el origen público de este cobro antes de ordenar su devolución.");
        actualizar(o);
        boolean nueva=tx.execute(s->{
            pagos.bloquear();org.exigirAdministrador(correo,false);
            var previa=db.queryForList("SELECT * FROM lamontana.mp_devolucion WHERE id=?",in.operacion());
            if(!previa.isEmpty()){
                var d=previa.get(0);
                exigir(o.id().equals(d.get("orden"))&&correo.equals(d.get("actor"))&&in.motivo().strip().equals(d.get("motivo"))&&
                    monto.compareTo((BigDecimal)d.get("importe"))==0,"La operación ya se usó con otros datos.");return false;
            }
            exigir(monto.compareTo(pagos.saldoReembolso(pago))<=0,"El importe supera el saldo reembolsable.");
            exigir(!db.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.mp_devolucion WHERE orden=? AND estado IN ('RESERVADA','ENVIANDO','EN_REVISION','FECHA_PENDIENTE'))",Boolean.class,o.id()),"Hay una devolución pendiente de conciliación.");
            db.update("INSERT INTO lamontana.mp_devolucion(id,orden,actor,id_actor,motivo,importe) VALUES (?,?,?,(SELECT id_usuario FROM lamontana.usuario WHERE correo=?),?,?)",in.operacion(),o.id(),correo,correo,in.motivo().strip(),monto);
            return true;
        });
        if(nueva)enviarReembolso(o,in.operacion());
        return new Resultado(db.queryForObject("SELECT estado FROM lamontana.mp_devolucion WHERE id=?",String.class,in.operacion()),null);
    }
    private void enviarReembolso(Orden o,UUID op){
        // La marca ENVIANDO se confirma antes de salir de la base. Un corte jamás libera la reserva.
        var montos=tx.execute(s->{
            pagos.bloquear();
            return db.query("""
                UPDATE lamontana.mp_devolucion d SET estado='ENVIANDO',ultimo_envio=now()
                WHERE d.id=? AND d.remota IS NULL AND NOT d.restaurada AND EXISTS(SELECT 1 FROM lamontana.mp_cuenta original
                    JOIN lamontana.mp_orden orden ON orden.cuenta=original.id WHERE original.origen=? AND orden.id=d.orden) AND (d.estado='RESERVADA' OR d.estado='ENVIANDO' AND d.ultimo_envio<now()-interval '2 minutes' AND d.creada>now()-interval '2 hours')
                AND NOT EXISTS(SELECT 1 FROM lamontana.mp_orden o WHERE o.id=d.orden AND contracargo IS NOT NULL)
                AND NOT EXISTS(SELECT 1 FROM lamontana.mp_devolucion otra WHERE otra.orden=d.orden AND otra.estado IN ('EN_REVISION','FECHA_PENDIENTE'))
                RETURNING d.importe
                """,(r,n)->r.getBigDecimal(1),op,origen);
        });
        if(montos.isEmpty())return;
        var monto=montos.get(0);var c=cuenta(o.cuenta());
        Object body=monto.compareTo(o.importe())==0?Map.of():Map.of("transactions",List.of(Map.of("id",o.transaccion(),"amount",monto.toPlainString())));
        JsonNode res;
        try{res=api.enviar(token(c),"/v1/orders/"+o.remota()+"/refund",op,body);}
        catch(MercadoPagoApi.ErrorProveedor e){
            boolean definitivo=e.codigo==404 && "transaction_not_found".equals(e.causa)
                || e.codigo==400 && Set.of("insufficient_funds","insufficient_balance","not_enough_balance","refund_amount_exceeds",
                    "invalid_path_param","empty_required_header","property_type","property_value","unsupported_properties","json_syntax_error").contains(e.causa)
                || e.codigo==409 && "cannot_refund_order".equals(e.causa);
            if(definitivo){
                // La orden puede haber cambiado fuera de La Montaña mientras se enviaba la devolución.
                actualizar(o);
                tx.executeWithoutResult(s->{
                    pagos.bloquear();
                    int filas=db.update("""
                        UPDATE lamontana.mp_devolucion d SET estado='RECHAZADA' WHERE id=? AND estado='ENVIANDO' AND remota IS NULL
                        AND NOT EXISTS (SELECT 1 FROM lamontana.mp_devolucion otra WHERE otra.orden=d.orden AND otra.estado IN ('EN_REVISION','FECHA_PENDIENTE'))
                        """,op);
                    if(filas>0)db.update("UPDATE lamontana.mp_orden SET revision=? WHERE id=? AND contracargo IS NULL",
                        "Devolución "+op+" rechazada por Mercado Pago ("+e.causa+").",o.id());
                });
            }
            return;
        }
        if(!o.remota().equals(res.path("id").asString("")))return;
        var conocidas=new HashSet<>(db.queryForList("""
            SELECT remota FROM lamontana.mp_devolucion WHERE orden=? AND id<>? AND remota IS NOT NULL
            AND (actor IS NOT NULL OR estado<>'EN_REVISION')
            """,String.class,o.id(),op));
        var matches=res.path("transactions").path("refunds").valueStream().filter(r->o.transaccion().equals(r.path("transaction_id").asString(""))
            &&monto.compareTo(MercadoPagoApi.dinero(r,"amount"))==0&&!conocidas.contains(r.path("id").asString(""))).toList();
        if(matches.size()==1){
            String remoto=matches.get(0).path("id").asString("");
            if(MercadoPagoApi.recurso(remoto))tx.executeWithoutResult(s->{
                pagos.bloquear();
                // El webhook puede llegar antes de la respuesta al POST. Unificar por ID exacto del proveedor.
                db.update("DELETE FROM lamontana.mp_devolucion WHERE remota=? AND actor IS NULL AND estado='EN_REVISION'",remoto);
                db.update("UPDATE lamontana.mp_devolucion SET remota=? WHERE id=? AND NOT EXISTS(SELECT 1 FROM lamontana.mp_devolucion WHERE remota=? AND id<>?)",remoto,op,remoto,op);
            });
        }
        actualizar(o);
    }
    Resultado conciliarDevolucion(UUID op,String remota,String correo){
        return conciliarDevolucion(op,remota,correo,null);
    }
    Resultado conciliarDevolucion(UUID op,String remota,String correo,Instant fecha){
        publico();org.exigirAdministrador(correo,false);
        exigir(fecha==null||!fecha.isAfter(Instant.now()),"La fecha efectiva no puede ser futura.");
        exigir(MercadoPagoApi.recurso(remota),"Ingresá la referencia del reembolso de Mercado Pago.");
        var o=db.query("SELECT o.* FROM lamontana.mp_orden o JOIN lamontana.mp_devolucion d ON d.orden=o.id WHERE d.id=? AND (d.actor IS NOT NULL OR d.estado IN ('FECHA_PENDIENTE','CONFIRMADA'))",
            this::leerOrden,op).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        var c=cuenta(o.cuenta());var info=api.consultar(token(c),"/v1/orders/"+o.remota());verificar(o,c,info);
        var ref=info.path("transactions").path("refunds").valueStream().filter(r->remota.equals(r.path("id").asString(""))&&
            o.transaccion().equals(r.path("transaction_id").asString(""))&&"processed".equals(r.path("status").asString(""))).findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"El proveedor aún no confirma ese reembolso en este cobro."));
        tx.executeWithoutResult(s->{
            pagos.bloquear();org.exigirAdministrador(correo,false);
            var d=db.queryForMap("SELECT * FROM lamontana.mp_devolucion WHERE id=?",op);
            exigir(((BigDecimal)d.get("importe")).compareTo(MercadoPagoApi.dinero(ref,"amount"))==0,"El importe difiere del reservado.");
            if("CONFIRMADA".equals(d.get("estado"))&&remota.equals(d.get("remota")))return;
            exigir(Set.of("RESERVADA","ENVIANDO","EN_REVISION","FECHA_PENDIENTE").contains(d.get("estado"))&&(d.get("remota")==null||remota.equals(d.get("remota"))),"La solicitud ya tiene otra resolución.");
            db.update("DELETE FROM lamontana.mp_devolucion WHERE orden=? AND remota=? AND actor IS NULL AND estado='EN_REVISION'",o.id(),remota);
            exigir(!db.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.mp_devolucion WHERE remota=? AND id<>?)",Boolean.class,remota,op),"La referencia ya fue conciliada.");
            db.update("UPDATE lamontana.mp_devolucion SET remota=?,conciliador=(SELECT id_usuario FROM lamontana.usuario WHERE correo=?) WHERE id=?",remota,correo,op);
            registrarReembolso(o,ref,fecha);
        });
        return new Resultado(db.queryForObject("SELECT estado FROM lamontana.mp_devolucion WHERE id=?",String.class,op),null);
    }
    void descartarDevolucionRestaurada(UUID op,String motivo,String correo){
        org.exigirAdministrador(correo,false);publico();
        exigir(motivo!=null && !motivo.isBlank() && motivo.strip().length()<=300,"Indicá cómo verificaste que el dinero no se devolvió.");
        var ordenes=db.query("SELECT o.* FROM lamontana.mp_orden o JOIN lamontana.mp_devolucion d ON d.orden=o.id WHERE d.id=?",this::leerOrden,op);
        if(ordenes.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var o=ordenes.get(0);var c=cuenta(o.cuenta());var info=api.consultar(token(c),"/v1/orders/"+o.remota());verificar(o,c,info);
        tx.executeWithoutResult(status->{
            pagos.bloquear();org.exigirAdministrador(correo,false);
            var d=db.queryForMap("SELECT * FROM lamontana.mp_devolucion WHERE id=?",op);
            if("DESCARTADA".equals(d.get("estado")))return;
            exigir(Boolean.TRUE.equals(d.get("restaurada")) && "EN_REVISION".equals(d.get("estado")) && d.get("remota")==null,
                "La solicitud ya tiene otra resolución.");
            exigir(!info.path("transactions").path("payments").isEmpty(),"El proveedor no confirmó los datos del pago original.");
            for(var r:info.path("transactions").path("refunds")){
                if(o.transaccion().equals(r.path("transaction_id").asString("")) &&
                    ((BigDecimal)d.get("importe")).compareTo(MercadoPagoApi.dinero(r,"amount"))==0 &&
                    !Set.of("failed","rejected","canceled").contains(r.path("status").asString("")) &&
                    !db.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.mp_devolucion WHERE orden=? AND remota=? AND estado='CONFIRMADA')",Boolean.class,o.id(),r.path("id").asString("")))
                    throw new ResponseStatusException(HttpStatus.CONFLICT,"Existe una devolución por ese importe. Conciliá su referencia.");
            }
            db.update("UPDATE lamontana.mp_devolucion SET estado='DESCARTADA',restaurada=false,motivo_revision=?,conciliador=(SELECT id_usuario FROM lamontana.usuario WHERE correo=?) WHERE id=?",motivo.strip(),correo,op);
        });
    }
    private static Instant fechaProveedor(JsonNode datos,String... campos){
        for(String campo:campos){
            try{return Instant.parse(datos.path(campo).asString(""));}
            catch(java.time.format.DateTimeParseException ignorada){ }
        }
        return null;
    }
    private void registrarReembolso(Orden o,JsonNode ref,Instant fechaVerificada){
        String id=ref.path("id").asString("");BigDecimal importe=MercadoPagoApi.dinero(ref,"amount");
        if(!MercadoPagoApi.recurso(id)||!o.transaccion().equals(ref.path("transaction_id").asString(""))||importe.signum()<=0)return;
        String estado=ref.path("status").asString("");
        var rows=db.queryForList("SELECT * FROM lamontana.mp_devolucion WHERE remota=? AND orden=?",id,o.id());
        if(rows.isEmpty()){
            db.update("INSERT INTO lamontana.mp_devolucion(id,orden,remota,importe,motivo,estado) VALUES (?,?,?,?,?,'EN_REVISION')",
                UUID.randomUUID(),o.id(),id,importe,"Devolución iniciada en Mercado Pago.");
            rows=db.queryForList("SELECT * FROM lamontana.mp_devolucion WHERE remota=?",id);
        }
        var d=rows.get(0);UUID op=(UUID)d.get("id");
        if("CONFIRMADA".equals(d.get("estado")))return;
        boolean asentada=db.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.reembolso WHERE codigo_publico=?)",Boolean.class,op);
        if(asentada && !"processed".equals(estado))return;
        if(Set.of("failed","rejected","canceled").contains(estado)){db.update("UPDATE lamontana.mp_devolucion SET estado='RECHAZADA' WHERE id=?",op);return;}
        if(!"processed".equals(estado))return;
        if(importe.compareTo((BigDecimal)d.get("importe"))!=0){revisar(o,"El importe devuelto por el proveedor difiere de la solicitud.");return;}
        if(d.get("actor")==null&&db.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.mp_devolucion WHERE orden=? AND actor IS NOT NULL AND remota IS NULL AND estado IN ('RESERVADA','ENVIANDO','EN_REVISION'))",Boolean.class,o.id())){
            revisar(o,"Devolución confirmada en el proveedor pendiente de identificar con la solicitud.");return;
        }
        Instant fecha=fechaProveedor(ref,"date_approved","created_date","date_created");
        if(fecha==null)fecha=fechaVerificada;
        // Liberar solo la reserva propia dentro del mismo bloqueo que el asiento.
        db.update("UPDATE lamontana.mp_devolucion SET estado='CONFIRMADA' WHERE id=?",op);
        if(o.pago()!=null && !asentada && !pagos.asentarDevolucionDigital(o.pago(),op,id,importe,(String)d.get("motivo"),(String)d.get("actor"),fecha,false)){
            db.update("UPDATE lamontana.mp_devolucion SET estado='EN_REVISION' WHERE id=?",op);
            revisar(o,"El reembolso del proveedor contradice el saldo o cierre local.");
            return;
        }
        String aviso="Verificá la fecha efectiva de la devolución "+id+" en Mercado Pago.";
        if(fecha==null && o.pago()!=null){
            db.update("UPDATE lamontana.mp_devolucion SET estado='FECHA_PENDIENTE' WHERE id=?",op);
            revisar(o,aviso);
        }else{
            db.update("UPDATE lamontana.mp_devolucion SET fecha_efectiva=?,restaurada=false WHERE id=?",fecha==null?null:Timestamp.from(fecha),op);
            db.update("UPDATE lamontana.mp_orden SET revision=NULL WHERE id=? AND revision=?",o.id(),aviso);
        }
    }
    private void prepararBusquedas(){
        db.update("""
            INSERT INTO lamontana.mp_busqueda_restaurada(restauracion,cuenta,desde)
            SELECT r.id,c.id,r.desde FROM lamontana.mp_restauracion r CROSS JOIN
              (SELECT DISTINCT ON (vendedor,produccion,origen) * FROM lamontana.mp_cuenta ORDER BY vendedor,produccion,origen,creada DESC) c
            WHERE r.desde IS NOT NULL AND NOT EXISTS(SELECT 1 FROM lamontana.mp_busqueda_restaurada b JOIN lamontana.mp_cuenta vieja ON vieja.id=b.cuenta
              WHERE b.restauracion=r.id AND vieja.vendedor=c.vendedor AND vieja.produccion=c.produccion AND vieja.origen=c.origen)
            ON CONFLICT DO NOTHING
            """);
    }
    private void buscarRestauradas(){
        var cursores=db.queryForList("""
            SELECT b.*,r.hasta FROM lamontana.mp_busqueda_restaurada b JOIN lamontana.mp_restauracion r ON b.restauracion=r.id
            JOIN lamontana.mp_cuenta c ON b.cuenta=c.id WHERE NOT b.terminada AND c.origen=? ORDER BY b.desde
            """,origen);
        for(var cursor:cursores){
            UUID restauracion=(UUID)cursor.get("restauracion");Cuenta c=cuenta((UUID)cursor.get("cuenta"));
            Instant inicio=((Timestamp)cursor.get("desde")).toInstant(),fin=((Timestamp)cursor.get("hasta")).toInstant();
            Instant siguiente=inicio.plus(Duration.ofDays(29)),hasta=siguiente.isBefore(fin)?siguiente:fin;
            int offset=(int)cursor.get("desplazamiento");
            try{
                var pagina=api.consultar(token(c),"/v1/orders?begin_date="+inicio.truncatedTo(ChronoUnit.SECONDS)+"&end_date="+hasta.truncatedTo(ChronoUnit.SECONDS)+"&limit=30&offset="+offset);
                var filas=pagina.path("data");var paging=pagina.path("paging");
                exigir(filas.isArray() && paging.path("total").asLong(-1)>=0 && paging.path("offset").asInt(-1)==offset,
                    "La búsqueda de restauración no devolvió una página verificable.");
                for(var resumen:filas){
                    String id=resumen.path("id").asString("");
                    exigir(MercadoPagoApi.recurso(id),"Referencia de búsqueda inválida.");
                    var info=api.consultar(token(c),"/v1/orders/"+id);
                    exigir(id.equals(info.path("id").asString("")),"La referencia consultada no coincide.");
                    detectarRecuperada(c,info);
                }
                boolean mas=offset+filas.size()<paging.path("total").asLong();
                exigir(!mas || filas.size()>0,"Página de recuperación incompleta.");
                db.update("""
                    UPDATE lamontana.mp_busqueda_restaurada SET desde=?,desplazamiento=?,terminada=?,error=NULL
                    WHERE restauracion=? AND cuenta=? AND desde=? AND desplazamiento=?
                    """,Timestamp.from(mas?inicio:hasta),mas?offset+filas.size():0,!mas && hasta.equals(fin),
                    restauracion,c.id(),Timestamp.from(inicio),offset);
            }catch(RuntimeException e){
                db.update("UPDATE lamontana.mp_busqueda_restaurada SET error='No se pudo completar la consulta. Revisá la vinculación. Se reintentará.' WHERE restauracion=? AND cuenta=?",restauracion,c.id());
            }
        }
    }
    private static UUID uuid(String valor){
        try { UUID id=UUID.fromString(valor);return id.toString().equalsIgnoreCase(valor)?id:null; }
        catch(IllegalArgumentException e){return null;}
    }
    private UUID pedidoRecuperado(Cuenta c,JsonNode info){
        String prefijo=c.origen()+"/cliente/cotizaciones/";
        String retorno=info.path("config").path("online").path("success_url").asString("");
        UUID pedido=retorno.startsWith(prefijo)?uuid(retorno.substring(prefijo.length())):null;
        // Versiones anteriores enviaban la URL de retorno. Las nuevas también envían el código de la cotización.
        UUID articulo=uuid(info.path("items").path(0).path("external_code").asString(""));
        if(!retorno.isEmpty() && (pedido==null || articulo!=null && !pedido.equals(articulo)))return null;
        if(pedido==null)pedido=articulo;
        return pedido!=null && db.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.cotizacion WHERE codigo_publico=?)",Boolean.class,pedido)?pedido:null;
    }
    private void detectarRecuperada(Cuenta c,JsonNode info){
        String remota=info.path("id").asString(""),estado=info.path("status").asString("");
        UUID referencia=uuid(info.path("external_reference").asString(""));
        if(referencia==null || !remota.startsWith("ORD") || remota.startsWith("ORDTST")==c.produccion() ||
            !c.vendedor().equals(info.path("user_id").asString("")) || !"online".equals(info.path("type").asString("")) ||
            !"ARS".equals(info.path("currency").asString("")))return;
        var conocidas=db.query("SELECT * FROM lamontana.mp_orden WHERE id=?",this::leerOrden,referencia);
        if(!conocidas.isEmpty()){
            var o=conocidas.get(0);Cuenta original=cuenta(o.cuenta());
            if(original.vendedor().equals(c.vendedor()) && original.produccion()==c.produccion())conciliar(o,original,info);
            return;
        }
        String retorno=info.path("config").path("online").path("success_url").asString("");
        if(!retorno.isEmpty() && !retorno.startsWith(c.origen()+"/cliente/cotizaciones/"))return;
        BigDecimal monto=MercadoPagoApi.dinero(info,"total_amount");
        if(monto.signum()<=0 || !db.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.mp_restauracion WHERE desde IS NOT NULL)",Boolean.class))return;
        tx.executeWithoutResult(s->{
            pagos.bloquear();
            if(Set.of("canceled","cancelled","expired","failed").contains(estado)){
                db.update("UPDATE lamontana.mp_revision_restaurada SET estado=? WHERE remota=? AND revisada_en IS NULL",estado,remota);return;
            }
            db.update("""
                INSERT INTO lamontana.mp_revision_restaurada(id,cuenta,remota,referencia,cotizacion,importe,estado)
                VALUES (?,?,?,?,?,?,?) ON CONFLICT(remota) DO UPDATE SET estado=excluded.estado,
                cotizacion=coalesce(mp_revision_restaurada.cotizacion,excluded.cotizacion) WHERE mp_revision_restaurada.revisada_en IS NULL
                """,UUID.randomUUID(),c.id(),remota,referencia,pedidoRecuperado(c,info),monto,estado);
        });
    }
    record Conflicto(UUID id,String remota,UUID cotizacion,String importe,String estado,String motivo){}
    record Recuperaciones(List<Conflicto> movimientos,int busquedas,String aviso){}
    Recuperaciones recuperaciones(String correo){
        org.exigirAdministrador(correo,false);
        var movimientos=db.query("""
            SELECT * FROM lamontana.mp_revision_restaurada WHERE revisada_en IS NULL ORDER BY remota
            """,(r,n)->new Conflicto(r.getObject("id",UUID.class),r.getString("remota"),r.getObject("cotizacion",UUID.class),
            r.getBigDecimal("importe").toPlainString(),r.getString("estado"),"El proveedor conserva una orden ausente del respaldo."));
        return new Recuperaciones(movimientos,db.queryForObject("SELECT count(*) FROM lamontana.mp_busqueda_restaurada WHERE NOT terminada",Integer.class),
            db.queryForObject("SELECT max(error) FROM lamontana.mp_busqueda_restaurada WHERE NOT terminada",String.class));
    }
    void resolver(UUID id,String motivo,String correo){
        org.exigirAdministrador(correo,false);publico();
        exigir(motivo!=null && !motivo.isBlank() && motivo.strip().length()<=300,"Indicá cómo verificaste el movimiento.");
        var filas=db.queryForList("SELECT * FROM lamontana.mp_revision_restaurada WHERE id=?",id);
        if(filas.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var r=filas.get(0);
        if(r.get("revisada_en")!=null)return;
        var c=cuenta((UUID)r.get("cuenta"));String remota=(String)r.get("remota");
        var info=api.consultar(token(c),"/v1/orders/"+remota);
        UUID operacion=(UUID)r.get("referencia"),pedido=pedidoRecuperado(c,info);BigDecimal importe=(BigDecimal)r.get("importe");
        var o=new Orden(operacion,c.id(),pedido,"PARCIAL",importe,"",c.origen()+"/cliente/cotizaciones/"+pedido,remota,null,null,null,"EN_REVISION",Instant.now());
        verificar(o,c,info);
        exigir(r.get("cotizacion")==null || r.get("cotizacion").equals(pedido),"Cambió la identificación del pedido. Verificá las referencias.");
        tx.executeWithoutResult(s->{
            pagos.bloquear();org.exigirAdministrador(correo,false);
            if(db.update("UPDATE lamontana.mp_revision_restaurada SET revisada_en=now(),revisada_por=?,motivo=?,cotizacion=? WHERE id=? AND revisada_en IS NULL",correo,motivo.strip(),pedido,id)==0)return;
            if(pedido==null)return;
            db.update("""
                INSERT INTO lamontana.mp_orden(id,cuenta,cotizacion,importe,concepto,correo,retorno,remota,estado,restaurada)
                SELECT ?,?,?,?,'PARCIAL',u.correo,?,?,'EN_REVISION',true FROM lamontana.cotizacion q JOIN lamontana.usuario u ON q.id_usuario_creador=u.id_usuario
                WHERE q.codigo_publico=? ON CONFLICT(id) DO NOTHING
                """,operacion,c.id(),pedido,importe,o.retorno(),remota,pedido);
            var local=orden(operacion);
            exigir(local.cotizacion().equals(pedido)&&cuenta(local.cuenta()).vendedor().equals(c.vendedor()),"El intento está asociado a otra operación.");
            conciliar(local,c,info);
        });
    }
    private void actualizar(Orden o){actualizar(o,false);}
    private void actualizar(Orden o,boolean liquidar){
        var c=cuenta(o.cuenta());var info=api.consultar(token(c),"/v1/orders/"+o.remota());
        conciliar(o,c,info);
        if(liquidar){
            var conciliada=orden(o.id());
            if(conciliada.pago()!=null)liquidacion(conciliada,c,info);
            for(String caso:db.queryForList("SELECT caso FROM lamontana.mp_contracargo WHERE orden=? AND (cobertura IS NULL OR cobertura=false AND NOT asentado) AND caso ~ '^[0-9]+$'",String.class,o.id()))
                contracargo(c,caso);
        }
    }
    @Scheduled(fixedDelayString="${lamontana.mp.intervalo:120000}",initialDelay=60000)
    void pendientes(){
        if(origen.isEmpty())return;
        buscarRestauradas();
        var pendientes=db.query("""
            SELECT o.* FROM lamontana.mp_orden o WHERE
              ((estado IN ('CREANDO','PENDIENTE') OR estado='EN_REVISION' AND remota IS NULL) AND coalesce(consultada,creada)<now()-interval '2 minutes')
              OR EXISTS(SELECT 1 FROM lamontana.mp_devolucion d WHERE d.orden=o.id AND d.estado IN ('ENVIANDO','RESERVADA','EN_REVISION','FECHA_PENDIENTE'))
              OR (pago IS NOT NULL AND consultada IS NULL) OR ((contracargo IS NOT NULL OR pago IS NOT NULL AND creada>now()-interval '181 days') AND consultada<now()-interval '1 day')
            ORDER BY consultada NULLS FIRST,creada LIMIT 20
            """,this::leerOrden);
        for(var o:pendientes){
            db.update("UPDATE lamontana.mp_orden SET consultada=now() WHERE id=?",o.id());
            try{
                if(o.remota()==null){crearOrden(o);continue;}
                actualizar(o,true);
                for(UUID op:db.query("SELECT id FROM lamontana.mp_devolucion WHERE orden=? AND NOT restaurada AND estado IN ('RESERVADA','ENVIANDO')",(r,n)->r.getObject(1,UUID.class),o.id()))enviarReembolso(o,op);
            }catch(RuntimeException e){revisar(o,"Pendiente de conciliación con Mercado Pago.");}
        }
    }
}
