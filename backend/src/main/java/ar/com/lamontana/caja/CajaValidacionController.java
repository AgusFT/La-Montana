package ar.com.lamontana.caja;

import ar.com.lamontana.organizacion.OrganizacionService;
import ar.com.lamontana.pagos.*;
import ar.com.lamontana.puntos.FinanzasPunto;
import ar.com.lamontana.configuracion.ConfiguracionController.MedioPago;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Consulta unificada de caja; confirmar delega en los libros existentes, sin duplicar ingresos. */
@RestController
@RequestMapping("/api/operacion/sucursales/{sucursal}/caja")
public class CajaValidacionController {
    private final JdbcTemplate db;
    private final CajaService caja;
    private final FinanzasPunto puntos;
    private final PagoService pagos;
    private final ComprobanteService comprobantes;
    private final OrganizacionService organizacion;
    private final Clock clock=Clock.systemUTC();
    public CajaValidacionController(JdbcTemplate db,CajaService caja,FinanzasPunto puntos,PagoService pagos,
        ComprobanteService comprobantes,OrganizacionService organizacion){
        this.db=db;this.caja=caja;this.puntos=puntos;this.pagos=pagos;this.comprobantes=comprobantes;this.organizacion=organizacion;
    }
    public record Registro(UUID codigo,String clase,String tipo,String medio,String importe,String estado,Instant fecha,
        String origen,String referencia,String responsable,String verificador,UUID cotizacion,Long pedido,
        boolean adjunto,boolean puedeValidar,String detalle){}
    public record Pagina(List<Registro> movimientos,long total,int pagina,long pendientes){}
    public record Decision(@NotNull UUID operacion,@AssertTrue boolean corroborado,
        @Pattern(regexp="CONFIRMAR|RECHAZAR") @NotNull String accion,@Size(max=300) String motivo){}
    public record Evidencia(String tipo,byte[] archivo){}

