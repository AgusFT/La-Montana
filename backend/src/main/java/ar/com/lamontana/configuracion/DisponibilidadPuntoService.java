//#region ENCABEZADO · DisponibilidadPuntoService.java
/*
 * ========================================================================
 * ARCHIVO: DisponibilidadPuntoService.java
 * ========================================================================
 * FUNCIÓN
 * Gestiona la disponibilidad cotidiana de los puntos de entrega y su auditoría. Verifica
 * identidad, contenido y reintentos de cada cambio sin modificar las versiones de configuración.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] DisponibilidadPuntoService(JdbcTemplate jdbc, ConfiguracionService configuracion)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] Panel listar(String correo)
 * - [public] Disponibilidad cambiar(UUID codigo, DisponibilidadPuntoController.Cambiar input,
 *   String correo)
 * - [private] Disponibilidad estado(long id, UUID codigo)
 * - [private] ResponseStatusException conflicto(String message)
 *   Construye un error HTTP controlado.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - DisponibilidadPuntoService (clase).
 * - DisponibilidadPuntoService.Disponibilidad (record).
 * - DisponibilidadPuntoService.Punto (record).
 * - DisponibilidadPuntoService.Panel (record).
 * - DisponibilidadPuntoService.Comprobante (record).
 * - DisponibilidadPuntoService.Destino (record).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.configuracion;

import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DisponibilidadPuntoService {
    private final JdbcTemplate jdbc;
    private final ConfiguracionService configuracion;
    private final ar.com.lamontana.organizacion.OrganizacionService organizacion;
    public DisponibilidadPuntoService(JdbcTemplate jdbc,ConfiguracionService configuracion,ar.com.lamontana.organizacion.OrganizacionService organizacion){this.jdbc=jdbc;this.configuracion=configuracion;this.organizacion=organizacion;}
    public record Disponibilidad(UUID punto,String estado,long version,Instant actualizadaEn,String actor){}
    public record Punto(UUID codigoPublico,String codigo,String nombre,String direccion,String zonaHoraria,Disponibilidad disponibilidad,
                        boolean disponibleParaPedidos,String motivo,List<DisponibilidadDestinos.Origen> sucursales){}
    public record Panel(String contexto,UUID borrador,List<Punto> puntos,long deshabilitados){}
    private record Comprobante(long punto,long actor,String huella){}
    private record Destino(UUID punto,DisponibilidadPuntoController.Cambiar comando){}
    public record Evento(String anterior,String nuevo,String actor,Instant fecha){}
    public record Historial(List<Evento> eventos,long total,int pagina){}
    private long operador(String correo) {
        var rol = jdbc.queryForObject("""
                SELECT r.codigo FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol)
                WHERE u.correo=? AND u.estado='ACTIVO' AND r.activo
                """,String.class,correo);
        if ("ADMIN_ADMIN".equals(rol)) return configuracion.propietario(correo);
        organizacion.exigirPermiso(correo,"GESTIONAR_PUNTOS_ENTREGA");
        return jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE correo=?",Long.class,correo);
    }
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Historial historial(UUID codigo,int pagina,String correo){
        operador(correo);if(pagina<0||pagina>100000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Página inválida.");
        var rows=jdbc.query("SELECT id_punto_entrega FROM lamontana.punto_entrega WHERE codigo_publico=?",(r,n)->r.getLong(1),codigo);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"El punto no existe.");long id=rows.get(0);
        var eventos=jdbc.query("SELECT e.estado_anterior,e.estado_nuevo,u.nombre||' '||u.apellido,e.fecha FROM lamontana.evento_disponibilidad_punto e JOIN lamontana.usuario u ON u.id_usuario=e.id_actor WHERE e.id_punto_entrega=? ORDER BY e.version_nueva DESC LIMIT 25 OFFSET ?",(r,n)->new Evento(r.getString(1),r.getString(2),r.getString(3),r.getTimestamp(4).toInstant()),id,(long)pagina*25);
        return new Historial(eventos,jdbc.queryForObject("SELECT count(*) FROM lamontana.evento_disponibilidad_punto WHERE id_punto_entrega=?",Long.class,id),pagina);
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Panel listar(String correo){
        operador(correo);
        var borradores=jdbc.query("SELECT codigo_publico FROM lamontana.configuracion_version WHERE estado='EN_PREPARACION'",(rs,row)->rs.getObject(1,UUID.class));
        boolean activa=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.configuracion_version WHERE estado='ACTIVA')",Boolean.class));
        var puntos=jdbc.query("""
                SELECT DISTINCT ON (p.id_punto_entrega) p.id_punto_entrega,p.codigo_publico,p.codigo,d.nombre,c.codigo_publico AS configuracion,c.estado AS estado_configuracion,
                       d.calle||' '||d.numero||' · '||d.localidad||', '||d.provincia AS direccion,d.zona_horaria
                FROM lamontana.punto_entrega p JOIN lamontana.configuracion_definicion_punto d USING(id_punto_entrega)
                JOIN lamontana.configuracion_version c USING(id_configuracion_version)
                WHERE c.estado IN ('ACTIVA','EN_PREPARACION','PROGRAMADA') ORDER BY p.id_punto_entrega,(c.estado='ACTIVA') DESC,c.numero_version DESC
                """,(rs,row)->{
                    UUID punto=rs.getObject("codigo_publico",UUID.class);
                    var decision=estado(rs.getLong("id_punto_entrega"),punto);
                    var origenes=new DisponibilidadDestinos(jdbc).origenes(rs.getObject("configuracion",UUID.class),punto);
                    boolean disponible=activa&&rs.getString("estado_configuracion").equals("ACTIVA")&&decision.estado().equals("HABILITADO")&&origenes.stream().anyMatch(DisponibilidadDestinos.Origen::disponible);
                    return new Punto(punto,rs.getString("codigo"),rs.getString("nombre"),rs.getString("direccion"),rs.getString("zona_horaria"),decision,
                        disponible,disponible?null:DisponibilidadDestinos.FUERA_DE_SERVICIO,origenes);
                },new Object[0]).stream().sorted(Comparator.comparing(Punto::codigo)).toList();
        var red=new RedPuntosRepositorio(jdbc);var unidos=new TreeMap<String,Punto>();puntos.forEach(p->unidos.put(p.codigo(),p));
        for(var p:red.registrados()){
            long id=jdbc.queryForObject("SELECT id_punto_entrega FROM lamontana.punto_entrega WHERE codigo_publico=?",Long.class,p.codigoPublico());
            var decision=estado(id,p.codigoPublico());var origenes=new DisponibilidadDestinos(jdbc).origenes(null,p.codigoPublico());
            boolean disponible=activa&&decision.estado().equals("HABILITADO")&&origenes.stream().anyMatch(DisponibilidadDestinos.Origen::disponible);
            unidos.put(p.codigo(),new Punto(p.codigoPublico(),p.codigo(),p.nombre(),p.calle()+" "+p.numero()+", "+p.localidad()+", "+p.provincia(),p.zonaHoraria(),decision,disponible,disponible?null:DisponibilidadDestinos.FUERA_DE_SERVICIO,origenes));
        }
        var lista=List.copyOf(unidos.values());return new Panel(activa?"CONFIGURACION_ACTIVA":"SIN_CONFIGURACION_ACTIVA",borradores.isEmpty()?null:borradores.get(0),lista,lista.stream().filter(p->p.disponibilidad().estado().equals("DESHABILITADO")).count());
    }

    @Transactional
    public Disponibilidad cambiar(UUID codigo,DisponibilidadPuntoController.Cambiar input,String correo){
        // Compartido con alta/edición/cancelación para no operar sobre una definición retirada en paralelo.
        configuracion.bloquear();long actor=operador(correo);
        if(input.operacion()==null||input.version()==null||input.version()<0||input.estado()==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Elegí un estado e indicá la edición de disponibilidad.");
        String huella=configuracion.huella(new Destino(codigo,input));
        var ids=jdbc.query("SELECT id_punto_entrega FROM lamontana.punto_entrega WHERE codigo_publico=?",(rs,row)->rs.getLong(1),codigo);
        if(ids.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"El punto no existe.");long id=ids.get(0);
        var anteriores=jdbc.query("SELECT id_punto_entrega,id_actor,hash_solicitud FROM lamontana.evento_disponibilidad_punto WHERE id_operacion=?",(rs,row)->new Comprobante(rs.getLong(1),rs.getLong(2),rs.getString(3)),input.operacion());
        if(!anteriores.isEmpty()){
            var r=anteriores.get(0);if(r.punto()!=id||r.actor()!=actor||!r.huella().equals(huella))throw conflicto("Esa operación ya se utilizó con otro destino o contenido.");
            return estado(id,codigo); // Recupera el estado actual sin volver a aplicar un comando anterior.
        }
        boolean pertenece=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.configuracion_definicion_punto d JOIN lamontana.configuracion_version c USING(id_configuracion_version) WHERE d.id_punto_entrega=? AND c.estado IN ('ACTIVA','EN_PREPARACION','PROGRAMADA'))",Boolean.class,id));
        if(!pertenece&&new RedPuntosRepositorio(jdbc).revision(codigo)==null)throw conflicto("El punto ya no pertenece a la red ni a la preparación actual. Actualizá el panel antes de continuar.");
        var actual=estado(id,codigo);if(actual.version()!=input.version())throw conflicto("La disponibilidad cambió. Actualizá el estado y elegí nuevamente la acción.");
        if(actual.estado().equals(input.estado().name()))throw conflicto("El punto ya tiene ese estado. No se registró otro cambio.");
        jdbc.update("""
                INSERT INTO lamontana.disponibilidad_punto_entrega(id_punto_entrega,estado,version,id_actor,fecha_actualizacion)
                VALUES (?,?,?,?,clock_timestamp()) ON CONFLICT(id_punto_entrega) DO UPDATE SET
                estado=excluded.estado,version=excluded.version,id_actor=excluded.id_actor,fecha_actualizacion=excluded.fecha_actualizacion
                """,id,input.estado().name(),actual.version()+1,actor);
        jdbc.update("INSERT INTO lamontana.evento_disponibilidad_punto(id_operacion,id_punto_entrega,id_actor,hash_solicitud,estado_anterior,estado_nuevo,version_anterior,version_nueva) VALUES (?,?,?,?,?,?,?,?)",input.operacion(),id,actor,huella,actual.version()==0?null:actual.estado(),input.estado().name(),actual.version(),actual.version()+1);
        return estado(id,codigo);
    }
    private Disponibilidad estado(long id,UUID codigo){
        var rows=jdbc.query("SELECT d.estado,d.version,d.fecha_actualizacion,u.nombre||' '||u.apellido AS actor FROM lamontana.disponibilidad_punto_entrega d JOIN lamontana.usuario u ON u.id_usuario=d.id_actor WHERE d.id_punto_entrega=?",(rs,row)->new Disponibilidad(codigo,rs.getString("estado"),rs.getLong("version"),rs.getTimestamp("fecha_actualizacion").toInstant(),rs.getString("actor")),id);
        return rows.isEmpty()?new Disponibilidad(codigo,"SIN_DEFINIR",0,null,null):rows.get(0);
    }
    private ResponseStatusException conflicto(String message){return new ResponseStatusException(HttpStatus.CONFLICT,message);}
}
