package ar.com.lamontana.tutorial;

import ar.com.lamontana.organizacion.OrganizacionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Prácticas de una cuenta autenticada. Sólo escribe en las dos tablas del tutorial. */
@RestController
@RequestMapping("/api/tutorial")
public class TutorialController {
    public record Orden(Integer version, @NotNull UUID cuenta, @NotNull UUID operacion,
            @NotNull @Pattern(regexp="iniciar|retomar|pausar|reiniciar|completar|guardar|leer") String accion,
            @NotNull @PositiveOrZero Long intento, @NotNull @PositiveOrZero Long revision,
            @NotBlank @Size(max=48) String paso,
            @NotNull @Size(max=32) Map<@NotBlank @Size(max=48) String,@NotNull @Size(max=256) String> elecciones) {}
    public record Anterior(int version, String estado, long intento, List<String> completados, int total) {}
    public record Vista(int version, String recorrido, List<String> recorridos, List<String> permisos, String estado, long intento, long revision,
                        String paso, List<String> completados, Map<String,String> elecciones, Anterior anterior, String segmento) {}
    private record Cuenta(long id, UUID codigo, String rol, boolean propietario, boolean soporte) {}
    private record Actor(long id, UUID codigo, String recorrido, List<String> recorridos, List<String> permisos) {}
    private record Guardado(long intento, long revision, String estado, int completados, Map<String,String> elecciones, String segmento) {
        static Guardado nuevo() { return new Guardado(0,0,"NUEVO",0,Map.of(),null); }

        Vista vista(Actor actor, Anterior anterior) {
            var pasos = Lecciones.de(actor.recorrido());
            var actual = pasos.get(Math.min(completados, pasos.size()-1));
            var hechos = pasos.subList(0,completados).stream().map(Lecciones.Paso::nombre).toList();
            String visible = Segmentos.admite(actor.recorrido(),actual,actor.permisos(),segmento) ? segmento : null;
            return new Vista(Lecciones.VERSION,actor.recorrido(),actor.recorridos(),actor.permisos(),estado,intento,revision,actual.nombre(),hechos,elecciones,anterior,visible);
        }
    }
    private static final String CLAVE = "id_usuario=? AND recorrido=? AND version_lecciones=?";
    private static final TypeReference<Map<String,String>> ELECCIONES = new TypeReference<>() {};
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;
    private final OrganizacionService organizacion;

    public TutorialController(JdbcTemplate jdbc, OrganizacionService organizacion) {
        this.jdbc = jdbc;
        this.organizacion = organizacion;
    }