    private static final String REGISTROS="""
        WITH suc AS (SELECT id_sucursal FROM lamontana.sucursal WHERE codigo_publico=?), registros AS (
          SELECT coalesce(r.operacion,ip.codigo_publico,m.codigo) codigo,
            CASE WHEN r.operacion IS NOT NULL THEN 'RENDICION' WHEN ip.codigo_publico IS NOT NULL THEN 'TRANSFERENCIA' ELSE 'REGISTRO' END clase,
            CASE WHEN r.operacion IS NOT NULL THEN 'RENDICION_PUNTO' ELSE m.tipo END tipo,m.medio,m.importe,'CONFIRMADO'::text estado,m.fecha,
            coalesce((SELECT vr.definicion->>'nombre' FROM lamontana.red_punto_actual ra JOIN lamontana.version_red_punto vr USING(id_version_red_punto)
              WHERE ra.id_punto_entrega=pt.id_punto_entrega),(SELECT d.nombre FROM lamontana.configuracion_definicion_punto d
              WHERE d.id_punto_entrega=pt.id_punto_entrega ORDER BY d.id_configuracion_version DESC LIMIT 1),pt.codigo,dc.nombre,m.destinatario,'Administración') origen,
            coalesce(m.concepto,'') referencia,coalesce(gestor.nombre||' '||gestor.apellido,m.actor) responsable,m.actor verificador,
            m.cotizacion,(SELECT pa.id_pedido FROM lamontana.pedido_actual pa WHERE pa.id_cotizacion=c.id_cotizacion LIMIT 1) pedido,
            (m.adjunto OR r.comprobante IS NOT NULL OR EXISTS(SELECT 1 FROM lamontana.comprobante_pago cp JOIN lamontana.archivo_almacenado ar USING(id_archivo_almacenado)
              WHERE cp.id_intento_pago=ip.id_intento_pago AND ar.estado='VALIDO')) adjunto,
            null::bigint autor,true autoriza_admin,CASE WHEN m.medio='MERCADO_PAGO' AND m.tipo='COBRO' THEN
              concat_ws(' · ','Bruto ARS '||m.importe,'Comisión ARS '||digital.comision,'Neto liquidado ARS '||digital.neto)
              ELSE coalesce(r.observacion,'') END detalle
          FROM lamontana.caja_movimiento m JOIN suc USING(id_sucursal)
          LEFT JOIN lamontana.mp_orden digital ON digital.pago=m.codigo
          LEFT JOIN lamontana.resolucion_rendicion rr ON rr.operacion=m.codigo AND m.tipo='RECEPCION_PUNTO'
          LEFT JOIN lamontana.rendicion_punto r ON r.operacion=rr.rendicion
          LEFT JOIN lamontana.instruccion_punto ri ON ri.operacion=r.instruccion
          LEFT JOIN lamontana.pago pg ON pg.codigo_publico=m.codigo AND m.tipo='COBRO'
          LEFT JOIN lamontana.intento_pago ip ON ip.id_intento_pago=pg.id_intento_pago
          LEFT JOIN lamontana.aviso_punto av ON av.id_intento_pago=ip.id_intento_pago
          LEFT JOIN lamontana.instruccion_punto ai ON ai.operacion=av.instruccion
          LEFT JOIN lamontana.punto_entrega pt ON pt.id_punto_entrega=coalesce(ri.id_punto_entrega,ai.id_punto_entrega)
          LEFT JOIN lamontana.usuario gestor ON gestor.id_usuario=coalesce(r.id_actor,av.id_actor)
          LEFT JOIN lamontana.cotizacion c ON c.codigo_publico=m.cotizacion
          LEFT JOIN lamontana.destinatario_cotizacion dc ON dc.id_cotizacion=c.id_cotizacion
          UNION ALL
          SELECT ip.codigo_publico,'TRANSFERENCIA','TRANSFERENCIA_INFORMADA','TRANSFERENCIA',ip.importe_informado,
            CASE WHEN res.id_intento_pago IS NULL THEN 'PENDIENTE' ELSE 'RECHAZADO' END,e.fecha,
            coalesce((SELECT vr.definicion->>'nombre' FROM lamontana.red_punto_actual ra JOIN lamontana.version_red_punto vr USING(id_version_red_punto)
              WHERE ra.id_punto_entrega=pt.id_punto_entrega),(SELECT d.nombre FROM lamontana.configuracion_definicion_punto d
              WHERE d.id_punto_entrega=pt.id_punto_entrega ORDER BY d.id_configuracion_version DESC LIMIT 1),pt.codigo,dc.nombre,'Cliente'),ip.referencia_informada,
            e.actor_nombre,re.actor_nombre,c.codigo_publico,
            (SELECT pa.id_pedido FROM lamontana.pedido_actual pa WHERE pa.id_cotizacion=c.id_cotizacion LIMIT 1),
            EXISTS(SELECT 1 FROM lamontana.comprobante_pago cp JOIN lamontana.archivo_almacenado ar USING(id_archivo_almacenado)
              WHERE cp.id_intento_pago=ip.id_intento_pago AND ar.estado='VALIDO'),null::bigint,
            (ins.operacion IS NULL OR coalesce(actual.habilitada AND actual.verifica_admin AND actual.instrucciones=ins.instrucciones,false)
              OR ins.verifica_admin AND (NOT actual.habilitada OR actual.instrucciones<>ins.instrucciones)),
            coalesce(re.motivo,'')
          FROM lamontana.intento_pago ip JOIN lamontana.cotizacion c USING(id_cotizacion) JOIN suc ON suc.id_sucursal=c.id_sucursal
          JOIN lamontana.evento_financiero e ON e.id_evento=ip.id_evento
          LEFT JOIN lamontana.destinatario_cotizacion dc ON dc.id_cotizacion=c.id_cotizacion
          LEFT JOIN lamontana.resolucion_intento_pago res USING(id_intento_pago)
          LEFT JOIN lamontana.evento_financiero re ON re.id_evento=res.id_evento
          LEFT JOIN lamontana.aviso_punto av USING(id_intento_pago)
          LEFT JOIN lamontana.instruccion_punto ins ON ins.operacion=av.instruccion
          LEFT JOIN lamontana.instruccion_punto_actual actual ON actual.id_punto_entrega=ins.id_punto_entrega
            AND actual.uso=ins.uso AND actual.medio=ins.medio AND actual.id_sucursal IS NOT DISTINCT FROM ins.id_sucursal
          LEFT JOIN lamontana.punto_entrega pt ON pt.id_punto_entrega=ins.id_punto_entrega
          WHERE res.resultado IS DISTINCT FROM 'ACREDITADO' AND (ins.operacion IS NULL OR ins.uso='COBRO_ORIGEN')
          UNION ALL
          SELECT r.operacion,'RENDICION','RENDICION_PUNTO',i.medio,r.importe,
            CASE WHEN x.operacion IS NULL THEN 'PENDIENTE' ELSE 'RECHAZADO' END,r.fecha,
            coalesce((SELECT vr.definicion->>'nombre' FROM lamontana.red_punto_actual ra JOIN lamontana.version_red_punto vr USING(id_version_red_punto)
              WHERE ra.id_punto_entrega=pt.id_punto_entrega),(SELECT d.nombre FROM lamontana.configuracion_definicion_punto d
              WHERE d.id_punto_entrega=pt.id_punto_entrega ORDER BY d.id_configuracion_version DESC LIMIT 1),pt.codigo),coalesce(r.referencia,r.receptor,''),
            u.nombre||' '||u.apellido,v.nombre||' '||v.apellido,null::uuid,null::bigint,r.comprobante IS NOT NULL,r.id_actor,true,coalesce(x.motivo,r.observacion,'')
          FROM lamontana.rendicion_punto r JOIN lamontana.instruccion_punto i ON i.operacion=r.instruccion JOIN suc USING(id_sucursal)
          JOIN lamontana.punto_entrega pt USING(id_punto_entrega) JOIN lamontana.usuario u ON u.id_usuario=r.id_actor
          LEFT JOIN lamontana.resolucion_rendicion x ON x.rendicion=r.operacion LEFT JOIN lamontana.usuario v ON v.id_usuario=x.id_actor
          WHERE x.estado IS DISTINCT FROM 'CONFIRMADA'
        )
        """;

