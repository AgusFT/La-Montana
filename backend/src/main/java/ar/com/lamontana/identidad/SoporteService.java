package ar.com.lamontana.identidad;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SoporteService {
    public static final String CORREO_CANONICO = "soporteyg@yg-soluciones.com";
    private static final String IDENTIDAD_VISIBLE = "SoporteYG@yg-soluciones.com";
    private final JdbcTemplate jdbc;private final PasswordEncoder encoder;
    public SoporteService(JdbcTemplate jdbc,PasswordEncoder encoder){this.jdbc=jdbc;this.encoder=encoder;}

    @Transactional
    public void configurar(String actor, String contrasenaActual, String contrasena) {
        long propietario = administrador(actor, contrasenaActual);
        var cuentas = jdbc.query("""
                UPDATE lamontana.usuario SET hash_contrasena=?, estado='ACTIVO', soporte_sin_configurar=false
                WHERE es_soporte AND soporte_sin_configurar RETURNING id_usuario
                """, (rs, row) -> rs.getLong(1), encoder.encode(contrasena));
        if (cuentas.isEmpty()) throw error(HttpStatus.CONFLICT, "La identidad técnica ya está configurada o no está disponible.");
        long tecnico = cuentas.get(0);
        jdbc.update("INSERT INTO lamontana.evento_soporte(id_usuario,tipo) VALUES (?,'CUENTA_CREADA_BLOQUEADA')", tecnico);
        jdbc.update("INSERT INTO lamontana.evento_soporte(id_usuario,tipo,recurso,resultado) VALUES (?,'ALTA_DESDE_APP',?,200)", propietario, "soporte:"+tecnico);
    }

    public Map<String,Object> estado(String actor) {
        administrador(actor,null);
        var cuentas = jdbc.query("""
                SELECT codigo_publico, NOT soporte_sin_configurar AS configurada,
                       estado='ACTIVO' AND lamontana.soporte_habilitado(id_usuario) AS habilitado
                FROM lamontana.usuario WHERE es_soporte AND correo=?
                """, (rs, row) -> Map.of("codigo_publico",rs.getObject("codigo_publico"),"correo",IDENTIDAD_VISIBLE,"configurada",rs.getBoolean("configurada"),
                        "habilitado",rs.getBoolean("habilitado")), CORREO_CANONICO);
        return Map.of("reservada",!cuentas.isEmpty(),"cuenta",cuentas,"autorizaciones",jdbc.queryForList("SELECT a.id_autorizacion_soporte,a.motivo,a.ticket_yg,CASE WHEN a.estado='VIGENTE' AND a.fecha_fin<=clock_timestamp() THEN 'VENCIDA' ELSE a.estado END AS estado,a.fecha_inicio,a.fecha_fin,a.fecha_revocacion,u.correo AS autorizante FROM lamontana.autorizacion_soporte a JOIN lamontana.usuario u ON u.id_usuario=a.id_usuario_habilitante ORDER BY a.id_autorizacion_soporte DESC LIMIT 25"));
    }
    @Transactional
    public void autorizar(String actor,String contrasena,String motivo,int horas,String ticketId){
        long admin=administrador(actor,contrasena);long soporte=bloquear();cerrarAnteriores(soporte,admin);
        jdbc.update("INSERT INTO lamontana.autorizacion_soporte(id_usuario_soporte,id_usuario_habilitante,motivo,ticket_yg,estado,fecha_inicio,fecha_fin) VALUES (?,?,?,?,'VIGENTE',statement_timestamp(),statement_timestamp()+(? * interval '1 hour'))",soporte,admin,motivo.strip(),ticketId,horas);
        invalidar(soporte);jdbc.update("INSERT INTO lamontana.evento_soporte(id_usuario,tipo) VALUES (?,'AUTORIZACION_OTORGADA')",admin);
    }
    @Transactional
    public void revocar(String actor,String contrasena){long admin=administrador(actor,contrasena);long soporte=bloquear();cerrarAnteriores(soporte,admin);invalidar(soporte);jdbc.update("INSERT INTO lamontana.evento_soporte(id_usuario,tipo) VALUES (?,'AUTORIZACION_REVOCADA')",admin);}
    public void exigirPropietario(String actor) { administrador(actor,null); }
    @Transactional
    public void rotar(String actor,String claveActual,String nueva) {
        long propietario=administrador(actor,claveActual), tecnico=bloquear();
        cerrarAnteriores(tecnico,propietario);
        jdbc.update("UPDATE lamontana.usuario SET hash_contrasena=? WHERE id_usuario=?",encoder.encode(nueva),tecnico);
        invalidar(tecnico);
        jdbc.update("INSERT INTO lamontana.evento_soporte(id_usuario,tipo) VALUES (?,'CLAVE_TECNICA_ROTADA')",propietario);
    }
    private void cerrarAnteriores(long soporte,long admin){jdbc.update("UPDATE lamontana.autorizacion_soporte SET estado=CASE WHEN fecha_fin<=statement_timestamp() THEN 'VENCIDA' ELSE 'REVOCADA' END,id_usuario_revocante=?,fecha_revocacion=clock_timestamp() WHERE id_usuario_soporte=? AND estado='VIGENTE'",admin,soporte);}
    private void invalidar(long id){jdbc.update("UPDATE lamontana.usuario SET version_acceso=version_acceso+1 WHERE id_usuario=?",id);jdbc.update("DELETE FROM lamontana.sesion_http WHERE principal_name=(SELECT correo FROM lamontana.usuario WHERE id_usuario=?)",id);}
    private long bloquear(){var ids=jdbc.query("SELECT id_usuario FROM lamontana.usuario WHERE es_soporte AND NOT soporte_sin_configurar FOR UPDATE",(r,n)->r.getLong(1));if(ids.isEmpty())throw error(HttpStatus.CONFLICT,"Primero definí la contraseña de la cuenta técnica.");return ids.get(0);}
    private long administrador(String actor,String contrasena){var rows=jdbc.queryForList("SELECT u.id_usuario,u.hash_contrasena FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol) WHERE u.correo=? AND u.estado='ACTIVO' AND u.es_administrador_propietario AND NOT u.es_soporte AND r.codigo='ADMIN_ADMIN' AND r.activo FOR UPDATE OF u",actor);if(rows.isEmpty())throw error(HttpStatus.FORBIDDEN,"Sólo el propietario de la imprenta puede gestionar la asistencia.");var row=rows.get(0);if(contrasena!=null&&!encoder.matches(contrasena,(String)row.get("hash_contrasena")))throw error(HttpStatus.BAD_REQUEST,"La contraseña actual no es correcta.");return ((Number)row.get("id_usuario")).longValue();}
    private ResponseStatusException error(HttpStatus status,String mensaje){return new ResponseStatusException(status,mensaje);}
}