    private Actor actor(String correo, String solicitado) {
        var cuenta = jdbc.query("""
                SELECT u.id_usuario,u.codigo_publico,r.codigo,u.es_administrador_propietario,u.es_soporte
                FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol)
                WHERE u.correo=? AND u.estado='ACTIVO' AND r.activo
                AND (NOT u.es_soporte OR lamontana.soporte_habilitado(u.id_usuario))
                """, (r,n) -> new Cuenta(r.getLong(1),r.getObject(2,UUID.class),r.getString(3),r.getBoolean(4),r.getBoolean(5)), correo)
                .stream().findFirst().orElseThrow(TutorialController::sinRecorrido);
        var recorridos = new ArrayList<String>();
        var permisos = new ArrayList<String>();
        boolean punto = ar.com.lamontana.puntos.CuentaPuntoAcceso.punto(jdbc,correo) != null;
        if (cuenta.soporte()) recorridos.add("soporte");
        else if (punto) {
            var cobros = jdbc.query("SELECT cobros FROM lamontana.cuenta_punto WHERE id_usuario=? AND activa",
                    (r,n) -> r.getBoolean(1), cuenta.id());
            if (cobros.isEmpty()) throw sinRecorrido();
            recorridos.add("punto_retiro");
            if (cobros.get(0)) permisos.add("PUNTO_COBROS");
        } else if (cuenta.rol().equals("CLIENTE")) recorridos.add("cliente");
        else {
            if (cuenta.rol().equals("ADMIN_ADMIN") && cuenta.propietario()) recorridos.add("propietario");
            else if (cuenta.rol().equals("EMPLEADO")) {
                recorridos.add("empleado");
                organizacion.permisosConSucursalActiva(cuenta.id()).ifPresent(efectivos -> {
                    permisos.add(Lecciones.SUCURSAL); permisos.addAll(efectivos);
                });
                if (Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM lamontana.sucursal_responsable sr
                    JOIN lamontana.usuario_sucursal us USING(id_sucursal,id_usuario)
                    JOIN lamontana.sucursal s USING(id_sucursal)
                    WHERE sr.id_usuario=? AND us.activa AND s.estado='ACTIVA')
                    """,Boolean.class,cuenta.id()))) permisos.add("CAJA_SUCURSAL");
            }
            if (!recorridos.isEmpty() && Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM lamontana.cuenta_repartidor WHERE id_usuario=? AND activa)",Boolean.class,cuenta.id())))
                recorridos.add("repartidor");
        }
        if (recorridos.isEmpty()) throw sinRecorrido();
        String elegido = solicitado == null ? (cuenta.rol().equals("EMPLEADO") && recorridos.contains("repartidor") ? "repartidor" : recorridos.get(0)) : solicitado;
        if (!recorridos.contains(elegido)) throw sinRecorrido();
        return new Actor(cuenta.id(),cuenta.codigo(),elegido,List.copyOf(recorridos),List.copyOf(permisos));
    }

    @GetMapping
    @Transactional(readOnly=true)
    public Vista leer(Principal sesion, @RequestParam(required=false) String recorrido) {
        var actor = actor(sesion.getName(),recorrido);
        return leerGuardado(actor,false).vista(actor, leerAnterior(actor));
    }

    private Anterior leerAnterior(Actor actor) {
        return jdbc.query("""
                SELECT version_lecciones,estado,intento,pasos_completados FROM lamontana.tutorial_progreso
                WHERE id_usuario=? AND recorrido=? AND version_lecciones<? ORDER BY version_lecciones DESC LIMIT 1
                """, (r,n) -> {
                    var titulos = Lecciones.titulosHistoricos(actor.recorrido(),r.getInt(1));
                    return new Anterior(r.getInt(1),r.getString(2),r.getLong(3),
                            titulos.subList(0,Math.min(r.getInt(4),titulos.size())),titulos.size());
                }, actor.id(), actor.recorrido(), Lecciones.VERSION).stream().findFirst().orElse(null);
    }

    private Guardado leerGuardado(Actor actor, boolean bloquear) {
        String sql = "SELECT intento,revision,estado,pasos_completados,elecciones,segmento FROM lamontana.tutorial_progreso WHERE "
                + CLAVE + (bloquear ? " FOR UPDATE" : "");
        return jdbc.query(sql, (r,n) -> new Guardado(r.getLong(1),r.getLong(2),r.getString(3),r.getInt(4),
                        JSON.readValue(r.getString(5), ELECCIONES),r.getString(6)), actor.id(),actor.recorrido(),Lecciones.VERSION)
                .stream().findFirst().orElseGet(Guardado::nuevo);
    }

    @PostMapping
    @Transactional
    public Vista actuar(@Valid @RequestBody Orden orden, Principal sesion, @RequestParam(required=false) String recorrido) {
        var actor = actor(sesion.getName(),recorrido);
        if (!Objects.equals(orden.version(), Lecciones.VERSION))
            throw conflicto("La guía cambió de edición. Volvé a cargar la página antes de continuar.");
        if (!actor.codigo().equals(orden.cuenta())) throw conflicto("Cambió la cuenta abierta. Volvé a entrar al tutorial.");
        // La inserción única y el bloqueo serializan también dos primeras visitas simultáneas.
        jdbc.update("""
                INSERT INTO lamontana.tutorial_progreso(id_usuario,recorrido,version_lecciones)
                VALUES(?,?,?) ON CONFLICT DO NOTHING
                """, actor.id(),actor.recorrido(),Lecciones.VERSION);
        var actual = leerGuardado(actor,true);
        var anterior = leerAnterior(actor);
        String solicitud = JSON.writeValueAsString(orden);
        var recibos = jdbc.queryForList("SELECT solicitud = ?::jsonb FROM lamontana.tutorial_operacion WHERE "
                + CLAVE + " AND operacion=?", Boolean.class, solicitud,actor.id(),actor.recorrido(),Lecciones.VERSION,orden.operacion());
        if (!recibos.isEmpty()) {
            if (!recibos.get(0)) throw conflicto("La operación ya se usó con otras decisiones.");
            return actual.vista(actor, anterior);
        }
        var vista = actual.vista(actor, anterior);
        if (actual.intento() != orden.intento() || actual.revision() != orden.revision() || !vista.paso().equals(orden.paso()))
            throw conflicto("El tutorial cambió en otra pestaña. Recargá para retomar la versión guardada.");
        var siguiente = transicion(actual,orden,actor);
        jdbc.update("""
                UPDATE lamontana.tutorial_progreso SET intento=?,revision=?,estado=?,pasos_completados=?,elecciones=?::jsonb,segmento=?
                WHERE id_usuario=? AND recorrido=? AND version_lecciones=?
                """, siguiente.intento(),siguiente.revision(),siguiente.estado(),siguiente.completados(),
                JSON.writeValueAsString(siguiente.elecciones()),siguiente.segmento(),actor.id(),actor.recorrido(),Lecciones.VERSION);
        if (orden.accion().equals("reiniciar")) {
            jdbc.update("DELETE FROM lamontana.tutorial_operacion WHERE " + CLAVE, actor.id(),actor.recorrido(),Lecciones.VERSION);
        }
        jdbc.update("""
                INSERT INTO lamontana.tutorial_operacion(id_usuario,recorrido,version_lecciones,operacion,solicitud)
                VALUES(?,?,?,?,?::jsonb)
                """, actor.id(),actor.recorrido(),Lecciones.VERSION,orden.operacion(),solicitud);
        return siguiente.vista(actor, anterior);
    }

    private Guardado transicion(Guardado actual, Orden orden, Actor actor) {
        long revision = actual.revision()+1;
        boolean activo = actual.estado().equals("ACTIVO");
        if (Set.of("iniciar","reiniciar","retomar").contains(orden.accion()) && !orden.elecciones().isEmpty())
            throw Lecciones.invalido("Esta acción no recibe elecciones.");
        switch (orden.accion()) {
            case "iniciar", "reiniciar" -> {
                boolean nuevo = actual.estado().equals("NUEVO");
                if (orden.accion().equals("iniciar") != nuevo) throw conflicto("Comprobá el estado actual del tutorial.");
                return new Guardado(actual.intento()+1,revision,"ACTIVO",0,Map.of(),null);
            }
            case "retomar" -> {
                if (!activo && !actual.estado().equals("PAUSADO")) throw conflicto("Este intento no se puede retomar.");
                return new Guardado(actual.intento(),revision,"ACTIVO",actual.completados(),actual.elecciones(),actual.segmento());
            }
            case "leer" -> {
                if (!activo) throw conflicto("Primero abrí el tutorial para leer este segmento.");
                var paso = Lecciones.de(actor.recorrido()).get(actual.completados());
                String destino = orden.elecciones().get("segmento");
                if (orden.elecciones().size() != 1 || !Segmentos.admite(actor.recorrido(),paso,actor.permisos(),destino))
                    throw Lecciones.invalido("El segmento no está disponible para este capítulo.");
                return new Guardado(actual.intento(),revision,actual.estado(),actual.completados(),actual.elecciones(),destino);
            }
            case "pausar", "guardar", "completar" -> {
                if (!activo) throw conflicto("Primero abrí el tutorial para practicar.");
                boolean completar = orden.accion().equals("completar");
                var lecciones = Lecciones.de(actor.recorrido());
                var elecciones = Lecciones.aplicar(actor.recorrido(),lecciones.get(actual.completados()),actor.permisos(),
                        actual.elecciones(),orden.elecciones(),completar);
                int completados = actual.completados() + (completar ? 1 : 0);
                String estado = actual.estado();
                if (orden.accion().equals("pausar")) estado = "PAUSADO";
                if (completados == lecciones.size()) estado = "COMPLETO";
                return new Guardado(actual.intento(),revision,estado,completados,elecciones,completar ? null : actual.segmento());
            }
            default -> throw Lecciones.invalido("Acción desconocida.");
        }
    }

    private static ResponseStatusException sinRecorrido() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "Esta cuenta no tiene un tutorial habilitado.");
    }
    private static ResponseStatusException conflicto(String mensaje) {
        return new ResponseStatusException(HttpStatus.CONFLICT, mensaje);
    }
}