    private static ResponseStatusException error(HttpStatus estado,String mensaje){return new ResponseStatusException(estado,mensaje);}
    private record Acceso(long actor,boolean admin,Set<String> permisos){}
    private Acceso acceso(UUID sucursal,String correo){
        caja.autorizar(sucursal,correo);
        return db.queryForObject("SELECT u.id_usuario,r.codigo FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol) WHERE u.correo=?",
            (rs,n)->new Acceso(rs.getLong(1),rs.getString(2).equals("ADMIN_ADMIN"),new HashSet<>(organizacion.contexto(correo).permisos())),correo);
    }
    private Registro fila(java.sql.ResultSet rs,Acceso a)throws java.sql.SQLException{
        String clase=rs.getString("clase"),estado=rs.getString("estado");
        boolean permiso=clase.equals("RENDICION")?a.permisos().contains("CONFIRMAR_RENDICION_PUNTO")&&rs.getLong("autor")!=a.actor()
            :clase.equals("TRANSFERENCIA")&&a.permisos().contains("ACREDITAR_PAGO")&&(!a.admin()||rs.getBoolean("autoriza_admin"));
        return new Registro(rs.getObject("codigo",UUID.class),clase,rs.getString("tipo"),rs.getString("medio"),rs.getBigDecimal("importe").toPlainString(),estado,
            rs.getTimestamp("fecha").toInstant(),rs.getString("origen"),rs.getString("referencia"),rs.getString("responsable"),rs.getString("verificador"),
            rs.getObject("cotizacion",UUID.class),rs.getObject("pedido",Long.class),rs.getBoolean("adjunto"),estado.equals("PENDIENTE")&&permiso,rs.getString("detalle"));
    }
    @GetMapping("/movimientos")
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Pagina consultar(@PathVariable UUID sucursal,Principal p,@RequestParam(defaultValue="MOVIMIENTOS")String vista,
        @RequestParam(required=false)LocalDate desde,@RequestParam(required=false)LocalDate hasta,@RequestParam(defaultValue="0")int pagina,
        @RequestParam(defaultValue="false")boolean ciclo){
        var a=acceso(sucursal,p.getName());
        if(!List.of("INGRESOS","EGRESOS","MOVIMIENTOS","VALIDACIONES").contains(vista)||pagina<0||pagina>100000)throw error(HttpStatus.BAD_REQUEST,"Consulta de caja inválida.");
        var periodo=caja.consultar(sucursal,p.getName(),desde,hasta,0,0,ciclo);
        String filtro=" WHERE fecha<=?";var args=new ArrayList<Object>();args.add(sucursal);args.add(Timestamp.from(clock.instant()));
        if(vista.equals("VALIDACIONES"))filtro+=" AND estado='PENDIENTE'";
        else{
            var zona=ZoneId.of(periodo.zonaHoraria());filtro+=" AND fecha>=? AND fecha<?";
            args.add(ciclo&&periodo.ultimoCierre()!=null?Timestamp.from(periodo.ultimoCierre().plusNanos(1_000)):
                Timestamp.from(periodo.desde().atStartOfDay(zona).toInstant()));
            args.add(Timestamp.from(periodo.hasta().plusDays(1).atStartOfDay(zona).toInstant()));
            if(vista.equals("INGRESOS"))filtro+=" AND importe>0";
            if(vista.equals("EGRESOS"))filtro+=" AND importe<0";
        }
        long count=db.queryForObject(REGISTROS+"SELECT count(*) FROM registros"+filtro,Long.class,args.toArray());
        long pendientes=db.queryForObject(REGISTROS+"SELECT count(*) FROM registros WHERE estado='PENDIENTE' AND fecha<=?",Long.class,sucursal,Timestamp.from(clock.instant()));
        args.add((long)pagina*25);
        var rows=db.query(REGISTROS+"SELECT * FROM registros"+filtro+" ORDER BY fecha DESC,codigo LIMIT 25 OFFSET ?",(rs,n)->fila(rs,a),args.toArray());
        return new Pagina(rows,count,pagina,pendientes);
    }
    private Registro registro(UUID sucursal,String clase,UUID codigo,String correo){
        var a=acceso(sucursal,correo);
        return db.query(REGISTROS+"SELECT * FROM registros WHERE clase=? AND codigo=?",(rs,n)->fila(rs,a),sucursal,clase,codigo).stream().findFirst()
            .orElseThrow(()->error(HttpStatus.NOT_FOUND,"Movimiento no disponible en esta sucursal."));
    }
    @PostMapping("/validaciones/{clase}/{codigo}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void validar(@PathVariable UUID sucursal,@PathVariable String clase,@PathVariable UUID codigo,Principal p,@Valid @RequestBody Decision in){
        caja.autorizar(sucursal,p.getName());
        if(!in.corroborado())throw error(HttpStatus.BAD_REQUEST,"Confirmá que comprobaste el dinero en la cuenta de destino.");
        if(in.accion().equals("RECHAZAR")&&(in.motivo()==null||in.motivo().isBlank()))throw error(HttpStatus.BAD_REQUEST,"Indicá el motivo del rechazo.");
        var r=registro(sucursal,clase,codigo,p.getName());
        if(!r.estado().equals("PENDIENTE")){
            // El servicio de destino decide si se trata de un reintento idéntico o una decisión nueva.
            if(clase.equals("RENDICION")){puntos.resolver(sucursal,codigo,new FinanzasPunto.Decision(in.operacion(),in.accion().equals("CONFIRMAR")?"CONFIRMADA":"RECHAZADA",in.motivo()),p);return;}
        }else if(!r.puedeValidar())throw error(HttpStatus.FORBIDDEN,"Tu cuenta no tiene permiso para validar este ingreso.");
        if(clase.equals("RENDICION"))puntos.resolver(sucursal,codigo,new FinanzasPunto.Decision(in.operacion(),in.accion().equals("CONFIRMAR")?"CONFIRMADA":"RECHAZADA",in.motivo()),p);
        else if(clase.equals("TRANSFERENCIA")){
            if(in.accion().equals("RECHAZAR"))pagos.descartar(r.cotizacion(),new PagoController.Descartar(in.operacion(),codigo,in.motivo()),p.getName(),true);
            else pagos.recibir(r.cotizacion(),new PagoController.Recibir(in.operacion(),codigo,MedioPago.TRANSFERENCIA,r.importe(),r.referencia(),null,true,
                "Acreditación corroborada desde Caja.",true),p.getName());
        }else throw error(HttpStatus.BAD_REQUEST,"Este registro no requiere validación.");
    }
    @GetMapping("/validaciones/{clase}/{codigo}/comprobante")
    @Transactional(readOnly=true)
    public Evidencia comprobante(@PathVariable UUID sucursal,@PathVariable String clase,@PathVariable UUID codigo,Principal p){
        var r=registro(sucursal,clase,codigo,p.getName());
        if(clase.equals("RENDICION")){
            byte[] bytes=db.queryForObject("SELECT comprobante FROM lamontana.rendicion_punto WHERE operacion=?",byte[].class,codigo);
            if(bytes==null)throw error(HttpStatus.NOT_FOUND,"La rendición no tiene comprobante adjunto.");
            String firma=HexFormat.of().formatHex(bytes,0,Math.min(bytes.length,8));
            String tipo=firma.startsWith("255044462d")?"application/pdf":firma.startsWith("ffd8ff")?"image/jpeg":
                firma.startsWith("89504e470d0a1a0a")?"image/png":null;
            if(tipo==null)throw error(HttpStatus.UNSUPPORTED_MEDIA_TYPE,"El adjunto no tiene formato PDF, PNG o JPEG.");
            return new Evidencia(tipo,bytes);
        }
        if(clase.equals("TRANSFERENCIA")){
            var archivo=comprobantes.listar(r.cotizacion(),codigo,null,0,p.getName(),true).elementos().stream().filter(f->f.estado().equals("VALIDO")).findFirst()
                .orElseThrow(()->error(HttpStatus.NOT_FOUND,"No hay un comprobante válido adjunto."));
            var contenido=comprobantes.contenido(r.cotizacion(),archivo.codigoPublico(),null,p.getName(),true);
            return new Evidencia(contenido.tipo(),contenido.bytes());
        }
        var contenido=caja.comprobante(sucursal,codigo,p.getName());
        String tipo=switch(contenido.extension()){case "pdf"->"application/pdf";case "png"->"image/png";case "jpg","jpeg"->"image/jpeg";default->"application/octet-stream";};
        return new Evidencia(tipo,contenido.datos());
    }
}
