package ar.com.lamontana.produccion;

import ar.com.lamontana.cotizaciones.CotizacionService;
import ar.com.lamontana.organizacion.OrganizacionService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ImpresionLocalService {
    public record Conexion(UUID impresora,String cola,boolean habilitada,long version,ColaLocal.Capacidades capacidades) {}
    public record Panel(boolean disponible,boolean puedeGestionar,String mensaje,List<OperacionImpresoraService.Equipo> impresoras,List<ColaLocal.Cola> colas,List<Conexion> conexiones) {}
    public record Vincular(UUID operacion,long version,String cola,boolean habilitada) {}
    public record Estado(String estado,Integer idNativo,String evidencia,String detalle,long version,Instant actualizada) {}
    public record Pendiente(long id,UUID codigo,UUID instalacion,String cola,String destino,ColaLocal.Opciones opciones,String estado,Integer idNativo,boolean cancelar) {}
    private final JdbcTemplate jdbc;
    private final OrganizacionService org;
    private final OperacionImpresoraService impresoras;
    private final ColaLocal local;
    private final TransactionTemplate tx;
    private final JsonMapper json=JsonMapper.builder().build();
    @org.springframework.beans.factory.annotation.Value("${lamontana.instalacion.directorio:}") private String directorioInstalacion="";
    static final Set<String> TERMINALES=Set.of("FINALIZADO_COLA","FINALIZADO_IMPRESORA","ERROR","CANCELADO","VERIFICADO_MANUAL");

    public ImpresionLocalService(JdbcTemplate jdbc,OrganizacionService org,OperacionImpresoraService impresoras,ColaLocal local,PlatformTransactionManager manager) {
        this.jdbc=jdbc; this.org=org; this.impresoras=impresoras; this.local=local; this.tx=new TransactionTemplate(manager);
    }
    public Panel panel(String correo) {
        var acceso=impresoras.listar(correo);
        UUID installation=null; String message="El instalador todavía no preparó la impresión local.";
        List<ColaLocal.Cola> queues=List.of();
        try { installation=local.instalacion(); if(acceso.puedeGestionar())queues=local.colas(); message="Asociá cada impresora con su cola del sistema. Los trabajos se ajustan al área imprimible."; }
        catch(IOException e) { message=e.getMessage(); }
        final UUID id=installation;
        var connections=acceso.impresoras().stream().map(p->conexion(p.codigoPublico(),id)).filter(Objects::nonNull).toList();
        return new Panel(installation!=null,acceso.puedeGestionar(),message,acceso.impresoras(),queues,connections);
    }
    public Conexion vincular(UUID printer,Vincular in,String correo) throws IOException {
        org.exigirPermiso(correo,"GESTIONAR_IMPRESORAS"); autorizado(printer,correo);
        if(in.operacion()==null||in.version()<0)throw conflict("Falta la identidad o versión de la operación.");
        UUID installation=local.instalacion();
        Conexion existente=conexion(printer,installation);
        if(!in.habilitada()&&(existente==null||!Objects.equals(existente.cola(),in.cola())))throw conflict("Deshabilitá la asociación existente antes de elegir otra cola.");
        ColaLocal.Capacidades caps=in.habilitada()?local.capacidades(in.cola()):existente.capacidades(); // Sin transacción abierta mientras responde el SO.
        String hash=hash(List.of(printer,in));
        return tx.execute(status->{
            bloquear(); org.exigirPermiso(correo,"GESTIONAR_IMPRESORAS"); autorizado(printer,correo);
            long actor=actor(correo), id=jdbc.queryForObject("SELECT id_impresora FROM lamontana.impresora WHERE codigo_publico=?",Long.class,printer);
            var previous=jdbc.queryForList("SELECT id_actor,id_impresora,huella FROM lamontana.evento_conexion_impresora_local WHERE id_operacion=?",in.operacion());
            if(!previous.isEmpty()) {
                var p=previous.get(0);
                if(!p.get("id_actor").equals(actor)||!p.get("id_impresora").equals(id)||!p.get("huella").equals(hash))throw conflict("La operación ya fue utilizada con otros datos.");
                return conexion(printer,installation);
            }
            Conexion old=conexion(printer,installation);
            if(in.version()!=(old==null?0:old.version()))throw conflict("La asociación cambió. Actualizá la pantalla.");
            if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.trabajo_impresion WHERE id_impresora=? AND modo='LOCAL' AND estado='IMPRIMIENDO')",Boolean.class,id)))
                throw conflict("Hay un envío activo o pendiente de verificar. Resolvelo antes de cambiar la cola.");
            if(in.habilitada()&&Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.conexion_impresora_local WHERE instalacion=? AND cola=? AND habilitada AND id_impresora<>?)",Boolean.class,installation,in.cola(),id)))
                throw conflict("Esa cola ya está asociada con otra impresora.");
            jdbc.update("""
                INSERT INTO lamontana.conexion_impresora_local(id_impresora,instalacion,cola,destino,capacidades,habilitada,version,id_actor)
                VALUES(?,?,?,?,?::jsonb,?,?,?) ON CONFLICT(id_impresora) DO UPDATE SET instalacion=excluded.instalacion,
                cola=excluded.cola,destino=excluded.destino,capacidades=excluded.capacidades,habilitada=excluded.habilitada,
                version=excluded.version,id_actor=excluded.id_actor,actualizada_en=clock_timestamp()
                """,id,installation,in.cola(),caps.destino(),json.writeValueAsString(caps),in.habilitada(),in.version()+1,actor);
            jdbc.update("INSERT INTO lamontana.evento_conexion_impresora_local(id_operacion,id_impresora,id_actor,huella,version,datos) VALUES(?,?,?,?,?,?::jsonb)",
                in.operacion(),id,actor,hash,in.version()+1,json.writeValueAsString(Map.of("instalacion",installation,"cola",in.cola(),"habilitada",in.habilitada())));
            return conexion(printer,installation);
        });
    }
    private void autorizado(UUID printer,String correo) {
        if(impresoras.listar(correo).impresoras().stream().noneMatch(p->p.codigoPublico().equals(printer)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"La impresora no pertenece a tus sucursales autorizadas.");
    }
    private long actor(String correo) { return jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE lower(correo)=lower(?) AND estado='ACTIVO'",Long.class,correo); }
    private Conexion conexion(UUID printer,UUID installation) {
        var list=jdbc.query("SELECT c.* FROM lamontana.conexion_impresora_local c JOIN lamontana.impresora i USING(id_impresora) WHERE i.codigo_publico=?",(r,n)->
            new Conexion(printer,r.getString("cola"),r.getBoolean("habilitada")&&Objects.equals(installation,r.getObject("instalacion",UUID.class)),r.getLong("version"),json.readValue(r.getString("capacidades"),ColaLocal.Capacidades.class)),printer);
        return list.isEmpty()?null:list.get(0);
    }
    public void encolar(long job,UUID printer,CotizacionService.ItemCotizado item,String correo) {
        if(!directorioInstalacion.isBlank()&&java.nio.file.Files.exists(java.nio.file.Path.of(directorioInstalacion,"configuracion-pausa")))throw conflict("La instalación está aplicando una configuración. Esperá a que termine.");
        try {
            UUID installation=local.instalacion();
            Conexion c=conexion(printer,installation);
            if(c==null||!c.habilitada())throw conflict("Vinculá una cola de esta instalación antes de enviar el trabajo.");
            var options=opciones(c.capacidades(),item);
            jdbc.update("INSERT INTO lamontana.envio_impresion_local(id_trabajo_impresion,instalacion,cola,destino,opciones,detalle,id_actor) VALUES(?,?,?,?,?::jsonb,?,?)",
                job,installation,c.cola(),c.capacidades().destino(),json.writeValueAsString(options),"Envío autorizado; pendiente de preparación local.",actor(correo));
        } catch(IOException e) { throw conflict(e.getMessage()); }
    }
    ColaLocal.Opciones opciones(ColaLocal.Capacidades caps,CotizacionService.ItemCotizado item) {
        int[] size=jdbc.queryForObject("SELECT round(ancho_mm*100)::integer,round(alto_mm*100)::integer FROM lamontana.formato WHERE codigo_publico=?",(r,n)->new int[]{r.getInt(1),r.getInt(2)},item.trabajo().formato());
        boolean color=item.trabajo().color().name().equals("COLOR");
        return opciones(caps,size[0],size[1],item.trabajo().copias(),color,item.trabajo().dobleFaz());
    }
    static ColaLocal.Opciones opciones(ColaLocal.Capacidades caps,int width,int height,int copies,boolean color,boolean duplex) {
        if(color&&!caps.color()||duplex&&!caps.duplex()||copies<1||copies>Math.min(999,caps.copias()))throw conflict("La cola no admite color, caras o cantidad de copias confirmados.");
        var paper=caps.papeles().stream().filter(p->Math.abs(Math.min(p.ancho(),p.alto())-Math.min(width,height))<=50&&Math.abs(Math.max(p.ancho(),p.alto())-Math.max(width,height))<=50)
            .findFirst().orElseThrow(()->conflict("El controlador no admite el formato de papel del trabajo."));
        return new ColaLocal.Opciones(copies,color,duplex,paper.codigo(),width>height?4:3);
    }
    public Estado estado(long job) {
        var states=jdbc.query("SELECT * FROM lamontana.envio_impresion_local WHERE id_trabajo_impresion=?",(r,n)->{
            String state=r.getString("estado"), detail=r.getString("detalle");
            try { if(!TERMINALES.contains(state)&&!r.getObject("instalacion",UUID.class).equals(local.instalacion())) {state="DESCONOCIDO";detail="Trabajo de una instalación anterior: verificá su resultado. No se reenviará al restaurar.";} }
            catch(IOException e){if(!TERMINALES.contains(state)){state="DESCONOCIDO";detail=e.getMessage();}}
            return new Estado(state,r.getObject("id_nativo",Integer.class),r.getString("evidencia"),detail,r.getLong("version"),r.getTimestamp("actualizada_en").toInstant());
        },job);
        return states.isEmpty()?null:states.get(0);
    }
    public boolean recuperarCancelacion(UUID op,UUID job,String hash,String correo) {
        var rows=jdbc.queryForList("SELECT t.codigo_publico,c.id_actor,c.huella FROM lamontana.cancelacion_envio_impresion_local c JOIN lamontana.trabajo_impresion t USING(id_trabajo_impresion) WHERE c.id_operacion=?",op);
        if(rows.isEmpty())return false;
        var row=rows.get(0);
        if(!job.equals(row.get("codigo_publico"))||!Objects.equals(row.get("id_actor"),actor(correo))||!hash.equals(row.get("huella")))throw conflict("La operación ya se utilizó con otros datos.");
        return true;
    }
    public void cancelar(long job,UUID op,String hash,String correo) {
        Estado state=estado(job);
        if(state==null||TERMINALES.contains(state.estado()))throw conflict("El envío ya terminó.");
        jdbc.update("UPDATE lamontana.envio_impresion_local SET cancelacion_solicitada=true,version=version+1,id_actor=?,origen_registro='OPERADOR',detalle='Cancelación solicitada por el operador; falta comprobar el resultado.',actualizada_en=clock_timestamp() WHERE id_trabajo_impresion=? AND NOT cancelacion_solicitada",actor(correo),job);
        jdbc.update("INSERT INTO lamontana.cancelacion_envio_impresion_local(id_operacion,id_trabajo_impresion,id_actor,huella) VALUES(?,?,?,?)",op,job,actor(correo),hash);
    }
    public void verificarManual(long job,String correo) {
        Estado state=estado(job);
        if(state==null||!Set.of("DESCONOCIDO","ATENCION","CANCELACION_SOLICITADA").contains(state.estado()))
            throw conflict("El envío sigue en seguimiento automático. Esperá o solicitá su cancelación antes de verificar manualmente.");
        jdbc.update("UPDATE lamontana.envio_impresion_local SET estado='VERIFICADO_MANUAL',evidencia='MANUAL',version=version+1,id_actor=?,origen_registro='OPERADOR',detalle='El operador verificó el resultado; no es una confirmación del dispositivo.',actualizada_en=clock_timestamp() WHERE id_trabajo_impresion=?",actor(correo),job);
    }
    List<Pendiente> pendientes(UUID installation) {
        return jdbc.query("""
            SELECT DISTINCT ON(e.cola) e.*,t.codigo_publico FROM lamontana.envio_impresion_local e
            JOIN lamontana.trabajo_impresion t USING(id_trabajo_impresion)
            WHERE e.instalacion=? AND t.estado='IMPRIMIENDO' ORDER BY e.cola,e.id_trabajo_impresion LIMIT 32
            """,(r,n)->new Pendiente(r.getLong("id_trabajo_impresion"),r.getObject("codigo_publico",UUID.class),r.getObject("instalacion",UUID.class),r.getString("cola"),r.getString("destino"),json.readValue(r.getString("opciones"),ColaLocal.Opciones.class),r.getString("estado"),r.getObject("id_nativo",Integer.class),r.getBoolean("cancelacion_solicitada")),installation);
    }
    Pendiente actual(long id) {
        var list=jdbc.query("SELECT e.*,t.codigo_publico FROM lamontana.envio_impresion_local e JOIN lamontana.trabajo_impresion t USING(id_trabajo_impresion) WHERE e.id_trabajo_impresion=? AND t.estado='IMPRIMIENDO'",
            (r,n)->new Pendiente(r.getLong("id_trabajo_impresion"),r.getObject("codigo_publico",UUID.class),r.getObject("instalacion",UUID.class),r.getString("cola"),r.getString("destino"),json.readValue(r.getString("opciones"),ColaLocal.Opciones.class),r.getString("estado"),r.getObject("id_nativo",Integer.class),r.getBoolean("cancelacion_solicitada")),id);
        return list.isEmpty()?null:list.get(0);
    }
    @FunctionalInterface interface Comprobacion {void validar() throws IOException;}
    boolean admitirDespacho(long job,Comprobacion comprobacion) throws IOException {
        try {
            return Boolean.TRUE.equals(tx.execute(status->{
                bloquear();Pendiente current=actual(job);
                if(current==null||current.cancelar()||!current.estado().equals("PREPARANDO"))return false;
                try{comprobacion.validar();}catch(IOException e){throw new java.io.UncheckedIOException(e);}
                registrar(job,"ENVIANDO",null,"Envío en curso; no debe repetirse si se pierde la respuesta.");
                return true;
            }));
        }catch(java.io.UncheckedIOException e){throw e.getCause();}
    }
    void registrar(long job,String state,Integer nativeId,String detail) {
        tx.executeWithoutResult(s->{
            bloquear();
            var old=jdbc.queryForMap("SELECT estado,detalle,id_nativo FROM lamontana.envio_impresion_local WHERE id_trabajo_impresion=? FOR UPDATE",job);
            if(TERMINALES.contains(old.get("estado")))return;
            if(state.equals(old.get("estado"))&&Objects.equals(nativeId,old.get("id_nativo"))&&detail.equals(old.get("detalle")))return;
            jdbc.update("UPDATE lamontana.envio_impresion_local SET estado=?,id_nativo=COALESCE(?,id_nativo),detalle=?,version=version+1,origen_registro='SISTEMA_IMPRESION',id_actor=NULL,actualizada_en=clock_timestamp() WHERE id_trabajo_impresion=?",
                state,nativeId,detail,job);
        });
    }
    void transaccion(java.util.function.Consumer<org.springframework.transaction.TransactionStatus> action) { tx.executeWithoutResult(action); }
    static void bloquear(JdbcTemplate jdbc) { for(long lock:new long[]{764003,764001,764002,764004})jdbc.execute("SELECT pg_advisory_xact_lock("+lock+")"); }
    private void bloquear() { bloquear(jdbc); }
    private String hash(Object value) { try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsString(value).getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);} }
    private static ResponseStatusException conflict(String text) {return new ResponseStatusException(HttpStatus.CONFLICT,text);}
}
