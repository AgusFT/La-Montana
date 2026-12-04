//#region ENCABEZADO · IdentidadService.java
/*
 * ========================================================================
 * ARCHIVO: IdentidadService.java
 * ========================================================================
 * FUNCIÓN
 * Gestiona la creación única del propietario, registro de clientes, carga de usuarios para
 * autenticación y consulta de perfil. Normaliza correos y registra eventos de acceso.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] IdentidadService(JdbcTemplate jdbc, PasswordEncoder encoder, String setupToken)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] EstadoInstalacion estado()
 * - [public] void crearPropietario(IdentidadController.AltaPropietario alta)
 * - [public] UserDetails loadUserByUsername(String username)
 * - [public] void registrarCliente(IdentidadController.RegistroCliente registro)
 * - [public] Perfil perfil(String correo)
 * - [public] void registrarAcceso(String tipo, String correo)
 * - [private] String normalizar(String correo)
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - IdentidadService (clase).
 * - IdentidadService.EstadoInstalacion (record).
 * - IdentidadService.Perfil (record).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.identidad;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class IdentidadService implements UserDetailsService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final String setupToken;

    public IdentidadService(JdbcTemplate jdbc, PasswordEncoder encoder,
                            @Value("${lamontana.instalacion.token}") String setupToken) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.setupToken = setupToken;
    }

    public EstadoInstalacion estado() {
        boolean pendiente = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT completada_en IS NULL FROM lamontana.inicializacion_sistema WHERE unica", Boolean.class));
        return new EstadoInstalacion(pendiente, pendiente && setupToken.length() >= 32);
    }

    @Transactional
    public void crearPropietario(IdentidadController.AltaPropietario alta) {
        boolean pendiente = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT completada_en IS NULL FROM lamontana.inicializacion_sistema WHERE unica FOR UPDATE", Boolean.class));
        if (!pendiente) throw new ResponseStatusException(HttpStatus.CONFLICT, "El propietario ya fue creado.");
        if (setupToken.length() < 32) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Falta habilitar el alta desde la instalación local.");
        if (!MessageDigest.isEqual(setupToken.getBytes(StandardCharsets.UTF_8), alta.token().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El token de instalación no es válido.");
        }
        String correo = normalizar(alta.correo());
        if (SoporteService.CORREO_CANONICO.equals(correo)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ese correo está reservado para Asistencia de YG Soluciones. Usá el correo del propietario.");
        }
        Long id = jdbc.queryForObject("""
                INSERT INTO lamontana.usuario
                  (codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado,es_administrador_propietario)
                VALUES (?,(SELECT id_rol FROM lamontana.rol WHERE codigo='ADMIN_ADMIN'),?,?,?,?, 'ACTIVO',true)
                RETURNING id_usuario
                """, Long.class, UUID.randomUUID(), correo, encoder.encode(alta.contrasena()), alta.nombre().strip(), alta.apellido().strip());
        int reservada = jdbc.update("""
                INSERT INTO lamontana.usuario
                  (codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado,es_soporte,soporte_sin_configurar)
                VALUES (?,(SELECT id_rol FROM lamontana.rol WHERE codigo='ADMIN_ADMIN'),?,?,'Soporte','YG Soluciones','DESACTIVADO',true,true)
                ON CONFLICT DO NOTHING
                """, UUID.randomUUID(), SoporteService.CORREO_CANONICO, encoder.encode("12345678"));
        if (reservada != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se pudo reservar la identidad de Asistencia de YG Soluciones. Revisá si ese correo ya pertenece a una cuenta.");
        }
        jdbc.update("UPDATE lamontana.inicializacion_sistema SET completada_en=now(),id_usuario_propietario=? WHERE unica", id);
        jdbc.update("INSERT INTO lamontana.evento_acceso (tipo,id_usuario) VALUES ('ALTA_PROPIETARIO',?)", id);
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        return jdbc.query("""
                SELECT u.correo,u.hash_contrasena,u.estado,r.codigo,r.activo,u.version_acceso,(NOT u.es_soporte OR lamontana.soporte_habilitado(u.id_usuario)) AS permiso_soporte
                FROM lamontana.usuario u JOIN lamontana.rol r USING (id_rol) WHERE lower(u.correo)=? OR u.alias_acceso=?
                """, (rs, row) -> new UsuarioSesion(rs.getString("correo"), rs.getString("hash_contrasena"),
                rs.getString("codigo"), "ACTIVO".equals(rs.getString("estado")) && rs.getBoolean("activo") && rs.getBoolean("permiso_soporte"),
                rs.getLong("version_acceso")), normalizar(username),normalizar(username))
                .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Credenciales incorrectas"));
    }

    @Transactional
    public void registrarCliente(IdentidadController.RegistroCliente registro) {
        if (estado().requierePropietario()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Todavía no se instaló ninguna imprenta: primero hay que crear al propietario desde Preparar instalación. Después se habilita el registro de clientes.");
        }
        var ids = jdbc.query("""
                INSERT INTO lamontana.usuario
                  (codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado,es_administrador_propietario)
                VALUES (?,(SELECT id_rol FROM lamontana.rol WHERE codigo='CLIENTE'),?,?,?,?, 'ACTIVO',false)
                ON CONFLICT DO NOTHING RETURNING id_usuario
                """, (rs, row) -> rs.getLong(1), UUID.randomUUID(), normalizar(registro.correo()),
                encoder.encode(registro.contrasena()), registro.nombre().strip(), registro.apellido().strip());
        if (ids.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se pudo registrar ese correo. Si ya tenés cuenta, iniciá sesión.");
        jdbc.update("INSERT INTO lamontana.evento_acceso (tipo,id_usuario) VALUES ('REGISTRO_CLIENTE',?)", ids.get(0));
    }

    public Perfil perfil(String correo) {
        return jdbc.queryForObject("""
                SELECT u.codigo_publico,u.nombre,u.apellido,u.correo,r.codigo,u.correo_local,u.correo_verificado_en IS NOT NULL AS verificado,u.debe_cambiar_contrasena,u.es_administrador_propietario,EXISTS(SELECT 1 FROM lamontana.cuenta_punto cp WHERE cp.id_usuario=u.id_usuario) AS punto_retiro,EXISTS(SELECT 1 FROM lamontana.cuenta_repartidor cr WHERE cr.id_usuario=u.id_usuario AND cr.activa) AS repartidor
                FROM lamontana.usuario u JOIN lamontana.rol r USING (id_rol)
                WHERE lower(u.correo)=? AND u.estado='ACTIVO' AND r.activo
                """, (rs, row) -> new Perfil(rs.getObject("codigo_publico", UUID.class), rs.getString("nombre"),
                rs.getString("apellido"), rs.getString("correo"), rs.getString("codigo"),rs.getBoolean("verificado"),rs.getBoolean("debe_cambiar_contrasena"),rs.getBoolean("es_administrador_propietario"),rs.getBoolean("punto_retiro"),rs.getBoolean("repartidor"),rs.getBoolean("correo_local")), normalizar(correo));
    }

    public void registrarAcceso(String tipo, String correo) {
        jdbc.update("INSERT INTO lamontana.evento_acceso (tipo,id_usuario) VALUES (?,(SELECT id_usuario FROM lamontana.usuario WHERE lower(correo)=?))", tipo, normalizar(correo));
    }

    private String normalizar(String correo) { return correo == null ? "" : correo.strip().toLowerCase(Locale.ROOT); }
    public record EstadoInstalacion(boolean requierePropietario, boolean altaHabilitada) {}
    public record Perfil(UUID codigoPublico, String nombre, String apellido, String correo, String rol, boolean correoVerificado, boolean debeCambiarContrasena,boolean propietario,boolean puntoRetiro,boolean repartidor,boolean correoLocal) {}
}
