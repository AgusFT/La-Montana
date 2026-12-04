//#region ENCABEZADO · OrganizacionService.java
/*
 * ========================================================================
 * ARCHIVO: OrganizacionService.java
 * ========================================================================
 * FUNCIÓN
 * Administra sucursales y empleados, sus horarios, asignaciones y permisos. Valida cambios
 * concurrentes, audita modificaciones y resuelve el contexto autorizado de operación.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] OrganizacionService(JdbcTemplate jdbc, PasswordEncoder encoder,
 *   ar.com.lamontana.identidad.CredencialService credenciales)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [private] void bloquearOrganizacion()
 * - [public] List<Sucursal> sucursales()
 * - [public] UUID crearSucursal(NuevaSucursal in, String actor)
 * - [public] Sucursal actualizarSucursal(UUID codigo, EdicionSucursal in, String actor)
 * - [public] void eliminarSucursal(UUID codigo, long version, String huella, String actor): baja definitiva con revisión de vínculos.
 * - [private] void validarDesactivacion(UUID codigo)
 * - [public] List<Empleado> empleados()
 * - [public] UUID crearEmpleado(NuevoEmpleado in, String actor)
 * - [public] Empleado actualizarEmpleado(UUID codigo, EdicionEmpleado in, String actor)
 * - [public] Contexto contexto(String actor)
 * - [public] Sucursal sucursalAutorizada(String actor, UUID codigo)
 * - [public] void exigirPermiso(String actor, String permiso)
 * - [private] void validarAsignaciones(List<UUID> sucursales, List<String> permisos, String
 *   estado, List<UUID> existentes)
 * - [private] void asignar(Long usuario, List<UUID> nuevasSucursales, List<String> nuevosPermisos,
 *   String actor)
 * - [private] List<UUID> asignaciones(Long id)
 * - [private] List<String> permisos(Long id)
 * - [private] List<String> permisosDisponibles()
 * - [private] Long idUsuario(String correo)
 * - [private] Empleado buscarEmpleado(UUID codigo)
 * - [private] Sucursal buscarSucursal(UUID codigo)
 * - [private] Empleado empleado(ResultSet rs, int row) throws SQLException
 * - [private] Sucursal sucursal(ResultSet rs, int row) throws SQLException
 * - [private] void auditar(String actor, String tipo, UUID codigo, long version)
 * - [private] List<HorarioAtencion.Dia> horario(long sucursal)
 * - [private] void guardarHorario(UUID codigo, List<HorarioAtencion.Dia> dias)
 * - [private] String opcional(String value)
 * - [private] String correo(String value)
 * - [private] ResponseStatusException desactualizado()
 * - [private] ResponseStatusException error(HttpStatus status, String mensaje)
 *   Construye un error HTTP controlado.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - OrganizacionService (clase).
 * - OrganizacionService.Contexto (record).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.organizacion;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ar.com.lamontana.organizacion.EmpleadoController.*;
import ar.com.lamontana.organizacion.SucursalController.*;

@Service
public class OrganizacionService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final ar.com.lamontana.identidad.CredencialService credenciales;
    public OrganizacionService(JdbcTemplate jdbc, PasswordEncoder encoder, ar.com.lamontana.identidad.CredencialService credenciales) { this.jdbc = jdbc; this.encoder = encoder; this.credenciales=credenciales; }

    // Ordena cambios de asignaciones y bajas para conservar al menos una sucursal activa por empleado.
    private void bloquearOrganizacion() {
        // Mismo orden para cambios de organización, guardado y activación del motor.
        jdbc.execute("SELECT pg_advisory_xact_lock(764003)");
        jdbc.execute("SELECT pg_advisory_xact_lock(764001)");
    }

    public List<Sucursal> sucursales() {
        return jdbc.query("SELECT * FROM lamontana.sucursal WHERE eliminada_en IS NULL ORDER BY nombre,codigo", this::sucursal);
    }

    @Transactional
    public UUID crearSucursal(NuevaSucursal in, String actor) {
        bloquearOrganizacion(); HorarioAtencion.validar(in.horarioAtencion());
        String zona = UbicacionSucursal.zona(in.provincia(), in.zonaHoraria(), in.horarioAtencion() == null);
        UUID codigo = UUID.randomUUID();
        int creadas = jdbc.update("""
                INSERT INTO lamontana.sucursal
                (codigo_publico,codigo,nombre,calle,numero,localidad,provincia,codigo_postal,correo,telefono,zona_horaria,estado,id_usuario_alta)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,'ACTIVA',?) ON CONFLICT (codigo) DO NOTHING
                """, codigo, in.codigo().toUpperCase(Locale.ROOT), in.nombre().strip(), in.calle().strip(), in.numero().strip(),
                in.localidad().strip(), in.provincia().strip(), in.codigoPostal().strip(), opcional(in.correo()), opcional(in.telefono()), zona, idUsuario(actor));
        if (creadas == 0) throw error(HttpStatus.CONFLICT, "Ya existe una sucursal con ese código.");
        guardarHorario(codigo, in.horarioAtencion());
        if(Boolean.TRUE.equals(in.propuestaMatriz()))proponerMatriz(codigo,actor);
        auditar(actor, "ALTA_SUCURSAL", codigo, 0);
        return codigo;
    }

    @Transactional
    public Sucursal actualizarSucursal(UUID codigo, EdicionSucursal in, String actor) {
        bloquearOrganizacion();
        Sucursal actual = buscarSucursal(codigo);
        // Una ficha anterior sin horario puede conservarlo sin definir al usar la API v6.
        var dias = in.horarioAtencion() != null && in.horarioAtencion().isEmpty() && actual.horarioAtencion().isEmpty()
            ? null : in.horarioAtencion();
        HorarioAtencion.validar(dias);
        String zona = UbicacionSucursal.zona(in.provincia(), in.zonaHoraria(), dias == null);
        if (actual.version() != in.version()) throw desactualizado();
        if (!actual.codigo().equals(in.codigo().toUpperCase(Locale.ROOT))) throw error(HttpStatus.BAD_REQUEST, "El código de la sucursal no se modifica.");
        if ("DESACTIVADA".equals(in.estado())) validarDesactivacion(codigo);
        if(Boolean.TRUE.equals(in.propuestaMatriz())&&!"ACTIVA".equals(in.estado()))throw error(HttpStatus.CONFLICT,"La propuesta de casa matriz debe ser una sucursal activa.");
        if(Boolean.TRUE.equals(in.propuestaMatriz()))proponerMatriz(codigo,actor);
        jdbc.update("""
                UPDATE lamontana.sucursal SET nombre=?,calle=?,numero=?,localidad=?,provincia=?,codigo_postal=?,correo=?,telefono=?,zona_horaria=?,
                fecha_desactivacion=CASE WHEN ?='DESACTIVADA' THEN COALESCE(fecha_desactivacion,now()) ELSE NULL END,estado=?,version=version+1,
                propuesta_matriz=CASE WHEN ?='DESACTIVADA' THEN false ELSE COALESCE(?,propuesta_matriz) END
                WHERE codigo_publico=?
                """, in.nombre().strip(), in.calle().strip(), in.numero().strip(), in.localidad().strip(), in.provincia().strip(),
                in.codigoPostal().strip(), opcional(in.correo()), opcional(in.telefono()), zona, in.estado(), in.estado(),in.estado(),in.propuestaMatriz(), codigo);
        guardarHorario(codigo, dias);
        auditar(actor, "EDICION_SUCURSAL", codigo, actual.version()+1);
        return buscarSucursal(codigo);
    }

    public record Vinculo(String grupo,String nombre,String destino,boolean bloquea,String revision) {}
    public record Impacto(long version,String huella,List<Vinculo> vinculos) {}

    @Transactional
    public Impacto impactoBaja(UUID codigo,String actor) {
        bloquearOrganizacion();
        exigirAdministrador(actor,false);
        return impacto(buscarSucursal(codigo));
    }

    private Impacto impacto(Sucursal sucursal) {
        var vinculos=jdbc.query("""
            SELECT grupo,nombre,destino,bloquea,revision FROM lamontana.vinculo_baja_sucursal
            WHERE id_sucursal=(SELECT id_sucursal FROM lamontana.sucursal WHERE codigo_publico=?)
            ORDER BY grupo,nombre,destino,bloquea,revision
            """,(r,n)->new Vinculo(r.getString(1),r.getString(2),r.getString(3),r.getBoolean(4),r.getString(5)),sucursal.codigoPublico());
        String huella=UUID.nameUUIDFromBytes((sucursal.codigoPublico()+"/"+sucursal.version()+"/"+vinculos)
            .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        return new Impacto(sucursal.version(),huella,vinculos);
    }

    @Transactional
    public void eliminarSucursal(UUID codigo,long version,String huella,String actor) {
        bloquearOrganizacion();
        exigirAdministrador(actor,false);
        var actual=buscarSucursal(codigo);
        if (actual.version()!=version) throw desactualizado();
        validarDesactivacion(codigo);
        var impacto=impacto(actual);
        if (!impacto.huella().equals(huella)) throw error(HttpStatus.CONFLICT,"Revisá nuevamente los vínculos de la sucursal antes de confirmar.");
        if (impacto.vinculos().stream().anyMatch(Vinculo::bloquea))
            throw error(HttpStatus.CONFLICT,"Resolvé los pedidos y asignaciones pendientes que aparecen en el detalle.");

        long id=jdbc.queryForObject("SELECT id_sucursal FROM lamontana.sucursal WHERE codigo_publico=?",Long.class,codigo);
        jdbc.update("UPDATE lamontana.usuario SET version=version+1 WHERE id_usuario IN (SELECT id_usuario FROM lamontana.usuario_sucursal WHERE id_sucursal=? AND activa)",id);
        jdbc.update("UPDATE lamontana.usuario_sucursal SET activa=false,fecha_hasta=now() WHERE id_sucursal=? AND activa",id);
        jdbc.update("DELETE FROM lamontana.sucursal_responsable WHERE id_sucursal=?",id);
        jdbc.update("DELETE FROM lamontana.disponibilidad_sucursal WHERE id_sucursal=?",id);
        jdbc.update("DELETE FROM lamontana.sucursal_horario_atencion WHERE id_sucursal=?",id);
        retirarConfiguracionDeBorrador(id);
        jdbc.update("""
            WITH nuevas AS (
                INSERT INTO lamontana.version_red_punto(id_punto_entrega,version,definicion,id_actor,id_operacion,huella)
                SELECT a.id_punto_entrega,v.version+1,jsonb_set(v.definicion,'{sucursales}',
                    (SELECT coalesce(jsonb_agg(r ORDER BY posicion),'[]') FROM jsonb_array_elements(v.definicion->'sucursales')
                     WITH ORDINALITY AS rutas(r,posicion) WHERE r->>'sucursal'<>?)),?,gen_random_uuid(),?
                FROM lamontana.red_punto_actual a JOIN lamontana.version_red_punto v USING(id_version_red_punto)
                WHERE (v.definicion->'sucursales') @> jsonb_build_array(jsonb_build_object('sucursal',?::text))
                RETURNING id_punto_entrega,id_version_red_punto)
            UPDATE lamontana.red_punto_actual a SET id_version_red_punto=n.id_version_red_punto
            FROM nuevas n WHERE n.id_punto_entrega=a.id_punto_entrega
            """,codigo.toString(),idUsuario(actor),huella,codigo.toString());
        jdbc.update("""
            UPDATE lamontana.sucursal SET estado='DESACTIVADA',eliminada_en=now(),propuesta_matriz=false,
                fecha_desactivacion=coalesce(fecha_desactivacion,now()),version=version+1 WHERE id_sucursal=?
            """,id);
        auditar(actor,"ELIMINACION_SUCURSAL",codigo,version+1);
    }

    private void retirarConfiguracionDeBorrador(long id) {
        String borrador=" AND id_configuracion_version IN (SELECT id_configuracion_version FROM lamontana.configuracion_version WHERE estado='EN_PREPARACION')";
        int cambios=jdbc.update("UPDATE lamontana.configuracion_impresora SET id_sucursal_ubicacion=NULL WHERE id_sucursal_ubicacion=?"+borrador,id);
        cambios+=jdbc.update("UPDATE lamontana.configuracion_entrega SET id_sucursal_matriz=NULL,matriz_confirmada=false WHERE id_sucursal_matriz=?"+borrador,id);
        cambios+=jdbc.update("DELETE FROM lamontana.franja_entrega WHERE id_configuracion_punto_entrega IN (SELECT id_configuracion_punto_entrega FROM lamontana.configuracion_punto_entrega WHERE id_sucursal=?"+borrador+")",id);
        cambios+=jdbc.update("DELETE FROM lamontana.configuracion_punto_entrega WHERE id_sucursal=?"+borrador,id);
        cambios+=jdbc.update("DELETE FROM lamontana.configuracion_horario_sucursal WHERE id_sucursal=?"+borrador,id);
        cambios+=jdbc.update("DELETE FROM lamontana.sucursal_servicio WHERE id_sucursal=?"+borrador,id);
        // El borrador inicial conserva la versión 1 hasta que se elige su modelo.
        if (cambios>0) jdbc.update("""
            UPDATE lamontana.configuracion_version SET version=CASE WHEN modelo IS NULL THEN version ELSE version+1 END,
                fecha_actualizacion=clock_timestamp() WHERE estado='EN_PREPARACION'
            """);
    }

    private void validarDesactivacion(UUID codigo) {
        boolean matriz=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM lamontana.configuracion_entrega e
            JOIN lamontana.configuracion_version c USING(id_configuracion_version)
            JOIN lamontana.sucursal s ON s.id_sucursal=e.id_sucursal_matriz
            WHERE s.codigo_publico=? AND c.estado IN ('ACTIVA','PROGRAMADA'))
            """,Boolean.class,codigo));
        if(matriz)throw error(HttpStatus.CONFLICT,"Esta sucursal es la casa matriz vigente o programada. Activá una configuración con otra matriz, o cancelá la programada, antes de desactivarla.");
        Integer sinAlternativa = jdbc.queryForObject("""
                SELECT count(*) FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol)
                WHERE u.estado='ACTIVO' AND r.codigo='EMPLEADO' AND NOT EXISTS(SELECT 1 FROM lamontana.cuenta_punto cp WHERE cp.id_usuario=u.id_usuario)
                AND EXISTS (SELECT 1 FROM lamontana.usuario_sucursal us JOIN lamontana.sucursal s USING(id_sucursal)
                            WHERE us.id_usuario=u.id_usuario AND us.activa AND s.codigo_publico=?)
                AND NOT EXISTS (SELECT 1 FROM lamontana.usuario_sucursal us JOIN lamontana.sucursal s USING(id_sucursal)
                                WHERE us.id_usuario=u.id_usuario AND us.activa AND s.estado='ACTIVA' AND s.codigo_publico<>?)
                """, Integer.class, codigo, codigo);
        if (sinAlternativa != null && sinAlternativa > 0) throw error(HttpStatus.CONFLICT, "Reasigná o desactivá los empleados que quedarían sin una sucursal activa.");
    }

    private void proponerMatriz(UUID codigo,String actor){
        var anteriores=jdbc.query("UPDATE lamontana.sucursal SET propuesta_matriz=false,version=version+1 WHERE propuesta_matriz AND codigo_publico<>? RETURNING codigo_publico,version",
            (rs,row)->new Object[]{rs.getObject(1,UUID.class),rs.getLong(2)},codigo);
        for(var anterior:anteriores)auditar(actor,"EDICION_SUCURSAL",(UUID)anterior[0],(Long)anterior[1]);
        // Solo una propuesta: la matriz efectiva pertenece a cada versión del motor.
        jdbc.update("UPDATE lamontana.sucursal SET propuesta_matriz=true WHERE codigo_publico=?",codigo);
    }

    public List<Empleado> empleados() {
        return jdbc.query("""
                SELECT u.*,r.codigo AS rol FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol)
                WHERE u.eliminado_en IS NULL AND r.codigo='EMPLEADO' AND NOT EXISTS(SELECT 1 FROM lamontana.cuenta_punto cp WHERE cp.id_usuario=u.id_usuario) ORDER BY u.apellido,u.nombre,u.codigo_publico
                """, this::empleado);
    }

    @Transactional
    public UUID crearEmpleado(NuevoEmpleado in, String actor) {
        bloquearOrganizacion();
        boolean admin = "ADMIN_ADMIN".equals(in.rol());
        boolean local=Boolean.TRUE.equals(in.correoLocal());
        exigirAdministrador(actor,admin);
        if (admin && local) throw error(HttpStatus.BAD_REQUEST,"El administrador necesita un correo real.");
        validarPersonal(admin,in.sucursales(),in.permisos(),"ACTIVO",List.of(),Boolean.TRUE.equals(in.encargadoSucursal()),Boolean.TRUE.equals(in.repartidor()));
        UUID codigo = UUID.randomUUID();
        var ids = jdbc.query("""
                INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado,debe_cambiar_contrasena,correo_local)
                VALUES (?,(SELECT id_rol FROM lamontana.rol WHERE codigo=?),?,?,?,?,'ACTIVO',?,?)
                ON CONFLICT DO NOTHING RETURNING id_usuario
                """, (rs,row)->rs.getLong(1), codigo, admin?"ADMIN_ADMIN":"EMPLEADO", correo(in.correo()), encoder.encode(in.contrasena()), in.nombre().strip(), in.apellido().strip(), !local,local);
        if (ids.isEmpty()) throw error(HttpStatus.CONFLICT, "Ya existe una cuenta con ese correo.");
        asignar(ids.get(0), in.sucursales(), in.permisos(), actor);
        actualizarRepartidor(ids.get(0), Boolean.TRUE.equals(in.repartidor()), true);
        actualizarEncargado(ids.get(0),Boolean.TRUE.equals(in.encargadoSucursal()),in.sucursales(),actor);
        auditar(actor, admin?"ALTA_ADMINISTRADOR":"ALTA_EMPLEADO", codigo, 0);
        return codigo;
    }

    @Transactional
    public Empleado actualizarEmpleado(UUID codigo, EdicionEmpleado in, String actor) {
        bloquearOrganizacion();
        Empleado actual = buscarEmpleado(codigo);
        if (actual.version() != in.version()) throw desactualizado();
        boolean admin = "ADMIN_ADMIN".equals(actual.rol());
        exigirAdministrador(actor,admin);
        boolean encargado = in.encargadoSucursal() == null ? actual.encargadoSucursal() : in.encargadoSucursal();
        boolean repartidor = in.repartidor() == null ? actual.repartidor() : in.repartidor();
        validarPersonal(admin,in.sucursales(),in.permisos(),in.estado(),actual.sucursales(),encargado,repartidor);
        Long id = idUsuario(actual.correo());
        jdbc.update("""
                UPDATE lamontana.usuario SET nombre=?,apellido=?,correo=?,estado=?,version=version+1,
                correo_verificado_en=CASE WHEN correo=? THEN correo_verificado_en ELSE NULL END,
                fecha_desactivacion=CASE WHEN ?='DESACTIVADO' THEN COALESCE(fecha_desactivacion,now()) ELSE NULL END
                WHERE id_usuario=?
                """, in.nombre().strip(), in.apellido().strip(), correo(in.correo()), in.estado(), correo(in.correo()), in.estado(), id);
        asignar(id, in.sucursales(), in.permisos(), actor);
        actualizarRepartidor(id, repartidor, "ACTIVO".equals(in.estado()));
        actualizarEncargado(id,encargado&&"ACTIVO".equals(in.estado()),in.sucursales(),actor);
        if ("DESACTIVADO".equals(in.estado()) || !actual.correo().equals(correo(in.correo()))) {
            credenciales.revocar(id);
            jdbc.update("DELETE FROM lamontana.sesion_http WHERE principal_name=?", actual.correo());
        }
        auditar(actor, admin?"EDICION_ADMINISTRADOR":"EDICION_EMPLEADO", codigo, actual.version()+1);
        return buscarEmpleado(codigo);
    }

    private void validarPersonal(boolean admin,List<UUID> sucursales,List<String> permisos,String estado,List<UUID> anteriores,boolean encargado,boolean repartidor) {
        if (admin) {
            if (!sucursales.isEmpty() || !permisos.isEmpty() || encargado || repartidor)
                throw error(HttpStatus.BAD_REQUEST,"El administrador tiene alcance general y no recibe asignaciones de empleado.");
            return;
        }
        validarAsignaciones(sucursales,permisos,estado,anteriores);
        validarEncargado(encargado,estado,sucursales);
    }

    private void exigirAdministrador(String actor,boolean propietario) {
        var permitido=jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol)
            WHERE u.correo=? AND u.estado='ACTIVO' AND r.activo AND r.codigo='ADMIN_ADMIN'
              AND NOT u.es_soporte AND (NOT ? OR u.es_administrador_propietario))
            """,Boolean.class,actor,propietario);
        if (!Boolean.TRUE.equals(permitido)) throw error(HttpStatus.FORBIDDEN,propietario
            ? "Solo el propietario puede gestionar administradores." : "Se requiere un administrador de la imprenta.");
    }

    public List<Empleado> administradores(String actor) {
        exigirAdministrador(actor,true);
        return jdbc.query("""
            SELECT u.*,r.codigo AS rol FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol)
            WHERE r.codigo='ADMIN_ADMIN' AND NOT u.es_soporte AND NOT u.es_administrador_propietario
              AND u.eliminado_en IS NULL ORDER BY u.apellido,u.nombre,u.codigo_publico
            """,this::empleado);
    }

    @Transactional
    public void eliminarCuenta(UUID codigo,long version,String actor) {
        bloquearOrganizacion();
        var cuenta=buscarEmpleado(codigo);
        exigirAdministrador(actor,"ADMIN_ADMIN".equals(cuenta.rol()));
        if (cuenta.version()!=version) throw desactualizado();
        if (!"DESACTIVADO".equals(cuenta.estado())) throw error(HttpStatus.CONFLICT,"Primero desactivá la cuenta.");
        long id=idUsuario(cuenta.correo());
        asignar(id,List.of(),List.of(),actor);
        jdbc.update("UPDATE lamontana.usuario SET eliminado_en=now(),version=version+1 WHERE id_usuario=?",id);
        credenciales.revocar(id);
        jdbc.update("DELETE FROM lamontana.sesion_http WHERE principal_name=?",cuenta.correo());
        auditar(actor,"ELIMINACION_CUENTA",codigo,version+1);
    }

    @Transactional
    public void cambiarClaveLocal(UUID codigo,ClaveLocal datos,String actor) {
        bloquearOrganizacion();
        exigirAdministrador(actor,false);
        var cuenta=buscarEmpleado(codigo);
        if (!cuenta.correoLocal() || !"ACTIVO".equals(cuenta.estado()))
            throw error(HttpStatus.CONFLICT,"La cuenta debe ser un empleado activo con correo de prueba local.");
        if (cuenta.version()!=datos.version()) throw desactualizado();
        credenciales.reemplazarClaveLocal(cuenta.correo(),datos.contrasena());
        auditar(actor,"CAMBIO_CLAVE_LOCAL",codigo,cuenta.version()+1);
    }

    public Contexto contexto(String actor) {
        String rol = jdbc.queryForObject("""
                SELECT r.codigo FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol)
                WHERE u.correo=? AND u.estado='ACTIVO' AND r.activo
                """, String.class, actor);
        if ("ADMIN_ADMIN".equals(rol)) return new Contexto(
                jdbc.query("SELECT * FROM lamontana.sucursal WHERE estado='ACTIVA' ORDER BY nombre,codigo", this::sucursal), permisosDisponibles());
        if (!"EMPLEADO".equals(rol)) throw error(HttpStatus.FORBIDDEN, "No tenés acceso a la operación interna.");
        Long id = idUsuario(actor);
        Long punto=ar.com.lamontana.puntos.CuentaPuntoAcceso.punto(jdbc,actor);
        if(punto!=null){
            boolean cobros=Boolean.TRUE.equals(jdbc.queryForObject("SELECT cobros AND activa FROM lamontana.cuenta_punto WHERE id_punto_entrega=?",Boolean.class,punto));
            return new Contexto(jdbc.query("SELECT DISTINCT s.* FROM lamontana.sucursal s JOIN lamontana.pedido_actual p USING(id_sucursal) JOIN lamontana.reserva_entrega r USING(id_pedido) JOIN lamontana.punto_entrega pt ON pt.codigo_publico=r.destino_publico WHERE pt.id_punto_entrega=? AND s.estado='ACTIVA' AND r.modalidad='RETIRO_PUNTO_ENTREGA' AND r.estado IN ('ACTIVA','CUMPLIDA')",this::sucursal,punto),cobros?List.of("GESTIONAR_ENTREGAS","CERRAR_PEDIDOS","REGISTRAR_COBRO","ACREDITAR_PAGO"):List.of("GESTIONAR_ENTREGAS","CERRAR_PEDIDOS"));
        }
        var asignados=permisos(id);
        UUID caja = jdbc.query("""
                SELECT s.codigo_publico FROM lamontana.sucursal_responsable sr
                JOIN lamontana.usuario_sucursal us USING(id_sucursal,id_usuario)
                JOIN lamontana.sucursal s USING(id_sucursal)
                WHERE sr.id_usuario=? AND us.activa AND s.estado='ACTIVA'
                """, (rs,n) -> rs.getObject(1,UUID.class), id).stream().findFirst().orElse(null);
        if(caja==null&&asignados.isEmpty()&&Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM lamontana.cuenta_repartidor WHERE id_usuario=? AND activa)",Boolean.class,id)))
            return new Contexto(List.of(),asignados);
        var sucursales = jdbc.query("""
                SELECT s.* FROM lamontana.sucursal s JOIN lamontana.usuario_sucursal us USING(id_sucursal)
                WHERE us.id_usuario=? AND us.activa AND s.estado='ACTIVA' ORDER BY s.nombre,s.codigo
                """, this::sucursal, id);
        return new Contexto(sucursales, asignados, caja);
    }

    public Sucursal sucursalAutorizada(String actor, UUID codigo) {
        return contexto(actor).sucursales().stream().filter(s -> s.codigoPublico().equals(codigo)).findFirst()
                .orElseThrow(() -> error(HttpStatus.FORBIDDEN, "No tenés acceso a esta sucursal o no está activa."));
    }

    public void exigirPermiso(String actor, String permiso) {
        if (!contexto(actor).permisos().contains(permiso)) throw error(HttpStatus.FORBIDDEN, "No tenés el permiso requerido.");
    }

    /** Proyección para prácticas individuales. Evita consultar nombres, domicilios y pedidos de la imprenta. */
    public Optional<List<String>> permisosConSucursalActiva(long idEmpleado) {
        boolean asignado = Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM lamontana.usuario_sucursal us JOIN lamontana.sucursal s USING(id_sucursal)
                               WHERE us.id_usuario=? AND us.activa AND s.estado='ACTIVA')
                """, Boolean.class, idEmpleado));
        return asignado ? Optional.of(permisos(idEmpleado)) : Optional.empty();
    }

    private void validarAsignaciones(List<UUID> sucursales, List<String> permisos, String estado, List<UUID> existentes) {
        if (new HashSet<>(sucursales).size() != sucursales.size() || new HashSet<>(permisos).size() != permisos.size()) {
            throw error(HttpStatus.BAD_REQUEST, "Las sucursales y los permisos no pueden repetirse.");
        }
        if ("ACTIVO".equals(estado) && sucursales.isEmpty()) throw error(HttpStatus.BAD_REQUEST, "Un empleado activo necesita al menos una sucursal activa.");
        int activas = 0;
        for (UUID sucursal : sucursales) {
            boolean activa = Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.sucursal WHERE codigo_publico=? AND estado='ACTIVA')", Boolean.class, sucursal));
            if (activa) activas++;
            else if (!existentes.contains(sucursal)) throw error(HttpStatus.BAD_REQUEST, "Las nuevas asignaciones requieren sucursales activas existentes.");
        }
        if ("ACTIVO".equals(estado) && activas == 0) throw error(HttpStatus.BAD_REQUEST, "Un empleado activo necesita al menos una sucursal activa.");
        if (!permisosDisponibles().containsAll(permisos)) throw error(HttpStatus.BAD_REQUEST, "Hay permisos no admitidos.");
    }

    private void validarEncargado(boolean encargado,String estado,List<UUID> sucursales){
        if(encargado&&(!"ACTIVO".equals(estado)||sucursales.size()!=1))throw error(HttpStatus.BAD_REQUEST,"Un encargado activo debe tener exactamente una sucursal asignada.");
    }

    private void actualizarEncargado(long usuario,boolean encargado,List<UUID> sucursales,String actor){
        jdbc.update("DELETE FROM lamontana.sucursal_responsable WHERE id_usuario=?",usuario);
        if(!encargado)return;
        jdbc.update("INSERT INTO lamontana.sucursal_responsable(id_sucursal,id_usuario,asignado_por) SELECT s.id_sucursal,?,? FROM lamontana.sucursal s WHERE s.codigo_publico=? ON CONFLICT(id_sucursal) DO UPDATE SET id_usuario=excluded.id_usuario,asignado_por=excluded.asignado_por,asignado_en=clock_timestamp()",usuario,idUsuario(actor),sucursales.get(0));
    }

    private void asignar(Long usuario, List<UUID> nuevasSucursales, List<String> nuevosPermisos, String actor) {
        List<UUID> actuales = asignaciones(usuario);
        for (UUID sucursal : actuales) if (!nuevasSucursales.contains(sucursal)) {
            jdbc.update("UPDATE lamontana.usuario_sucursal SET activa=false,fecha_hasta=now() WHERE id_usuario=? AND activa AND id_sucursal=(SELECT id_sucursal FROM lamontana.sucursal WHERE codigo_publico=?)", usuario, sucursal);
        }
        for (UUID sucursal : nuevasSucursales) if (!actuales.contains(sucursal)) {
            jdbc.update("INSERT INTO lamontana.usuario_sucursal(id_usuario,id_sucursal) VALUES (?,(SELECT id_sucursal FROM lamontana.sucursal WHERE codigo_publico=?))", usuario, sucursal);
        }
        List<String> anteriores = permisos(usuario);
        for (String permiso : anteriores) if (!nuevosPermisos.contains(permiso)) {
            jdbc.update("UPDATE lamontana.usuario_permiso SET fecha_revocacion=now() WHERE id_usuario=? AND fecha_revocacion IS NULL AND id_permiso=(SELECT id_permiso FROM lamontana.permiso WHERE codigo=?)", usuario, permiso);
        }
        for (String permiso : nuevosPermisos) if (!anteriores.contains(permiso)) {
            jdbc.update("INSERT INTO lamontana.usuario_permiso(id_usuario,id_permiso,id_usuario_otorgante) VALUES (?,(SELECT id_permiso FROM lamontana.permiso WHERE codigo=?),?)", usuario, permiso, idUsuario(actor));
        }
    }

    private List<UUID> asignaciones(Long id) {
        return jdbc.query("SELECT s.codigo_publico FROM lamontana.usuario_sucursal us JOIN lamontana.sucursal s USING(id_sucursal) WHERE us.id_usuario=? AND us.activa ORDER BY s.codigo", (rs,row)->rs.getObject(1, UUID.class), id);
    }
    private List<String> permisos(Long id) {
        return jdbc.query("SELECT p.codigo FROM lamontana.usuario_permiso up JOIN lamontana.permiso p USING(id_permiso) WHERE up.id_usuario=? AND up.fecha_revocacion IS NULL AND p.activo ORDER BY p.codigo", (rs,row)->rs.getString(1), id);
    }
    private void actualizarRepartidor(long usuario, boolean habilitado, boolean empleadoActivo) {
        if (habilitado) jdbc.update("""
                INSERT INTO lamontana.cuenta_repartidor(id_usuario,activa) VALUES (?,?)
                ON CONFLICT(id_usuario) DO UPDATE SET activa=excluded.activa,actualizado_en=now()
                """, usuario, empleadoActivo);
        else jdbc.update("UPDATE lamontana.cuenta_repartidor SET activa=false,actualizado_en=now() WHERE id_usuario=?", usuario);
    }
    private List<String> permisosDisponibles() { return jdbc.queryForList("SELECT codigo FROM lamontana.permiso WHERE activo ORDER BY codigo", String.class); }
    private Long idUsuario(String correo) { return jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE correo=?", Long.class, correo); }
    private Empleado buscarEmpleado(UUID codigo) {
        return jdbc.query("SELECT u.*,r.codigo AS rol FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol) WHERE u.codigo_publico=? AND u.eliminado_en IS NULL AND NOT u.es_soporte AND NOT u.es_administrador_propietario AND r.codigo IN ('EMPLEADO','ADMIN_ADMIN') AND NOT EXISTS(SELECT 1 FROM lamontana.cuenta_punto cp WHERE cp.id_usuario=u.id_usuario)", this::empleado, codigo)
                .stream().findFirst().orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Empleado inexistente."));
    }
    private Sucursal buscarSucursal(UUID codigo) {
        return jdbc.query("SELECT * FROM lamontana.sucursal WHERE codigo_publico=? AND eliminada_en IS NULL", this::sucursal, codigo)
                .stream().findFirst().orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Sucursal inexistente."));
    }
    private Empleado empleado(ResultSet rs, int row) throws SQLException {
        long id = rs.getLong("id_usuario");
        boolean repartidor=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.cuenta_repartidor WHERE id_usuario=? AND activa)",Boolean.class,id));
        boolean encargado=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.sucursal_responsable WHERE id_usuario=?)",Boolean.class,id));
        return new Empleado(rs.getObject("codigo_publico", UUID.class), rs.getString("nombre"), rs.getString("apellido"), rs.getString("correo"), rs.getString("estado"), rs.getLong("version"), asignaciones(id), permisos(id), repartidor,encargado,rs.getString("rol"),rs.getBoolean("correo_local"));
    }
    private Sucursal sucursal(ResultSet rs, int row) throws SQLException {
        boolean pausada=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.disponibilidad_sucursal WHERE id_sucursal=? AND estado='PAUSADA')",Boolean.class,rs.getLong("id_sucursal")));
        var responsable=jdbc.query("SELECT u.nombre||' '||u.apellido,coalesce(u.alias_acceso,u.correo) FROM lamontana.sucursal_responsable sr JOIN lamontana.usuario u USING(id_usuario) WHERE sr.id_sucursal=? AND u.estado='ACTIVO'",(r,n)->new String[]{r.getString(1),r.getString(2)},rs.getLong("id_sucursal")).stream().findFirst().orElse(null);
        return new Sucursal(rs.getObject("codigo_publico", UUID.class), rs.getString("codigo"), rs.getString("nombre"), rs.getString("calle"), rs.getString("numero"), rs.getString("localidad"), rs.getString("provincia"), rs.getString("codigo_postal"), rs.getString("correo"), rs.getString("telefono"), rs.getString("zona_horaria"), rs.getString("estado"), rs.getLong("version"), horario(rs.getLong("id_sucursal")),rs.getBoolean("propuesta_matriz"),Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.configuracion_entrega e JOIN lamontana.configuracion_version c USING(id_configuracion_version) WHERE e.id_sucursal_matriz=? AND c.estado='ACTIVA')",Boolean.class,rs.getLong("id_sucursal"))),responsable==null?null:responsable[0],responsable==null?null:responsable[1],pausada);
    }
    private void auditar(String actor, String tipo, UUID codigo, long version) {
        jdbc.update("INSERT INTO lamontana.evento_organizacion(id_usuario_actor,tipo,codigo_publico_objeto,version) VALUES (?,?,?,?)", idUsuario(actor), tipo, codigo, version);
    }
    private List<HorarioAtencion.Dia> horario(long sucursal) {
        return jdbc.query("SELECT dia_semana,habilitado,to_char(hora_desde,'HH24:MI'),to_char(hora_hasta,'HH24:MI') FROM lamontana.sucursal_horario_atencion WHERE id_sucursal=? ORDER BY dia_semana",
            (rs,row) -> new HorarioAtencion.Dia(rs.getInt(1),rs.getBoolean(2),rs.getString(3),rs.getString(4)), sucursal);
    }
    private void guardarHorario(UUID codigo, List<HorarioAtencion.Dia> dias) {
        if (dias == null) return;
        long id = jdbc.queryForObject("SELECT id_sucursal FROM lamontana.sucursal WHERE codigo_publico=?", Long.class, codigo);
        jdbc.update("DELETE FROM lamontana.sucursal_horario_atencion WHERE id_sucursal=?", id);
        for (var dia : dias) jdbc.update("INSERT INTO lamontana.sucursal_horario_atencion(id_sucursal,dia_semana,habilitado,hora_desde,hora_hasta) VALUES (?,?,?,?,?)",
            id, dia.dia(), dia.habilitado(), dia.apertura()==null?null:Time.valueOf(LocalTime.parse(dia.apertura())), dia.cierre()==null?null:Time.valueOf(LocalTime.parse(dia.cierre())));
    }
    private String opcional(String value) { return value == null || value.isBlank() ? null : value.strip(); }
    private String correo(String value) { return value.strip().toLowerCase(Locale.ROOT); }
    private ResponseStatusException desactualizado() { return error(HttpStatus.CONFLICT, "Los datos cambiaron. Actualizá el listado antes de guardar nuevamente."); }
    private ResponseStatusException error(HttpStatus status, String mensaje) { return new ResponseStatusException(status, mensaje); }
    public record Contexto(List<Sucursal> sucursales, List<String> permisos, UUID cajaSucursal) {
        public Contexto(List<Sucursal> sucursales, List<String> permisos) { this(sucursales,permisos,null); }
    }
}
