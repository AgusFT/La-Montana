//#region ENCABEZADO · PagoService.java
/*
 * ========================================================================
 * ARCHIVO: PagoService.java
 * ========================================================================
 * FUNCIÓN
 * Distingue avisos de pago, dinero recibido, aplicaciones y devoluciones. Valida permisos, saldos,
 * medios y vínculos con cotizaciones y pedidos para evitar consumir fondos dos veces y conservar
 * hechos auditables.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] PagoService(JdbcTemplate jdbc, OrganizacionService organizacion,
 *   OfertaOperativaService operativa, EvaluadorFinanciero reglas, CoberturaPagos cobertura)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] AccesoComprobante accesoComprobante(UUID quote, UUID intento, UUID pago, String
 *   correo, boolean interno)
 * - [public] Vista vista(UUID quote, String correo, boolean interno)
 * - [public] Bandeja bandeja(UUID branch, int pagina, String correo)
 * - [public] Vista informar(UUID quote, Informar in, String correo)
 * - [public] Vista descartar(UUID quote, Descartar in, String correo, boolean interno)
 * - [public] Vista recibir(UUID quote, Recibir in, String correo)
 * - [public] Vista aplicar(UUID quote, Aplicar in, String correo)
 * - [public] Vista devolver(UUID quote, Devolver in, String correo)
 * - [private] void reservarAnticipo(Oferta q, MedioPago medio, BigDecimal cantidad)
 * - [private] void reservarMedios(Oferta q, MedioPago medio, BigDecimal cantidad, String previo,
 *   String sena, List<MedioPago> admitidos)
 * - [private] Vista leer(Oferta q, Actor a, String correo, boolean interno)
 * - [private] BigDecimal maximoAplicable(Oferta q, Fondos p, Actor a, String correo, boolean
 *   interno)
 * - [private] BigDecimal topeMedios(Oferta q, MedioPago medio, String previo, String sena,
 *   List<MedioPago> admitidos)
 * - [private] Actor actor(String correo, boolean interno)
 * - [private] Oferta autorizar(UUID quote, Actor a, String correo)
 * - [private] boolean acceso(Oferta q, Actor a, String correo)
 * - [private] void permisoFinanciero(String correo)
 * - [private] Oferta oferta(UUID quote)
 * - [private] Fondos fondos(UUID pago)
 * - [private] List<Asignacion> asignaciones(long pago)
 * - [private] UUID codigo(long id)
 * - [private] boolean descendiente(long destino, long origen)
 * - [private] long intentoPendiente(Oferta q, UUID id)
 * - [private] long version(Fondos p)
 * - [private] void version(Fondos p, long version)
 * - [private] boolean replay(UUID op, String tipo, String hash, Actor a)
 * - [private] long evento(UUID op, long quote, Actor a, String tipo, String hash, String motivo)
 * - [private] boolean admite(Oferta q, MedioPago medio)
 * - [private] String clave(Oferta q, MedioPago medio, String ref)
 * - [private] String permiso(MedioPago medio)
 * - [private] Long pedidoVinculado(Oferta q)
 * - [private] boolean pedidoCerrado(Oferta q)
 * - [private] boolean pedidoFinalizado(Oferta q)
 * - [private] boolean cotizacionSustituida(Oferta q)
 * - [private] boolean admiteAplicacion(Oferta q)
 * - [private] boolean puedeLiberarHacia(Oferta origen, Oferta destino)
 * - [private] EvaluadorFinanciero.Simulacion condicionesFinales(Oferta q)
 * - [private] boolean vigente(Oferta q)
 * - [private] String estado(String estado, Instant vence)
 * - [private] void fecha(Instant t)
 * - [private] BigDecimal importe(String valor)
 * - [private] String dinero(BigDecimal n)
 * - [private] void texto(String v)
 * - [private] String huella(UUID quote, Object in)
 *   Calcula o prepara la huella SHA-256 del contenido.
 * - [private] void bloquear()
 *   Toma el bloqueo transaccional de PostgreSQL.
 * - [private] void exigir(boolean ok, String msg)
 * - [private] ResponseStatusException conflicto(String msg)
 * - [private] ResponseStatusException error(HttpStatus status, String msg)
 *   Construye un error HTTP controlado.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - PagoService (clase).
 * - PagoService.Actor (record).
 * - PagoService.Oferta (record).
 * - PagoService.Fondos (record).
 * - PagoService.Asignacion (record).
 * - PagoService.Intento (record).
 * - PagoService.Aplicacion (record).
 * - PagoService.Devolucion (record).
 * - PagoService.Pago (record).
 * - PagoService.OfertaRelacionada (record).
 * - PagoService.Evento (record).
 * - PagoService.Vista (record).
 * - PagoService.Fila (record).
 * - PagoService.Bandeja (record).
 * - PagoService.AccesoComprobante (record).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.pagos;

import static ar.com.lamontana.pagos.PagoController.*;
import ar.com.lamontana.cotizaciones.CotizacionService;
import ar.com.lamontana.configuracion.*;
import ar.com.lamontana.configuracion.ConfiguracionController.MedioPago;
import ar.com.lamontana.organizacion.OrganizacionService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PagoService {
    private final JdbcTemplate jdbc;private final OrganizacionService organizacion;private final OfertaOperativaService operativa;
    private final EvaluadorFinanciero reglas;private final CoberturaPagos cobertura;private final CobroPedidoService cobro;
    @org.springframework.beans.factory.annotation.Value("${LM_PUBLIC_ORIGIN:}") private String origenPublico="";
    private final JsonMapper json=JsonMapper.builder().build();private final Clock clock=Clock.systemUTC();
    public PagoService(JdbcTemplate jdbc,OrganizacionService organizacion,OfertaOperativaService operativa,EvaluadorFinanciero reglas,CoberturaPagos cobertura,CobroPedidoService cobro){this.jdbc=jdbc;this.organizacion=organizacion;this.operativa=operativa;this.reglas=reglas;this.cobertura=cobertura;this.cobro=cobro;}
    private record Actor(long id,String nombre,String rol){}
    private record Oferta(long id,UUID codigo,long cliente,UUID sucursal,boolean activa,String estado,Instant vence,Instant aceptada,CotizacionService.Oferta datos){}
    private record Fondos(long id,UUID codigo,long origen,MedioPago medio,BigDecimal importe,BigDecimal devuelto,BigDecimal aplicado,BigDecimal disponible){}
    private record Asignacion(long id,long cotizacion,UUID codigo,BigDecimal neto){}
    // Preserve fingerprints for commands sent before the optional combined flow existed.
    private record RecepcionAnterior(UUID operacion,UUID intento,MedioPago medio,String importe,String referencia,Instant recibidoEn,boolean verificado,String motivo){}
    public record Intento(UUID codigoPublico,UUID cotizacion,String importe,String referencia,String estado,Instant fecha,String cuentaDestino){}
    public record Aplicacion(UUID cotizacion,long numero,String importe,String vigente,Instant fecha,String motivo){}
    public record Devolucion(UUID codigoPublico,String importe,String medio,String referencia,Instant fecha,String motivo){}
    public enum DestinoCobro { PUNTO_ENTREGA, SUCURSAL_ORIGEN }
    public record CobroEnPunto(DestinoCobro tipo,String nombre){}
    public record Pago(UUID codigoPublico,UUID cotizacionOrigen,long numeroOrigen,String sucursal,String medio,String importe,String referencia,Instant recibidoEn,
        String aplicado,String devuelto,String disponible,String maximoAplicable,long version,List<Aplicacion> aplicaciones,List<Devolucion> devoluciones,boolean puedeAplicar,boolean puedeDevolver,String saldoReembolsable,boolean puedeOrdenarDevolucion,CobroEnPunto destinoCobro){}
    public record OfertaRelacionada(UUID codigoPublico,long numero,String total,String estado,boolean aceptada,String sucursal){}
    public record Evento(String tipo,String actor,String rol,Instant fecha,String motivo,String importe,String medio,String referencia,Instant movimientoEn){}
    public record Vista(UUID cotizacion,long numero,String cliente,String sucursal,String estado,boolean aceptada,String total,String aplicado,String pendiente,
        String anticipoOfertado,String coberturaAnticipoOfertado,String anticipoActual,String coberturaAnticipoActual,List<MedioPago> mediosAnticipo,
        boolean puedeInformar,List<MedioPago> mediosRecepcion,List<String> permisos,List<Intento> intentos,List<Pago> pagos,List<OfertaRelacionada> relacionadas,List<Evento> historial,boolean pedidoFinalizado,boolean cotizacionSustituida,boolean pedidoCerrado,boolean checkoutDigital,boolean pruebaDigital,List<EstadoDigital> operacionesDigitales,CobroPedidoService.Vista plazoPago){}
    public record Fila(UUID cotizacion,long numero,String cliente,String estado,String total,String aplicado,long pendientes){}
    public record Bandeja(List<Fila> elementos,long total,int pagina){}

    public record AccesoComprobante(long cotizacion,long usuario,String actor,String rol,Long intento,Long pago,Long intentoVinculado,String tipo,boolean puedeCargar){}
    /** Acceso financiero al padre del documento; no aplica reglas de carga de trabajos. */
    @Transactional(readOnly=true)
    public AccesoComprobante accesoComprobante(UUID quote,UUID intento,UUID pago,String correo,boolean interno){
        exigir((intento==null)!=(pago==null),"Seleccioná un intento o un pago, nunca ambos.");
        var a=actor(correo,interno);var q=autorizar(quote,a,correo);Long idIntento=null,idPago=null,vinculado=null;MedioPago medio=MedioPago.TRANSFERENCIA;
        if(intento!=null){var ids=jdbc.query("SELECT id_intento_pago FROM lamontana.intento_pago WHERE codigo_publico=? AND id_cotizacion=?",(r,n)->r.getLong(1),intento,q.id());if(ids.isEmpty())throw error(HttpStatus.NOT_FOUND,"La transferencia informada no está disponible.");idIntento=ids.get(0);}
        else{var ids=jdbc.query("SELECT id_pago,medio,id_intento_pago FROM lamontana.pago WHERE codigo_publico=? AND id_cotizacion=?",(r,n)->new Object[]{r.getLong(1),r.getString(2),r.getObject(3,Long.class)},pago,q.id());if(ids.isEmpty())throw error(HttpStatus.NOT_FOUND,"El pago no está disponible.");idPago=(Long)ids.get(0)[0];medio=MedioPago.valueOf((String)ids.get(0)[1]);vinculado=(Long)ids.get(0)[2];}
        boolean cargar=interno?organizacion.contexto(correo).permisos().contains(permiso(medio)):medio==MedioPago.TRANSFERENCIA;
        return new AccesoComprobante(q.id(),a.id(),a.nombre(),a.rol(),idIntento,idPago,vinculado,medio==MedioPago.TRANSFERENCIA?"EVIDENCIA_TRANSFERENCIA":"RECIBO_INTERNO",cargar);
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Vista vista(UUID quote,String correo,boolean interno){var a=actor(correo,interno);var q=autorizar(quote,a,correo);return leer(q,a,correo,interno);}
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Bandeja bandeja(UUID branch,int pagina,String correo){
        var a=actor(correo,true);permisoFinanciero(correo);organizacion.sucursalAutorizada(correo,branch);exigir(pagina>=0&&pagina<=100000,"Página inválida.");
        String from=" FROM lamontana.cotizacion c JOIN lamontana.sucursal s USING(id_sucursal) JOIN lamontana.destinatario_cotizacion d USING(id_cotizacion) WHERE s.codigo_publico=? AND c.aceptada_en IS NOT NULL AND (c.id_preparacion_interna IS NULL OR c.estado='CONFIRMADA')";
        long count=jdbc.queryForObject("SELECT count(*)"+from,Long.class,branch);
        var list=jdbc.query("SELECT c.*,d.nombre,d.invitado"+from+" ORDER BY c.id_cotizacion DESC LIMIT 25 OFFSET ?",(r,n)->new Fila(r.getObject("codigo_publico",UUID.class),r.getLong("id_cotizacion"),r.getString("nombre")+(r.getBoolean("invitado")?" · Invitado":""),estado(r.getString("estado"),r.getTimestamp("vigente_hasta").toInstant()),r.getBigDecimal("total").toPlainString(),dinero(cobertura.acreditado(r.getLong("id_cotizacion"),List.of(MedioPago.values()))),jdbc.queryForObject("SELECT count(*) FROM lamontana.intento_pago i LEFT JOIN lamontana.resolucion_intento_pago r USING(id_intento_pago) WHERE i.id_cotizacion=? AND r.id_intento_pago IS NULL",Long.class,r.getLong("id_cotizacion"))),branch,(long)pagina*25);
        return new Bandeja(list,count,pagina);
    }
    @Transactional public Vista informar(UUID quote,Informar in,String correo){
        bloquear();var a=actor(correo,false);var q=autorizar(quote,a,correo);String hash=huella(quote,in);
        if(replay(in.operacion(),"INFORMAR",hash,a))return leer(q,a,correo,false);
        if(pedidoFinalizado(q)||pedidoCerrado(q)||cotizacionSustituida(q))throw conflicto("El pedido finalizó o esta cotización fue sustituida. Continuá desde su versión actual; un interno puede registrar dinero efectivamente recibido o su devolución.");
        exigir(q.aceptada()!=null,"Aceptá la oferta antes de informar una transferencia.");exigir(admite(q,MedioPago.TRANSFERENCIA),"Esta cotización no admite transferencia.");
        if(cobertura.acreditado(q.id(),List.of(MedioPago.values())).compareTo(new BigDecimal(q.datos().total()))>=0)
            throw conflicto("Esta cotización no tiene saldo pendiente.");
        cobro.exigirInformable(q.id());
        BigDecimal importe=importe(in.importe());texto(in.referencia());texto(in.motivo());
        if(jdbc.queryForObject("SELECT count(*) FROM lamontana.intento_pago i LEFT JOIN lamontana.resolucion_intento_pago r USING(id_intento_pago) WHERE i.id_cotizacion=? AND r.id_intento_pago IS NULL",Integer.class,q.id())>=20)throw conflicto("Hay veinte transferencias pendientes de verificar. Revisá las existentes antes de informar otra.");
        long e=evento(in.operacion(),q.id(),a,"INFORMAR",hash,in.motivo());
        jdbc.update("INSERT INTO lamontana.intento_pago(codigo_publico,id_cotizacion,id_evento,importe_informado,referencia_informada) VALUES (?,?,?,?,?)",UUID.randomUUID(),q.id(),e,importe,in.referencia().strip());
        cobro.movimiento(q.id(),in.operacion(),a.id(),"INFORMAR",in.motivo());
        return leer(q,a,correo,false);
    }
    @Transactional
    public void informarDesdePunto(UUID quote, UUID pedido, long version, UUID cuenta, Informar in, String correo) {
        bloquear();
        var actor=actor(correo,true);
        var q=autorizar(quote,actor,correo);
        organizacion.exigirPermiso(correo,"REGISTRAR_COBRO");
        String hash=huella(pedido,List.of(version,cuenta,in));
        var previos=jdbc.query("SELECT huella,id_actor FROM lamontana.aviso_punto WHERE operacion=?",
            (r,n)->r.getString(1).equals(hash)&&r.getLong(2)==actor.id(),in.operacion());
        if(!previos.isEmpty()){
            if(!previos.get(0))throw conflicto("La operación ya se utilizó con otros datos.");
            return;
        }
        var punto=ar.com.lamontana.puntos.CuentaPuntoAcceso.punto(jdbc,correo);
        boolean disponible=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM lamontana.instruccion_punto_actual i JOIN lamontana.pedido_actual p
              ON p.codigo_publico=? AND p.id_cotizacion=? AND p.version=?
              JOIN lamontana.cotizacion c ON c.id_cotizacion=p.id_cotizacion
              WHERE i.operacion=? AND i.id_punto_entrega=? AND i.habilitada AND
              (i.uso='COBRO_PUNTO' OR i.uso='COBRO_ORIGEN' AND i.id_sucursal=c.id_sucursal)
              AND p.estado='LISTO_PARA_ENTREGA' AND lamontana.estado_logistico(p.id_pedido)='DISPONIBLE_PUNTO')
            """,Boolean.class,pedido,q.id(),version,cuenta,punto));
        if(!disponible)throw conflicto("El pedido o la cuenta cambió. Actualizá la ficha.");
        exigir(admite(q,MedioPago.TRANSFERENCIA),"Esta oferta no admite transferencia.");
        var cantidad=importe(in.importe());
        if(cantidad.compareTo(new BigDecimal(q.datos().total()).subtract(cobertura.acreditado(q.id(),List.of(MedioPago.values()))))>0)
            throw conflicto("El importe supera el saldo pendiente.");
        if(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.pago WHERE clave_referencia=?)",Boolean.class,clave(q,MedioPago.TRANSFERENCIA,in.referencia())))
            throw conflicto("Esta transferencia ya fue acreditada.");
        Long intento=intentoDelCobro(q,cantidad,in.referencia());
        if(intento==null){
            long evento=evento(in.operacion(),q.id(),actor,"INFORMAR",hash,in.motivo());
            intento=jdbc.queryForObject("INSERT INTO lamontana.intento_pago(codigo_publico,id_cotizacion,id_evento,importe_informado,referencia_informada) VALUES (?,?,?,?,?) RETURNING id_intento_pago",
                Long.class,UUID.randomUUID(),q.id(),evento,cantidad,in.referencia().strip());
            cobro.movimiento(q.id(),in.operacion(),actor.id(),"INFORMAR",in.motivo());
        }
        if(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.aviso_punto WHERE id_intento_pago=?)",Boolean.class,intento))
            throw conflicto("Esta transferencia ya está informada. Consultá su estado.");
        jdbc.update("INSERT INTO lamontana.aviso_punto(id_intento_pago,instruccion,operacion,id_actor,huella) VALUES (?,?,?,?,?)",
            intento,cuenta,in.operacion(),actor.id(),hash);
    }
    @Transactional public Vista descartar(UUID quote,Descartar in,String correo,boolean interno){
        bloquear();var a=actor(correo,interno);var q=autorizar(quote,a,correo);if(interno)organizacion.exigirPermiso(correo,"ACREDITAR_PAGO");String hash=huella(quote,in);
        if(replay(in.operacion(),"DESCARTAR",hash,a))return leer(q,a,correo,interno);long intento=intentoPendiente(q,in.intento());texto(in.motivo());
        long e=evento(in.operacion(),q.id(),a,"DESCARTAR",hash,in.motivo());jdbc.update("INSERT INTO lamontana.resolucion_intento_pago(id_intento_pago,id_evento,resultado) VALUES (?,?,'DESCARTADO')",intento,e);
        cobro.movimiento(q.id(),in.operacion(),a.id(),"DESCARTAR",in.motivo());
        return leer(q,a,correo,interno);
    }
    /** Exact outstanding cash at handover; uses the accepted and historical payment rules. */
    @Transactional(readOnly=true) public String bloqueoSaldoEfectivo(UUID quote,String correo){
        return bloqueoSaldoEfectivo(quote,correo,null);
    }
    @Transactional(readOnly=true) public String bloqueoSaldoEfectivo(UUID quote,String correo,UUID retiro){
        return bloqueoSaldo(quote,correo,retiro,MedioPago.EFECTIVO);
    }
    @Transactional(readOnly=true) public String bloqueoSaldo(UUID quote,String correo,MedioPago medio){
        return bloqueoSaldo(quote,correo,null,medio);
    }
    private String bloqueoSaldo(UUID quote,String correo,UUID retiro,MedioPago medio){
        var a=actor(correo,true);var q=autorizar(quote,a,correo,retiro);organizacion.exigirPermiso(correo,permiso(medio));
        if(!admite(q,medio))return medio==MedioPago.EFECTIVO?"Esta oferta no admite efectivo. Continuá desde cobros.":"Esta oferta no admite transferencia.";
        BigDecimal pendiente=new BigDecimal(q.datos().total()).subtract(cobertura.acreditado(q.id(),List.of(MedioPago.values())));
        if(pendiente.signum()<=0)return "El pedido ya no tiene saldo pendiente.";
        var c=q.datos().condiciones();BigDecimal maximo=topeMedios(q,medio,c.pagoPrevioRequerido(),c.senaRequerida(),c.mediosAcreditacion());
        var actual=condicionesFinales(q);if(actual!=null)maximo=maximo.min(topeMedios(q,medio,actual.pagoPrevioRequerido(),actual.senaRequerida(),actual.mediosAcreditacion()));
        return maximo.compareTo(pendiente)<0?"El anticipo pendiente requiere otro medio. Resolvelo desde cobros antes de entregar.":null;
    }
    @Transactional public Vista vistaRetiro(UUID quote,String correo,UUID sucursal){
        var a=actor(correo,true);var q=autorizar(quote,a,correo,sucursal);
        return leer(q,a,correo,true);
    }
    @Transactional public Vista recibirRetiro(UUID quote,Recibir in,String correo,UUID sucursal){
        exigir(sucursal!=null&&Boolean.TRUE.equals(in.aplicarAlPedido()),"El cobro debe aplicarse al pedido retirado.");
        return recibir(quote,in,correo,sucursal,null,null);
    }
    @Transactional public Vista recibir(UUID quote,Recibir in,String correo){
        return recibir(quote,in,correo,null,null,null);
    }
    @Transactional public void recibirEfectivoRetiro(UUID quote,Recibir in,String correo,UUID sucursal){
        exigir(sucursal!=null&&in.medio()==MedioPago.EFECTIVO&&in.intento()==null&&Boolean.TRUE.equals(in.aplicarAlPedido()),"El cobro de retiro debe ser en efectivo y aplicarse a este pedido.");
        recibir(quote,in,correo,sucursal,null,null);
    }
    @Transactional public Vista recibirEnPunto(UUID quote,Recibir in,String correo,DestinoCobro destino,String punto){
        if(ar.com.lamontana.puntos.CuentaPuntoAcceso.punto(jdbc,correo)==null)
            throw error(HttpStatus.FORBIDDEN,"El cobro debe registrarse desde la cuenta del punto.");
        if(in.medio()==MedioPago.TRANSFERENCIA){
            throw conflicto("Informá la transferencia y verificá su acreditación antes de entregar.");
        }else{
            exigir(destino==null||destino==DestinoCobro.PUNTO_ENTREGA,"El efectivo se recibe en el punto de entrega.");
            destino=DestinoCobro.PUNTO_ENTREGA;
        }
        return recibir(quote,in,correo,null,destino,punto);
    }
    private Vista recibir(UUID quote,Recibir in,String correo,UUID retiro,DestinoCobro destino,String punto){
        exigir(in.medio()!=DIGITAL,"Los cobros de Mercado Pago se acreditan desde la pasarela.");
        bloquear();var a=actor(correo,true);var q=autorizar(quote,a,correo,retiro);organizacion.exigirPermiso(correo,permiso(in.medio()));String hash=huella(quote,destino!=null?List.of(in,destino):Boolean.TRUE.equals(in.aplicarAlPedido())?in:new RecepcionAnterior(in.operacion(),in.intento(),in.medio(),in.importe(),in.referencia(),in.recibidoEn(),in.verificado(),in.motivo()));
        if(replay(in.operacion(),"RECIBIR",hash,a))return leer(q,a,correo,true);
        if(retiro!=null&&!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.pedido_actual WHERE id_cotizacion=? AND estado='LISTO_PARA_ENTREGA' AND lamontana.estado_logistico(id_pedido) IN ('LISTO_RETIRO','DISPONIBLE_PUNTO'))",Boolean.class,q.id())))
            throw conflicto("El pedido todavía no está disponible para cobrar al retirar, o ya fue entregado.");
        exigir(in.verificado(),"Confirmá que verificaste el dinero efectivamente recibido.");BigDecimal importe=importe(in.importe());
        String referencia=in.referencia()==null||in.referencia().isBlank()?"Registro interno "+in.operacion():in.referencia().strip();
        String motivo=in.motivo()==null||in.motivo().isBlank()?"Recepción de "+dinero(importe)+" ARS por "+(in.medio()==MedioPago.EFECTIVO?"efectivo":"transferencia")+" confirmada por el responsable.":in.motivo().strip();
        Instant recibidoEn=in.recibidoEn()==null?clock.instant():in.recibidoEn();texto(referencia);texto(motivo);fecha(recibidoEn);
        exigir(q.aceptada()!=null,"El dinero debe vincularse a una cotización aceptada por su cliente, incluso si ya venció.");
        exigir(in.intento()==null||in.medio()==MedioPago.TRANSFERENCIA,"Una transferencia informada no puede convertirse en efectivo.");
        // Un hecho real tardío se registra con sus condiciones históricas, sin activar por sí mismo producción.
        exigir(admite(q,in.medio()),"El medio no corresponde a esta oferta ni a la configuración vigente.");
        Long intento=null;
        if(in.intento()!=null)intento=intentoPendiente(q,in.intento());
        else if(in.medio()==MedioPago.TRANSFERENCIA)
            intento=intentoDelCobro(q,importe,referencia);
        if(intento!=null){
            var instrucciones=jdbc.query("""
                SELECT i.uso,i.id_punto_entrega,pt.codigo,i.id_sucursal,ip.importe_informado,ip.referencia_informada,
                 coalesce(actual.habilitada AND actual.verifica_punto AND actual.instrucciones=i.instrucciones,false) puede_verificar,
                 coalesce((actual.habilitada AND actual.verifica_admin AND actual.instrucciones=i.instrucciones)
                   OR (i.habilitada AND i.verifica_admin AND (NOT actual.habilitada OR actual.instrucciones<>i.instrucciones)),false) verifica_admin
                FROM lamontana.aviso_punto av JOIN lamontana.instruccion_punto i ON i.operacion=av.instruccion
                JOIN lamontana.punto_entrega pt USING(id_punto_entrega) JOIN lamontana.intento_pago ip USING(id_intento_pago)
                LEFT JOIN lamontana.instruccion_punto_actual actual ON actual.id_punto_entrega=i.id_punto_entrega
                 AND actual.uso=i.uso AND actual.medio=i.medio AND actual.id_sucursal IS NOT DISTINCT FROM i.id_sucursal
                WHERE av.id_intento_pago=?
                """,(r,n)->new Object[]{r.getString(1),r.getLong(2),r.getString(3),r.getBigDecimal(5),r.getString(6),r.getBoolean(7),r.getBoolean(8)},intento);
            if(!instrucciones.isEmpty()){
                var info=instrucciones.get(0);
                boolean propia="COBRO_PUNTO".equals(info[0]);
                var cuentaPunto=ar.com.lamontana.puntos.CuentaPuntoAcceso.punto(jdbc,correo);
                if(cuentaPunto!=null && !(propia && cuentaPunto.equals(info[1]) && (boolean)info[5]) ||
                    cuentaPunto==null && propia && !a.rol().equals("ADMIN_ADMIN") ||
                    a.rol().equals("ADMIN_ADMIN") && !(boolean)info[6])
                    throw error(HttpStatus.FORBIDDEN,"Tu cuenta no puede verificar esta acreditación.");
                if(importe.compareTo((BigDecimal)info[3])!=0 || !referenciaNormalizada(referencia).equals(referenciaNormalizada((String)info[4])))
                    throw conflicto("El importe o la referencia difieren del aviso. Revisá la transferencia.");
                exigir(Boolean.TRUE.equals(in.aplicarAlPedido()),"Acreditá y aplicá la transferencia al pedido.");
                destino=propia?DestinoCobro.PUNTO_ENTREGA:DestinoCobro.SUCURSAL_ORIGEN;
                punto=(String)info[2];
            } else if(ar.com.lamontana.puntos.CuentaPuntoAcceso.punto(jdbc,correo)!=null && in.medio()==MedioPago.TRANSFERENCIA)
                throw conflicto("Primero informá la transferencia y su cuenta de destino.");
        } else if(ar.com.lamontana.puntos.CuentaPuntoAcceso.punto(jdbc,correo)!=null && in.medio()==MedioPago.TRANSFERENCIA)
            throw conflicto("Primero informá la transferencia y su cuenta de destino.");
        if(Boolean.TRUE.equals(in.aplicarAlPedido()))exigirSaldoLibre(q,importe);
        String clave=retiro!=null&&in.medio()==MedioPago.EFECTIVO
            ?in.medio().name()+":"+retiro+":"+huella(null,referenciaNormalizada(referencia)):clave(q,in.medio(),referencia);
        if(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.pago WHERE clave_referencia=?)",Boolean.class,clave))throw conflicto("Ese movimiento o recibo ya fue registrado. Consultá el pago existente.");
        String receptor=destino==null?null:destino==DestinoCobro.PUNTO_ENTREGA?punto:q.datos().sucursal().nombre();
        if(destino!=null)motivo="Cobro acreditado en "+receptor+". "+motivo;
        long e=evento(in.operacion(),q.id(),a,"RECIBIR",hash,motivo);UUID pago=UUID.randomUUID();
        if(intento!=null)jdbc.update("INSERT INTO lamontana.resolucion_intento_pago(id_intento_pago,id_evento,resultado) VALUES (?,?,'ACREDITADO')",intento,e);
        jdbc.update("INSERT INTO lamontana.pago(codigo_publico,id_cotizacion,id_intento_pago,id_evento,medio,importe,referencia,clave_referencia,recibido_en,destino_cobro_punto,nombre_destino_cobro,id_sucursal_receptora) VALUES (?,?,?,?,?,?,?,?,?,?,?,(SELECT id_sucursal FROM lamontana.sucursal WHERE codigo_publico=?))",pago,q.id(),intento,e,in.medio().name(),importe,referencia,clave,Timestamp.from(recibidoEn),destino==null?null:destino.name(),receptor,in.medio()==MedioPago.EFECTIVO?retiro:null);
        cobro.movimiento(q.id(),in.operacion(),a.id(),"RECIBIR",motivo);
        // Una confirmación, dos hechos auditables en la misma transacción. Nunca consume
        // más que el saldo/medio permitido, ni mueve fondos de otros pagos del cliente.
        if(Boolean.TRUE.equals(in.aplicarAlPedido())){
            var fondos=fondos(pago);BigDecimal aplicable=maximoAplicable(q,fondos,a,correo,true);
            if(aplicable.signum()>0){
                UUID operacionAplicar=UUID.nameUUIDFromBytes((in.operacion()+":aplicar").getBytes(StandardCharsets.UTF_8));
                return aplicar(quote,new Aplicar(operacionAplicar,pago,version(fondos),dinero(aplicable),"Aplicación del dinero recibido al saldo de este trabajo."),correo,retiro);
            }
        }
        return leer(q,a,correo,true);
    }
    @Transactional public Vista aplicar(UUID quote,Aplicar in,String correo){
        return aplicar(quote,in,correo,null);
    }
    private Vista aplicar(UUID quote,Aplicar in,String correo,UUID retiro){
        bloquear();var a=actor(correo,true);var q=autorizar(quote,a,correo,retiro);var p=fondos(in.pago());var origen=autorizar(codigo(p.origen()),a,correo,retiro);organizacion.exigirPermiso(correo,permiso(p.medio()));
        String hash=huella(quote,in);if(replay(in.operacion(),"APLICAR",hash,a))return leer(q,a,correo,true);version(p,in.version());
        exigir(q.cliente()==origen.cliente()&&descendiente(q.id(),p.origen()),"Sólo se puede aplicar a la misma cotización o a una sucesora de ese trabajo.");
        if(!admiteAplicacion(q)||q.aceptada()==null||!q.activa())throw conflicto("El destino debe ser una oferta vigente aceptada o un pedido confirmado, con sucursal activa.");
        BigDecimal cantidad=importe(in.importe());texto(in.motivo());var liberar=new ArrayList<Asignacion>();BigDecimal disponible=p.disponible();
        for(var asignacion:asignaciones(p.id()))if(asignacion.cotizacion()!=q.id()){
            var vieja=autorizar(asignacion.codigo(),a,correo);
            if(!puedeLiberarHacia(vieja,q))throw conflicto("El pago todavía cubre una oferta vigente, un pedido o una cotización ajena a esta sucesión.");
            liberar.add(asignacion);disponible=disponible.add(asignacion.neto());
        }
        if(cantidad.compareTo(disponible)>0)throw conflicto("El importe supera el dinero disponible después de las devoluciones y aplicaciones.");
        BigDecimal pendiente=new BigDecimal(q.datos().total()).subtract(cobertura.acreditado(q.id(),List.of(MedioPago.values())));
        if(cantidad.compareTo(pendiente)>0)throw conflicto("El importe supera el saldo de esta cotización. El excedente debe conservarse o devolverse.");
        exigirSaldoLibre(q,cantidad);
        reservarAnticipo(q,p.medio(),cantidad);
        long e=evento(in.operacion(),q.id(),a,"APLICAR",hash,in.motivo());
        for(var old:liberar)jdbc.update("INSERT INTO lamontana.liberacion_aplicacion_pago(id_aplicacion,id_evento,importe) VALUES (?,?,?)",old.id(),e,old.neto());
        jdbc.update("INSERT INTO lamontana.aplicacion_pago_cotizacion(id_pago,id_cotizacion,id_evento,importe) VALUES (?,?,?,?)",p.id(),q.id(),e,cantidad);
        cobro.movimiento(q.id(),in.operacion(),a.id(),"APLICAR",in.motivo());
        return leer(q,a,correo,true);
    }
    private record DevolucionAnterior(UUID operacion,UUID pago,long version,MedioPago medio,String importe,String referencia,Instant devueltoEn,boolean verificado,String motivo){}
    @Transactional public Vista devolver(UUID quote,Devolver in,String correo){
        bloquear();var a=actor(correo,true);var q=autorizar(quote,a,correo);var p=fondos(in.pago());var origen=autorizar(codigo(p.origen()),a,correo);organizacion.exigirPermiso(correo,"REGISTRAR_DEVOLUCION");
        exigir(q.cliente()==origen.cliente()&&descendiente(q.id(),p.origen()),"El pago no pertenece a esta cotización ni a sus predecesoras.");String hash=huella(quote,in.fondosDelPunto()==null?new DevolucionAnterior(in.operacion(),in.pago(),in.version(),in.medio(),in.importe(),in.referencia(),in.devueltoEn(),in.verificado(),in.motivo()):in);
        if(replay(in.operacion(),"DEVOLVER",hash,a))return leer(q,a,correo,true);version(p,in.version());
        exigir(in.medio()!=DIGITAL,"Seleccioná efectivo o transferencia para registrar una devolución manual.");
        exigir(in.verificado(),"Confirmá la devolución efectivamente realizada.");BigDecimal cantidad=importe(in.importe());texto(in.motivo());texto(in.referencia());fecha(in.devueltoEn());
        if(in.devueltoEn().isBefore(jdbc.queryForObject("SELECT recibido_en FROM lamontana.pago WHERE id_pago=?",Timestamp.class,p.id()).toInstant()))throw conflicto("La devolución no puede ser anterior al cobro.");
        if(cantidad.compareTo(saldoReembolso(p))>0)throw conflicto("El importe supera el dinero que todavía puede devolverse.");
        String clave=clave(origen,in.medio(),in.referencia());if(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.reembolso WHERE clave_referencia=?)",Boolean.class,clave))throw conflicto("Esa devolución ya fue registrada.");
        var asignaciones=asignaciones(p.id());for(var asignacion:asignaciones)autorizar(asignacion.codigo(),a,correo);
        if(cantidad.compareTo(p.disponible())>0&&asignaciones.stream().anyMatch(x->pedidoCerrado(oferta(x.codigo()))))throw conflicto("El pedido está cerrado. Sólo se puede devolver dinero no aplicado; la corrección administrativa de un cierre está en construcción.");
        Long pagador=null;
        if(Boolean.TRUE.equals(in.fondosDelPunto())){
            pagador=jdbc.query("SELECT m.id_punto_entrega FROM lamontana.movimiento_punto m JOIN lamontana.saldo_punto s USING(id_punto_entrega) WHERE m.codigo=? AND m.tipo='COBRO' AND s.pendiente-s.reservado>=?",
                (r,n)->r.getLong(1),in.pago(),cantidad).stream().findFirst().orElseThrow(()->conflicto("El punto no dispone de fondos libres para esa devolución."));
        }
        long e=evento(in.operacion(),q.id(),a,"DEVOLVER",hash,in.motivo());long id=jdbc.queryForObject("INSERT INTO lamontana.reembolso(codigo_publico,id_pago,id_evento,importe,medio,referencia,clave_referencia,devuelto_en,id_punto_pagador) VALUES (?,?,?,?,?,?,?,?,?) RETURNING id_reembolso",Long.class,UUID.randomUUID(),p.id(),e,cantidad,in.medio().name(),in.referencia().strip(),clave,Timestamp.from(in.devueltoEn()),pagador);
        descontarAplicaciones(id,cantidad,p,asignaciones);
        cobro.movimiento(q.id(),in.operacion(),a.id(),"DEVOLVER",in.motivo());
        return leer(q,a,correo,true);
    }
    public record EstadoDigital(String concepto,String importe,String estado,String revision,String comision,String neto,UUID operacion,String referencia,boolean conciliable) {}
    private static final MedioPago DIGITAL=MedioPago.MERCADO_PAGO;

    private boolean ofertadoDigital(Oferta q){
        return q.datos().medioPago()==DIGITAL || q.datos().mediosGenerales()!=null && q.datos().mediosGenerales().contains(DIGITAL)
            || q.datos().condiciones().mediosAcreditacion().contains(DIGITAL);
    }
    void autorizarIntento(UUID quote,String correo,boolean interno){
        autorizar(quote,actor(correo,interno),correo);
        if(interno)permisoFinanciero(correo);
    }
    private BigDecimal saldoLibre(Oferta q){
        BigDecimal aplicado=cobertura.acreditado(q.id(),List.of(MedioPago.values()));
        BigDecimal reservado=jdbc.queryForObject("SELECT coalesce(sum(importe),0) FROM lamontana.mp_reserva_cobro WHERE cotizacion=?",BigDecimal.class,q.codigo());
        return new BigDecimal(q.datos().total()).subtract(aplicado).subtract(reservado).max(BigDecimal.ZERO);
    }
    private void exigirSaldoLibre(Oferta q,BigDecimal monto){
        if(monto.compareTo(saldoLibre(q))>0)throw conflicto("El importe supera el saldo libre. Verificá los pagos y cancelá cualquier enlace superpuesto antes de cobrar.");
    }
    BigDecimal importeCheckout(UUID quote,String correo,String concepto){
        bloquear();
        var q=autorizar(quote,actor(correo,false),correo);
        if(!ofertadoDigital(q)||q.aceptada()==null||!q.activa()||!admiteAplicacion(q))throw conflicto("La oferta ya no admite un pago digital.");
        cobro.exigirInformable(q.id());
        BigDecimal saldo=topeDigital(q);
        if("SENA".equals(concepto)){
            var c=q.datos().condiciones();
            BigDecimal faltante=BigDecimal.ZERO;
            if(c.mediosAcreditacion().contains(DIGITAL))faltante=new BigDecimal(c.pagoPrevioRequerido()).add(new BigDecimal(c.senaRequerida())).subtract(cobertura.acreditado(q.id(),c.mediosAcreditacion()));
            var actual=condicionesFinales(q);
            if(actual!=null&&actual.mediosAcreditacion().contains(DIGITAL))faltante=faltante.max(new BigDecimal(actual.pagoPrevioRequerido()).add(new BigDecimal(actual.senaRequerida())).subtract(cobertura.acreditado(q.id(),actual.mediosAcreditacion())));
            saldo=saldo.min(faltante);
        }else exigir("PARCIAL".equals(concepto)||"SALDO".equals(concepto),"Elegí seña o saldo total.");
        if(saldo.signum()<=0)throw conflicto("No hay importe pendiente para este concepto.");
        return saldo.setScale(2);
    }
    private BigDecimal topeDigital(Oferta q){
        var saldo=new BigDecimal(q.datos().total()).subtract(cobertura.acreditado(q.id(),List.of(MedioPago.values())));
        var c=q.datos().condiciones();
        saldo=saldo.min(topeMedios(q,DIGITAL,c.pagoPrevioRequerido(),c.senaRequerida(),c.mediosAcreditacion()));
        var actual=condicionesFinales(q);
        if(actual!=null)saldo=saldo.min(topeMedios(q,DIGITAL,actual.pagoPrevioRequerido(),actual.senaRequerida(),actual.mediosAcreditacion()));
        return saldo.max(BigDecimal.ZERO);
    }
    BigDecimal saldoReembolso(UUID pago){return saldoReembolso(fondos(pago));}
    private BigDecimal saldoReembolso(Fondos p){return saldoReembolso(p,true);}
    private BigDecimal saldoReembolso(Fondos p,boolean bloquearDisputa){
        BigDecimal saldo=p.importe().subtract(p.devuelto());
        if(asignaciones(p.id()).stream().anyMatch(x->pedidoCerrado(oferta(x.codigo()))))saldo=saldo.min(p.disponible());
        if(p.medio()!=DIGITAL)return saldo;
        if(bloquearDisputa&&jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.mp_orden WHERE pago=? AND contracargo IS NOT NULL)",Boolean.class,p.codigo()))return BigDecimal.ZERO;
        BigDecimal reservas=jdbc.queryForObject("""
            SELECT coalesce(sum(d.importe),0) FROM lamontana.mp_orden o JOIN lamontana.mp_devolucion d ON d.orden=o.id
            WHERE o.pago=? AND NOT EXISTS(SELECT 1 FROM lamontana.reembolso r WHERE r.codigo_publico=d.id) AND d.estado IN ('RESERVADA','ENVIANDO','EN_REVISION','FECHA_PENDIENTE')
            """,BigDecimal.class,p.codigo());
        return saldo.subtract(reservas).max(BigDecimal.ZERO);
    }
    private long eventoDigital(UUID op,Oferta q,String tipo,String motivo,String correo){
        return jdbc.queryForObject("""
            INSERT INTO lamontana.evento_financiero(id_operacion,id_cotizacion,id_actor,actor_nombre,actor_rol,tipo,huella,motivo)
            SELECT ?,?,u.id_usuario,coalesce(u.nombre||' '||u.apellido,'Mercado Pago'),coalesce(r.codigo,'PASARELA'),?,?,?
            FROM (VALUES(1)) v(x) LEFT JOIN lamontana.usuario u ON u.correo=? LEFT JOIN lamontana.rol r USING(id_rol) RETURNING id_evento
            """,Long.class,op,q.id(),tipo,huella(q.codigo(),op),motivo,correo);
    }
    boolean acreditarDigital(UUID quote,UUID pago,BigDecimal monto,String referencia,Instant fecha){
        var q=oferta(quote);
        long e=eventoDigital(pago,q,"RECIBIR","Cobro confirmado por Mercado Pago.",null);
        long id=jdbc.queryForObject("INSERT INTO lamontana.pago(codigo_publico,id_cotizacion,id_evento,medio,importe,referencia,clave_referencia,recibido_en) VALUES (?,?,?,'MERCADO_PAGO',?,?,?,?) RETURNING id_pago",Long.class,pago,q.id(),e,monto,referencia,"MP:"+referencia,Timestamp.from(fecha));
        cobro.movimiento(q.id(),pago,null,"RECIBIR","Cobro online confirmado.");
        BigDecimal aplicar=q.aceptada()!=null&&q.activa()&&admiteAplicacion(q)?monto.min(topeDigital(q)):BigDecimal.ZERO;
        if(aplicar.signum()>0){
            UUID op=UUID.randomUUID(); String motivo="Aplicación automática del cobro iniciado por el cliente.";
            long evento=eventoDigital(op,q,"APLICAR",motivo,null);
            jdbc.update("INSERT INTO lamontana.aplicacion_pago_cotizacion(id_pago,id_cotizacion,id_evento,importe) VALUES (?,?,?,?)",id,q.id(),evento,aplicar);
            cobro.movimiento(q.id(),op,null,"APLICAR",motivo);
        }
        return aplicar.compareTo(monto)==0;
    }
    boolean asentarDevolucionDigital(UUID pago,UUID operacion,String referencia,BigDecimal cantidad,String motivo,String correo,Instant fecha,boolean contracargo){
        var p=fondos(pago);var q=oferta(codigo(p.origen()));
        if(cantidad.compareTo(saldoReembolso(p,!contracargo))>0)return false;
        long evento=eventoDigital(operacion,q,"DEVOLVER",motivo,correo);
        long id=jdbc.queryForObject("INSERT INTO lamontana.reembolso(codigo_publico,id_pago,id_evento,importe,medio,referencia,clave_referencia,devuelto_en) VALUES (?,?,?,?,'MERCADO_PAGO',?,?,?) RETURNING id_reembolso",
            Long.class,operacion,p.id(),evento,cantidad,referencia,"MP:"+referencia,fecha==null?null:Timestamp.from(fecha));
        descontarAplicaciones(id,cantidad,p,asignaciones(p.id()));
        cobro.movimiento(q.id(),operacion,null,"DEVOLVER",motivo);
        return true;
    }
    private void descontarAplicaciones(long id,BigDecimal cantidad,Fondos p,List<Asignacion> asignaciones){
        BigDecimal restante=cantidad.subtract(p.disponible());
        for(var a:asignaciones){
            if(restante.signum()<=0)break;
            var parte=restante.min(a.neto());
            jdbc.update("INSERT INTO lamontana.reembolso_aplicacion(id_reembolso,id_aplicacion,importe) VALUES (?,?,?)",id,a.id(),parte);
            restante=restante.subtract(parte);
        }
    }
    private void reservarAnticipo(Oferta q,MedioPago medio,BigDecimal cantidad){
        var ofrecida=q.datos().condiciones();
        reservarMedios(q,medio,cantidad,ofrecida.pagoPrevioRequerido(),ofrecida.senaRequerida(),ofrecida.mediosAcreditacion());
        var actual=condicionesFinales(q);if(actual!=null){reservarMedios(q,medio,cantidad,actual.pagoPrevioRequerido(),actual.senaRequerida(),actual.mediosAcreditacion());}
    }
    private void reservarMedios(Oferta q,MedioPago medio,BigDecimal cantidad,String previo,String sena,List<MedioPago> admitidos){
        BigDecimal anticipo=new BigDecimal(previo).add(new BigDecimal(sena));if(anticipo.signum()==0||admitidos.contains(medio))return;
        var otros=Arrays.stream(MedioPago.values()).filter(m->!admitidos.contains(m)).toList();
        if(cobertura.acreditado(q.id(),otros).add(cantidad).compareTo(new BigDecimal(q.datos().total()).subtract(anticipo))>0)
            throw conflicto("Este medio sólo puede cubrir el saldo posterior al anticipo. Conservá o devolvé el excedente; el anticipo requiere los medios configurados.");
    }
    private Vista leer(Oferta q,Actor a,String correo,boolean interno){
        boolean terminado=pedidoFinalizado(q),sustituida=cotizacionSustituida(q),cerrado=pedidoCerrado(q);
        if(interno)permisoFinanciero(correo);var permisos=interno?organizacion.contexto(correo).permisos():List.<String>of();
        var asignado=cobertura.acreditado(q.id(),List.of(MedioPago.values()));var c=q.datos().condiciones();String anticipo=dinero(new BigDecimal(c.pagoPrevioRequerido()).add(new BigDecimal(c.senaRequerida())));
        var actual=condicionesFinales(q);
        var intentos=jdbc.query("SELECT i.*,(SELECT ins.uso||' · '||coalesce(sc.nombre,pt.codigo)||' · '||ins.instrucciones FROM lamontana.aviso_punto av JOIN lamontana.instruccion_punto ins ON ins.operacion=av.instruccion JOIN lamontana.punto_entrega pt USING(id_punto_entrega) LEFT JOIN lamontana.sucursal sc USING(id_sucursal) WHERE av.id_intento_pago=i.id_intento_pago) cuenta_destino,c.codigo_publico AS cotizacion,e.fecha,coalesce(r.resultado,'PENDIENTE') AS estado FROM lamontana.intento_pago i JOIN lamontana.cotizacion c USING(id_cotizacion) JOIN lamontana.evento_financiero e USING(id_evento) LEFT JOIN lamontana.resolucion_intento_pago r USING(id_intento_pago) WHERE i.id_cotizacion=? ORDER BY i.id_intento_pago DESC LIMIT 100",(r,n)->new Intento(r.getObject("codigo_publico",UUID.class),r.getObject("cotizacion",UUID.class),r.getBigDecimal("importe_informado").toPlainString(),r.getString("referencia_informada"),r.getString("estado"),r.getTimestamp("fecha").toInstant(),r.getString("cuenta_destino")),q.id());
        var pagos=new ArrayList<Pago>();var ids=jdbc.query("SELECT p.codigo_publico FROM lamontana.pago p WHERE lamontana.cotizacion_descendiente(?,p.id_cotizacion) ORDER BY p.id_pago",(r,n)->r.getObject(1,UUID.class),q.id());
        for(var id:ids){var p=fondos(id);var origen=oferta(codigo(p.origen()));if(interno&&!acceso(origen,a,correo))continue;
            var apps=jdbc.query("SELECT c.codigo_publico,c.id_cotizacion,a.importe,a.neto,e.fecha,e.motivo FROM lamontana.aplicacion_pago_neta a JOIN lamontana.cotizacion c USING(id_cotizacion) JOIN lamontana.evento_financiero e USING(id_evento) WHERE a.id_pago=? ORDER BY a.id_aplicacion",(r,n)->new Aplicacion(r.getObject(1,UUID.class),r.getLong(2),r.getBigDecimal(3).toPlainString(),r.getBigDecimal(4).toPlainString(),r.getTimestamp(5).toInstant(),r.getString(6)),p.id());
            var dev=jdbc.query("SELECT r.*,coalesce(r.devuelto_en,d.fecha_efectiva) AS fecha_libro,e.motivo FROM lamontana.reembolso r LEFT JOIN lamontana.mp_devolucion d ON d.id=r.codigo_publico JOIN lamontana.evento_financiero e USING(id_evento) WHERE r.id_pago=? ORDER BY r.id_reembolso",(r,n)->new Devolucion(r.getObject("codigo_publico",UUID.class),r.getBigDecimal("importe").toPlainString(),r.getString("medio"),r.getString("referencia"),r.getTimestamp("fecha_libro")==null?null:r.getTimestamp("fecha_libro").toInstant(),r.getString("motivo")),p.id());
            BigDecimal maximo=maximoAplicable(q,p,a,correo,interno);
            boolean puedeDevolver=interno&&permisos.contains("REGISTRAR_DEVOLUCION")&&p.importe().compareTo(p.devuelto())>0&&asignaciones(p.id()).stream().allMatch(x->acceso(oferta(x.codigo()),a,correo))&&(p.disponible().signum()>0||asignaciones(p.id()).stream().noneMatch(x->pedidoCerrado(oferta(x.codigo()))));
            var pago=jdbc.queryForObject("SELECT referencia,recibido_en,destino_cobro_punto,nombre_destino_cobro FROM lamontana.pago WHERE id_pago=?",(r,n)->new Pago(p.codigo(),origen.codigo(),origen.id(),origen.datos().sucursal().nombre(),p.medio().name(),dinero(p.importe()),r.getString(1),r.getTimestamp(2).toInstant(),dinero(p.aplicado()),dinero(p.devuelto()),dinero(p.disponible()),dinero(maximo),version(p),apps.stream().filter(v->!interno||acceso(oferta(v.cotizacion()),a,correo)).toList(),dev,maximo.signum()>0,puedeDevolver,dinero(saldoReembolso(p)),interno&&p.medio()==DIGITAL&&a.rol().equals("ADMIN_ADMIN")&&Boolean.FALSE.equals(jdbc.queryForObject("SELECT es_soporte FROM lamontana.usuario WHERE id_usuario=?",Boolean.class,a.id())),r.getString(3)==null?null:new CobroEnPunto(DestinoCobro.valueOf(r.getString(3)),r.getString(4))),p.id());pagos.add(pago);
        }
        // Sólo predecesoras/sucesoras financieras del trabajo. Los borradores internos
        // reemplazados durante el checkout siguen siendo privados y no admiten pagos.
        var relacionadas=jdbc.query("SELECT codigo_publico FROM lamontana.cotizacion WHERE id_cotizacion<>? AND (id_preparacion_interna IS NULL OR estado='CONFIRMADA') AND (lamontana.cotizacion_descendiente(id_cotizacion,?) OR lamontana.cotizacion_descendiente(?,id_cotizacion)) ORDER BY id_cotizacion",(r,n)->r.getObject(1,UUID.class),q.id(),q.id(),q.id()).stream().map(this::oferta).filter(o->!interno||acceso(o,a,correo)).map(o->new OfertaRelacionada(o.codigo(),o.id(),o.datos().total(),estado(o.estado(),o.vence()),o.aceptada()!=null,o.datos().sucursal().nombre())).toList();
        var eventos=jdbc.query("""
            SELECT e.tipo,e.actor_nombre,e.actor_rol,e.fecha,e.motivo,
              coalesce(p.importe,ap.importe,re.importe,i.importe_informado) AS importe,
              coalesce(p.medio,pa.medio,re.medio,CASE WHEN i.id_intento_pago IS NOT NULL THEN 'TRANSFERENCIA' END) AS medio,
              coalesce(p.referencia,pa.referencia,re.referencia,i.referencia_informada) AS referencia,
              coalesce(p.recibido_en,re.devuelto_en,(SELECT fecha_efectiva FROM lamontana.mp_devolucion d WHERE d.id=re.codigo_publico)) AS movimiento_en
            FROM lamontana.evento_financiero e
            LEFT JOIN lamontana.pago p ON p.id_evento=e.id_evento
            LEFT JOIN lamontana.aplicacion_pago_cotizacion ap ON ap.id_evento=e.id_evento
            LEFT JOIN lamontana.pago pa ON pa.id_pago=ap.id_pago
            LEFT JOIN lamontana.reembolso re ON re.id_evento=e.id_evento
            LEFT JOIN lamontana.resolucion_intento_pago ri ON ri.id_evento=e.id_evento
            LEFT JOIN lamontana.intento_pago i ON i.id_evento=e.id_evento OR i.id_intento_pago=ri.id_intento_pago
            WHERE e.id_cotizacion=? ORDER BY e.id_evento DESC LIMIT 100
            """,(r,n)->new Evento(r.getString(1),r.getString(2),r.getString(3),r.getTimestamp(4).toInstant(),r.getString(5),r.getString(6),r.getString(7),r.getString(8),r.getTimestamp(9)==null?null:r.getTimestamp(9).toInstant()),q.id());
        String cliente=jdbc.queryForObject("SELECT nombre FROM lamontana.destinatario_cotizacion WHERE id_cotizacion=?",String.class,q.id());
        var ambientes=origenPublico.isBlank()?List.<Boolean>of():jdbc.query("SELECT produccion FROM lamontana.mp_cuenta WHERE actual AND activa AND origen=?",(rs,n)->rs.getBoolean(1),origenPublico);
        var digitales=jdbc.query("""
            SELECT concepto,importe,estado,CASE WHEN restaurada THEN concat_ws(' · ','Revisión manual por restauración',revision) ELSE revision END,comision,neto,id,remota,false,creada FROM lamontana.mp_orden WHERE cotizacion=?
            UNION ALL SELECT 'DEVOLUCION',d.importe,d.estado,CASE WHEN d.restaurada THEN 'Revisión manual por restauración' END,null,null,d.id,d.remota,(d.actor IS NOT NULL AND d.estado IN ('RESERVADA','ENVIANDO','EN_REVISION') OR d.estado='FECHA_PENDIENTE'),d.creada FROM lamontana.mp_devolucion d
            JOIN lamontana.mp_orden o ON d.orden=o.id WHERE o.cotizacion=? ORDER BY creada DESC LIMIT 30
            """,(rs,n)->new EstadoDigital(rs.getString(1),rs.getBigDecimal(2).toPlainString(),rs.getString(3),interno?rs.getString(4):null,interno?rs.getString(5):null,interno?rs.getString(6):null,rs.getObject(7,UUID.class),rs.getString(8),rs.getBoolean(9)&&interno&&a.rol().equals("ADMIN_ADMIN")&&Boolean.FALSE.equals(jdbc.queryForObject("SELECT es_soporte FROM lamontana.usuario WHERE id_usuario=?",Boolean.class,a.id()))),q.codigo(),q.codigo());
        return new Vista(q.codigo(),q.id(),cliente,q.datos().sucursal().nombre(),estado(q.estado(),q.vence()),q.aceptada()!=null,q.datos().total(),dinero(asignado),(terminado||sustituida)?"0.00":dinero(new BigDecimal(q.datos().total()).subtract(asignado)),anticipo,dinero(cobertura.acreditado(q.id(),c.mediosAcreditacion())),actual==null?null:dinero(new BigDecimal(actual.pagoPrevioRequerido()).add(new BigDecimal(actual.senaRequerida()))),actual==null?null:dinero(cobertura.acreditado(q.id(),actual.mediosAcreditacion())),actual==null?List.of():actual.mediosAcreditacion(),!terminado&&!sustituida&&!cerrado&&!interno&&asignado.compareTo(new BigDecimal(q.datos().total()))<0&&q.aceptada()!=null&&admite(q,MedioPago.TRANSFERENCIA)&&(cobro.pedido(q.id())==null||cobro.vista(cobro.pedido(q.id()),false)==null||cobro.vista(cobro.pedido(q.id()),false).puedeInformar()),Arrays.stream(MedioPago.values()).filter(m->admite(q,m)).toList(),permisos,intentos,pagos,relacionadas,eventos,terminado,sustituida,cerrado,!interno&&!ambientes.isEmpty()&&ofertadoDigital(q)&&q.aceptada()!=null&&q.activa()&&admiteAplicacion(q)&&asignado.compareTo(new BigDecimal(q.datos().total()))<0,!ambientes.isEmpty()&&!ambientes.get(0),digitales,cobro.pedido(q.id())==null?null:cobro.vista(cobro.pedido(q.id()),a.rol().equals("ADMIN_ADMIN")));
    }
    private BigDecimal maximoAplicable(Oferta q,Fondos p,Actor a,String correo,boolean interno){
        if(!interno||!organizacion.contexto(correo).permisos().contains(permiso(p.medio()))||!admiteAplicacion(q)||q.aceptada()==null||!q.activa())return BigDecimal.ZERO;
        BigDecimal disponible=p.disponible();for(var x:asignaciones(p.id()))if(x.cotizacion()!=q.id()){
            var origen=oferta(x.codigo());if(!acceso(origen,a,correo)||!puedeLiberarHacia(origen,q))return BigDecimal.ZERO;disponible=disponible.add(x.neto());
        }
        BigDecimal pendiente=saldoLibre(q);
        var c=q.datos().condiciones();BigDecimal maximo=disponible.min(pendiente).min(topeMedios(q,p.medio(),c.pagoPrevioRequerido(),c.senaRequerida(),c.mediosAcreditacion()));
        var actual=condicionesFinales(q);if(actual!=null){maximo=maximo.min(topeMedios(q,p.medio(),actual.pagoPrevioRequerido(),actual.senaRequerida(),actual.mediosAcreditacion()));}
        return maximo.max(BigDecimal.ZERO);
    }
    private BigDecimal topeMedios(Oferta q,MedioPago medio,String previo,String sena,List<MedioPago> admitidos){
        BigDecimal total=new BigDecimal(q.datos().total()),anticipo=new BigDecimal(previo).add(new BigDecimal(sena));if(anticipo.signum()==0||admitidos.contains(medio))return total;
        return total.subtract(anticipo).subtract(cobertura.acreditado(q.id(),Arrays.stream(MedioPago.values()).filter(m->!admitidos.contains(m)).toList())).max(BigDecimal.ZERO);
    }
    private Actor actor(String correo,boolean interno){var rows=jdbc.query("SELECT u.id_usuario,u.nombre||' '||u.apellido,r.codigo FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol) WHERE lower(u.correo)=lower(?) AND u.estado='ACTIVO' AND r.activo",(r,n)->new Actor(r.getLong(1),r.getString(2),r.getString(3)),correo);if(rows.isEmpty())throw error(HttpStatus.FORBIDDEN,"La cuenta no está activa.");var a=rows.get(0);if(interno?!List.of("ADMIN_ADMIN","EMPLEADO").contains(a.rol()):!a.rol().equals("CLIENTE"))throw error(HttpStatus.FORBIDDEN,"La cuenta no tiene acceso a esta operación.");return a;}
    private Oferta autorizar(UUID quote,Actor a,String correo){var q=oferta(quote);if(a.rol().equals("CLIENTE")){if(q.cliente()!=a.id())throw error(HttpStatus.NOT_FOUND,"La cotización no está disponible.");}else{permisoFinanciero(correo);if(!acceso(q,a,correo))throw error(HttpStatus.FORBIDDEN,"No tenés acceso a las finanzas de esta sucursal.");}return q;}
    private Oferta autorizar(UUID quote,Actor a,String correo,UUID retiro){
        if(retiro==null)return autorizar(quote,a,correo);
        organizacion.exigirPermiso(correo,"GESTIONAR_ENTREGAS");
        organizacion.sucursalAutorizada(correo,retiro);
        var q=oferta(quote);
        boolean corresponde=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM lamontana.pedido_actual p
            JOIN LATERAL (SELECT modalidad,destino_publico,estado FROM lamontana.reserva_entrega r
              WHERE r.id_pedido=p.id_pedido ORDER BY id_reserva_entrega DESC LIMIT 1) r ON true
            WHERE p.id_cotizacion=? AND r.modalidad='RETIRO_SUCURSAL' AND r.destino_publico=? AND r.estado IN ('ACTIVA','CUMPLIDA'))
            """,Boolean.class,q.id(),retiro));
        if(!corresponde||!ar.com.lamontana.puntos.CuentaPuntoAcceso.cotizacion(jdbc,correo,quote))
            throw error(HttpStatus.FORBIDDEN,"El cobro no corresponde a un retiro activo de esta sucursal.");
        return q;
    }
    private boolean acceso(Oferta q,Actor a,String correo){if(!ar.com.lamontana.puntos.CuentaPuntoAcceso.cotizacion(jdbc,correo,q.codigo()))return false;return a.rol().equals("ADMIN_ADMIN")||organizacion.contexto(correo).sucursales().stream().anyMatch(s->s.codigoPublico().equals(q.sucursal()));}
    private void permisoFinanciero(String correo){if(organizacion.contexto(correo).permisos().stream().noneMatch(p->List.of("ACREDITAR_PAGO","REGISTRAR_COBRO","REGISTRAR_DEVOLUCION").contains(p)))throw error(HttpStatus.FORBIDDEN,"Se requiere un permiso financiero explícito.");}
    private Oferta oferta(UUID quote){var rows=jdbc.query("SELECT c.*,s.codigo_publico AS sucursal,s.estado AS sucursal_estado FROM lamontana.cotizacion c JOIN lamontana.sucursal s USING(id_sucursal) WHERE c.codigo_publico=? AND (c.id_preparacion_interna IS NULL OR c.estado='CONFIRMADA')",(r,n)->new Oferta(r.getLong("id_cotizacion"),quote,r.getLong("id_usuario_creador"),r.getObject("sucursal",UUID.class),r.getString("sucursal_estado").equals("ACTIVA"),r.getString("estado"),r.getTimestamp("vigente_hasta").toInstant(),r.getTimestamp("aceptada_en")==null?null:r.getTimestamp("aceptada_en").toInstant(),json.readValue(r.getString("oferta"),CotizacionService.Oferta.class)),quote);if(rows.isEmpty())throw error(HttpStatus.NOT_FOUND,"La cotización no está disponible.");return rows.get(0);}
    private Fondos fondos(UUID pago){var rows=jdbc.query("SELECT * FROM lamontana.pago_disponible WHERE codigo_publico=?",(r,n)->new Fondos(r.getLong("id_pago"),pago,r.getLong("id_cotizacion"),MedioPago.valueOf(r.getString("medio")),r.getBigDecimal("importe"),r.getBigDecimal("devuelto"),r.getBigDecimal("aplicado"),r.getBigDecimal("disponible")),pago);if(rows.isEmpty())throw error(HttpStatus.NOT_FOUND,"El pago no está disponible.");return rows.get(0);}
    private List<Asignacion> asignaciones(long pago){return jdbc.query("SELECT a.id_aplicacion,a.id_cotizacion,c.codigo_publico,a.neto FROM lamontana.aplicacion_pago_neta a JOIN lamontana.cotizacion c USING(id_cotizacion) WHERE a.id_pago=? AND a.neto>0 ORDER BY a.id_aplicacion DESC",(r,n)->new Asignacion(r.getLong(1),r.getLong(2),r.getObject(3,UUID.class),r.getBigDecimal(4)),pago);}
    private UUID codigo(long id){return jdbc.queryForObject("SELECT codigo_publico FROM lamontana.cotizacion WHERE id_cotizacion=?",UUID.class,id);}
    private boolean descendiente(long destino,long origen){return jdbc.queryForObject("SELECT lamontana.cotizacion_descendiente(?,?)",Boolean.class,destino,origen);}
    private long intentoPendiente(Oferta q,UUID id){var ids=jdbc.query("SELECT i.id_intento_pago FROM lamontana.intento_pago i LEFT JOIN lamontana.resolucion_intento_pago r USING(id_intento_pago) WHERE i.codigo_publico=? AND i.id_cotizacion=? AND r.id_intento_pago IS NULL",(r,n)->r.getLong(1),id,q.id());if(ids.isEmpty())throw conflicto("La transferencia no está pendiente en esta cotización. Consultá el resultado guardado.");return ids.get(0);}
    private long version(Fondos p){return jdbc.queryForObject("SELECT count(*) FROM (SELECT id_evento FROM lamontana.pago WHERE id_pago=? UNION SELECT id_evento FROM lamontana.aplicacion_pago_cotizacion WHERE id_pago=? UNION SELECT id_evento FROM lamontana.reembolso WHERE id_pago=?) e",Long.class,p.id(),p.id(),p.id());}
    private void version(Fondos p,long version){if(version(p)!=version)throw conflicto("El pago cambió. Actualizá sus aplicaciones y devoluciones antes de continuar.");}
    private boolean replay(UUID op,String tipo,String hash,Actor a){var rows=jdbc.query("SELECT tipo,huella,id_actor FROM lamontana.evento_financiero WHERE id_operacion=?",(r,n)->new Object[]{r.getString(1),r.getString(2),r.getLong(3)},op);if(rows.isEmpty())return false;var r=rows.get(0);if(!tipo.equals(r[0])||!hash.equals(r[1])||a.id()!=(long)r[2])throw conflicto("La operación ya fue utilizada con otros datos.");return true;}
    private long evento(UUID op,long quote,Actor a,String tipo,String hash,String motivo){return jdbc.queryForObject("INSERT INTO lamontana.evento_financiero(id_operacion,id_cotizacion,id_actor,actor_nombre,actor_rol,tipo,huella,motivo) VALUES (?,?,?,?,?,?,?,?) RETURNING id_evento",Long.class,op,quote,a.id(),a.nombre(),a.rol(),tipo,hash,motivo.strip());}
    private boolean admite(Oferta q,MedioPago medio){if(medio==DIGITAL)return ofertadoDigital(q);var finalizadas=condicionesFinales(q);return q.datos().medioPago()==medio||q.datos().mediosGenerales()!=null&&q.datos().mediosGenerales().contains(medio)||q.datos().condiciones().mediosAcreditacion().contains(medio)||finalizadas!=null&&(finalizadas.mediosGenerales().contains(medio)||finalizadas.mediosAcreditacion().contains(medio));}
    private Long intentoDelCobro(Oferta q,BigDecimal importe,String referencia){
        String normalizada=referenciaNormalizada(referencia);
        var ids=jdbc.query("""
            SELECT i.id_intento_pago,i.referencia_informada FROM lamontana.intento_pago i
            LEFT JOIN lamontana.resolucion_intento_pago r USING(id_intento_pago)
            WHERE i.id_cotizacion=? AND i.importe_informado=? AND r.id_intento_pago IS NULL
            """,(r,n)->Map.entry(r.getLong(1),r.getString(2)),q.id(),importe).stream()
            .filter(i->referenciaNormalizada(i.getValue()).equals(normalizada)).map(Map.Entry::getKey).toList();
        if(ids.size()>1)throw conflicto("Hay más de un aviso coincidente. Revisá los avisos pendientes.");
        return ids.isEmpty()?null:ids.get(0);
    }
    private String referenciaNormalizada(String ref){return ref.strip().toUpperCase(Locale.ROOT).replaceAll("\\s+"," ");}
    private String clave(Oferta q,MedioPago medio,String ref){return medio.name()+":"+(medio==MedioPago.EFECTIVO?q.sucursal()+":":"")+huella(null,referenciaNormalizada(ref));}
    private String permiso(MedioPago medio){return medio==MedioPago.EFECTIVO?"REGISTRAR_COBRO":"ACREDITAR_PAGO";}
    private Long pedidoVinculado(Oferta q){
        var ids=jdbc.query("SELECT id_pedido FROM lamontana.pedido WHERE id_cotizacion=? UNION SELECT s.id_pedido FROM lamontana.cotizacion_correccion c JOIN lamontana.solicitud_correccion s USING(id_solicitud_correccion) WHERE c.id_cotizacion=?",(r,n)->r.getLong(1),q.id(),q.id());
        return ids.isEmpty()?null:ids.get(0);
    }
    private boolean pedidoCerrado(Oferta q){var pedido=pedidoVinculado(q);return pedido!=null&&jdbc.queryForObject("SELECT estado='CERRADO' FROM lamontana.pedido WHERE id_pedido=?",Boolean.class,pedido);}
    private boolean pedidoFinalizado(Oferta q){var pedido=pedidoVinculado(q);return pedido!=null&&jdbc.queryForObject("SELECT estado IN ('CANCELADO','RECHAZADO') FROM lamontana.pedido WHERE id_pedido=?",Boolean.class,pedido);}
    private boolean cotizacionSustituida(Oferta q){
        var pedido=pedidoVinculado(q);if(pedido==null)return false;
        return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.pedido_actual WHERE id_pedido=? AND id_cotizacion<>? AND lamontana.cotizacion_descendiente(id_cotizacion,?)) OR EXISTS(SELECT 1 FROM lamontana.cotizacion_correccion cc JOIN lamontana.solicitud_correccion s USING(id_solicitud_correccion) JOIN lamontana.cotizacion c USING(id_cotizacion) WHERE s.id_pedido=? AND s.estado='PENDIENTE' AND c.id_cotizacion<>? AND lamontana.cotizacion_descendiente(c.id_cotizacion,?))",Boolean.class,pedido,q.id(),q.id(),pedido,q.id(),q.id());
    }
    private boolean admiteAplicacion(Oferta q){
        if(pedidoFinalizado(q)||pedidoCerrado(q)||cotizacionSustituida(q))return false;
        var pedido=pedidoVinculado(q);if(pedido==null)return vigente(q);
        if(q.estado().equals("CONFIRMADA"))return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.pedido_actual WHERE id_pedido=? AND id_cotizacion=?)",Boolean.class,pedido,q.id());
        return vigente(q)&&jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.cotizacion_correccion c JOIN lamontana.solicitud_correccion s USING(id_solicitud_correccion) JOIN lamontana.pedido p USING(id_pedido) WHERE c.id_cotizacion=? AND s.estado='PENDIENTE' AND p.estado='CORRECCION_SOLICITADA')",Boolean.class,q.id());
    }
    private boolean puedeLiberarHacia(Oferta origen,Oferta destino){
        if(!descendiente(destino.id(),origen.id())||vigente(origen))return false;
        if(!origen.estado().equals("CONFIRMADA"))return true;
        // Única excepción para dinero de un pedido: una corrección aceptada del mismo
        // pedido, o su versión ya respondida. La aplicación sigue siendo explícita.
        var pedido=pedidoVinculado(origen);
        return pedido!=null&&Objects.equals(pedido,pedidoVinculado(destino))&&admiteAplicacion(destino)
            &&jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.cotizacion_correccion WHERE id_cotizacion=?)",Boolean.class,destino.id());
    }
    private EvaluadorFinanciero.Simulacion condicionesFinales(Oferta q){
        if(q.estado().equals("CONFIRMADA"))return jdbc.queryForObject("SELECT condiciones_finales->'actuales' FROM (SELECT condiciones_finales,version_pedido AS version FROM lamontana.respuesta_correccion WHERE id_cotizacion=? UNION ALL SELECT condiciones_finales,1 FROM lamontana.pedido WHERE id_cotizacion=?) v ORDER BY version DESC LIMIT 1",(r,n)->json.readValue(r.getString(1),EvaluadorFinanciero.Simulacion.class),q.id(),q.id());
        var b=operativa.leer().configuracion();return b==null?null:reglas.evaluar(b.modelo(),b.criterio(),b.pagos(),b.version(),new BigDecimal(q.datos().total()),q.datos().items().stream().mapToInt(i->i.precio().carillas()).sum());
    }
    private boolean vigente(Oferta q){return q.estado().equals("VIGENTE")&&clock.instant().isBefore(q.vence());}
    private String estado(String estado,Instant vence){return estado.equals("VIGENTE")&&!clock.instant().isBefore(vence)?"EXPIRADA":estado;}
    private void fecha(Instant t){exigir(t!=null&&!t.isAfter(clock.instant()),"La fecha debe corresponder a un movimiento ya realizado.");}
    private BigDecimal importe(String valor){BigDecimal n=new BigDecimal(valor);exigir(n.signum()>0&&n.scale()<=2&&n.precision()-n.scale()<=17,"El importe debe ser positivo, con hasta dos decimales.");return n.setScale(2);}
    private String dinero(BigDecimal n){return n.setScale(2).toPlainString();}
    private void texto(String v){exigir(v!=null&&!v.isBlank()&&v.codePoints().noneMatch(Character::isISOControl),"Completá referencia y motivo sin caracteres de control.");}
    private String huella(UUID quote,Object in){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((quote+":"+json.writeValueAsString(in)).getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
    void bloquear(){jdbc.execute("SELECT pg_advisory_xact_lock(764003)");jdbc.execute("SELECT pg_advisory_xact_lock(764001)");jdbc.execute("SELECT pg_advisory_xact_lock(764002)");jdbc.execute("SELECT pg_advisory_xact_lock(764004)");}
    private void exigir(boolean ok,String msg){if(!ok)throw error(HttpStatus.BAD_REQUEST,msg);}
    private ResponseStatusException conflicto(String msg){return error(HttpStatus.CONFLICT,msg);}
    private ResponseStatusException error(HttpStatus status,String msg){return new ResponseStatusException(status,msg);}
}
