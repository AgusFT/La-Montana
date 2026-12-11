package ar.com.lamontana;

import static org.assertj.core.api.Assertions.assertThat;
import ar.com.lamontana.identidad.IdentidadController.AltaPropietario;
import ar.com.lamontana.identidad.IdentidadService;
import ar.com.lamontana.identidad.SoporteService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.net.*;
import java.net.http.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TutorialIndividualIntegrationTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String RUTA = "/api/tutorial";
    private static final String DUENO = "tutorial-propietario@example.test";
    private static final String CLAVE = "PracticaPrivada2026!";
    private static final String TOKEN = "token-de-prueba-tutorial-individual-2026";
    private EmbeddedPostgres pg;
    private ConfigurableApplicationContext app;
    private JdbcTemplate jdbc;
    private URI origen;
    private record Sesion(UUID cuenta, HttpClient http) {}

    @BeforeAll void preparar() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        app = new SpringApplicationBuilder(LaMontanaApplication.class).run("--server.port=0",
                "--spring.datasource.url="+pg.getJdbcUrl("postgres","postgres"),"--spring.datasource.username=postgres",
                "--spring.datasource.password=","--lamontana.instalacion.token="+TOKEN);
        origen = URI.create("http://127.0.0.1:"+app.getEnvironment().getProperty("local.server.port"));
        jdbc = app.getBean(JdbcTemplate.class);
        app.getBean(IdentidadService.class).crearPropietario(new AltaPropietario(TOKEN,"Dueño","Tutorial",DUENO,CLAVE));
    }
    @AfterAll void cerrar() throws Exception {
        if (app != null) app.close();
        if (pg != null) pg.close();
    }
    private UUID cuenta(String correo, String rol) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado)
                SELECT ?,r.id_rol,?,u.hash_contrasena,'Practica','Privada','ACTIVO'
                FROM lamontana.usuario u CROSS JOIN lamontana.rol r WHERE u.correo=? AND r.codigo=?
                """,id,correo,DUENO,rol);
        return id;
    }
    private Sesion sesion(String correo) throws Exception {
        var http = HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
        String csrf = JSON.readTree(get(http,"/api/auth/csrf").body()).get("token").asString();
        var login = HttpRequest.newBuilder(origen.resolve("/api/auth/login")).header("X-CSRF-TOKEN",csrf)
                .header("Content-Type","application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("username="+correo+"&password="+CLAVE)).build();
        assertThat(http.send(login,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        return new Sesion(jdbc.queryForObject("SELECT codigo_publico FROM lamontana.usuario WHERE correo=?",UUID.class,correo),http);
    }
    private HttpResponse<String> get(HttpClient http, String ruta) throws Exception {
        return http.send(HttpRequest.newBuilder(origen.resolve(ruta)).GET().build(),HttpResponse.BodyHandlers.ofString());
    }
    private JsonNode leer(Sesion sesion) throws Exception {
        return respuesta(get(sesion.http(),RUTA),200);
    }
    private Map<String,Object> orden(Sesion s, JsonNode v, String accion, Map<String,String> elecciones) {
        return new HashMap<>(Map.of("version",v.get("version").asInt(),"cuenta",s.cuenta(),"operacion",UUID.randomUUID(),"accion",accion,
                "paso",v.get("paso").asString(),"revision",v.get("revision").asLong(),"intento",v.get("intento").asLong(),"elecciones",elecciones));
    }
    private HttpRequest solicitud(Sesion s, Map<String,Object> orden, boolean conCsrf) throws Exception {
        var req = HttpRequest.newBuilder(origen.resolve(RUTA)).header("Content-Type","application/json");
        if (conCsrf) req.header("X-CSRF-TOKEN",JSON.readTree(get(s.http(),"/api/auth/csrf").body()).get("token").asString());
        return req.POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(orden))).build();
    }
    private HttpResponse<String> post(Sesion s, Map<String,Object> orden) throws Exception {
        return s.http().send(solicitud(s,orden,true),HttpResponse.BodyHandlers.ofString());
    }
    private JsonNode respuesta(HttpResponse<String> respuesta, int esperado) {
        assertThat(respuesta.statusCode()).as(respuesta.body()).isEqualTo(esperado);
        return JSON.readTree(respuesta.body());
    }
    private JsonNode paso(Sesion s, JsonNode v, String accion, Map<String,String> elecciones) throws Exception {
        return respuesta(post(s,orden(s,v,accion,elecciones)),200);
    }
    private List<List<String>> negocio() {
        return List.of("usuario","catalogo_revision","pedido","pago","impresora","archivo_almacenado","web_imagen","web_borrador","web_publicacion","sucursal","usuario_sucursal","usuario_permiso","sucursal_responsable","cuenta_punto","cuenta_repartidor","caja_egreso","caja_arqueo","rendicion_punto","instruccion_punto","movimiento_punto","recorrido_reparto","configuracion_version","cotizacion","evento_financiero")
                .stream().map(tabla -> jdbc.queryForList("SELECT to_jsonb(t)::text FROM lamontana."+tabla+" t ORDER BY 1",String.class)).toList();
    }

    private void sembrarPrimeraEdicion(Sesion s, String estado, int pasos) {
        long usuario = jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE codigo_publico=?", Long.class, s.cuenta());
        jdbc.update("""
                INSERT INTO lamontana.tutorial_progreso(id_usuario,recorrido,version_lecciones,intento,revision,estado,pasos_completados,elecciones)
                VALUES(?,'cliente',1,1,8,?,?,'{"ficha":"impresiones"}'::jsonb)
                """,usuario,estado,pasos);
        jdbc.update("""
                INSERT INTO lamontana.tutorial_operacion(id_usuario,recorrido,version_lecciones,operacion,solicitud)
                VALUES(?,'cliente',1,gen_random_uuid(),'{"accion":"guardar"}'::jsonb)
                """,usuario);
    }

    private List<List<String>> primeraEdicion(Sesion s) {
        return List.of("tutorial_progreso", "tutorial_operacion").stream().map(tabla -> jdbc.queryForList(
                "SELECT to_jsonb(t)::text FROM lamontana."+tabla+
                " t JOIN lamontana.usuario u USING(id_usuario) WHERE t.version_lecciones=1 AND u.codigo_publico=? ORDER BY 1",
                String.class, s.cuenta())).toList();
    }

    @Test void conservaElAvanceDeLaPrimeraEdicionYDescartaPestanasAntiguas() throws Exception {
        for (int hechos : List.of(0, 2, 6)) {
            String correo = "archivo-" + hechos + "@example.test";
            cuenta(correo, "CLIENTE");
            var s = sesion(correo);
            if (hechos > 0) sembrarPrimeraEdicion(s, hechos == 2 ? "PAUSADO" : "COMPLETO", hechos);
            var historico = primeraEdicion(s);
            var nueva = leer(s);
            assertThat(nueva.get("estado").asString()).isEqualTo("NUEVO");
            assertThat(nueva.get("version").asInt()).isEqualTo(3);
            assertThat(nueva.get("intento").asLong()).isZero();
            assertThat(nueva.get("completados").size()).isZero();
            assertThat(nueva.get("elecciones").size()).isZero();
            var archivo = nueva.get("anterior");
            if (hechos == 0) assertThat(archivo.isNull()).isTrue();
            else {
                assertThat(archivo.get("total").asInt()).isEqualTo(6);
                assertThat(archivo.get("completados").size()).isEqualTo(hechos);
                assertThat(archivo.get("completados").get(0).asString()).isEqualTo("Elegir en la vidriera");
                assertThat(archivo.get("completados").get(hechos-1).asString())
                        .isEqualTo(hechos == 2 ? "Entrar con una cuenta" : "Seguir el trabajo");
            }
            var vieja = orden(s,nueva,"iniciar",Map.of());
            vieja.remove("version"); // Formato que envía una pestaña abierta antes de actualizar.
            respuesta(post(s,vieja),409);
            vieja.put("version",1);
            respuesta(post(s,vieja),409);
            assertThat(leer(s)).isEqualTo(nueva);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.tutorial_progreso t JOIN lamontana.usuario u USING(id_usuario) WHERE u.codigo_publico=? AND version_lecciones=3",Integer.class,s.cuenta())).isZero();
            var activa = paso(s,nueva,"iniciar",Map.of());
            var reinicio = paso(s,activa,"reiniciar",Map.of());
            assertThat(reinicio.get("anterior")).isEqualTo(archivo);
            assertThat(primeraEdicion(s)).isEqualTo(historico);
        }
    }

    @Test void clienteCompletaConArchivoYRetomaEnOtroEquipoSinCambiosEnElNegocio() throws Exception {
        String correo = "tutorial-cliente@example.test";
        cuenta(correo,"CLIENTE");
        cuenta("tutorial-otra@example.test","CLIENTE");
        var s = sesion(correo);
        var otra = sesion("tutorial-otra@example.test");
        sembrarPrimeraEdicion(s,"PAUSADO",3);
        var historico = primeraEdicion(s);
        var inicial = leer(s);
        assertThat(inicial.get("estado").asString()).isEqualTo("NUEVO");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.tutorial_progreso t JOIN lamontana.usuario u USING(id_usuario) WHERE u.codigo_publico=? AND version_lecciones=3",Integer.class,s.cuenta())).isZero();
        var v = paso(s,inicial,"iniciar",Map.of());
        assertThat(v.get("intento").asLong()).isOne();
        v = paso(s,v,"completar",Map.of("ficha","impresiones"));
        v = paso(s,v,"pausar",Map.of("acceso","registro"));
        assertThat(leer(otra).get("estado").asString()).isEqualTo("NUEVO");
        assertThat(leer(otra).get("anterior").isNull()).isTrue();
        assertThat(leer(sesion(correo))).isEqualTo(v);
        // La misma pestaña pudo haber cambiado de sesión entre un GET y la acción del formulario.
        respuesta(post(otra,orden(s,inicial,"iniciar",Map.of())),409);
        var antes = negocio();
        v = paso(s,v,"retomar",Map.of());
        respuesta(post(s,orden(s,v,"completar",Map.of())),400);
        v = paso(s,v,"completar",Map.of("correoPractica","mara","clavePractica","si","nombreMara","4","apellidoPaz","3","alta","creada"));
        respuesta(post(s,orden(s,v,"guardar",Map.of("archivo","contraseña-o-correo-real"))),400);
        respuesta(post(s,orden(s,v,"completar",Map.of("archivo","pdf-practica"))),400);
        v = paso(s,v,"completar",Map.of("rechazo","editable","archivo","pdf-practica","lectura","opcional"));
        v = paso(s,v,"completar",Map.of("copias","2","caras","simple"));
        respuesta(post(s,orden(s,v,"completar",Map.of("salida","confirmar"))),400);
        v = paso(s,v,"completar",Map.of("salida","confirmar","entrega","sucursal","pago","efectivo","franja","manana"));
        respuesta(post(s,orden(s,v,"completar",Map.of("revisionCliente","preparacion"))),400);
        v = paso(s,v,"completar",Map.of("bandejaCliente","pedido","revisionCliente","pedido"));
        v = paso(s,v,"completar",Map.of("reemplazo","margen","respuestaCliente","enviada"));
        v = completarNuevos(s,v);
        assertThat(v.get("estado").asString()).isEqualTo("COMPLETO");
        assertThat(v.get("completados").size()).isGreaterThan(7);
        var reinicio = orden(s,v,"reiniciar",Map.of());
        var nuevo = respuesta(post(s,reinicio),200);
        assertThat(nuevo.get("elecciones").size()).isZero();
        assertThat(nuevo.get("intento").asLong()).isEqualTo(2);
        assertThat(respuesta(post(s,reinicio),200)).isEqualTo(nuevo);
        respuesta(post(s,orden(s,v,"reiniciar",Map.of())),409);
        assertThat(negocio()).isEqualTo(antes);
        assertThat(primeraEdicion(s)).isEqualTo(historico);
    }

    @Test void segmentoPerteneceAlIntentoYAlCapituloSinAcreditarLaPractica() throws Exception {
        String correo = "lectura-segmentos@example.test";
        cuenta(correo,"CLIENTE");
        cuenta("otra-lectura@example.test","CLIENTE");
        var s = sesion(correo);
        var otroEquipo = sesion(correo);
        var otraCuenta = sesion("otra-lectura@example.test");
        var v = paso(s,leer(s),"iniciar",Map.of());
        assertThat(v.get("segmento").isNull()).isTrue();

        var lectura = orden(s,v,"leer",Map.of("segmento","precios"));
        var guardado = respuesta(post(s,lectura),200);
        assertThat(guardado.get("segmento").asString()).isEqualTo("precios");
        assertThat(guardado.get("elecciones")).isEqualTo(v.get("elecciones"));
        assertThat(guardado.get("completados")).isEqualTo(v.get("completados"));
        assertThat(respuesta(post(s,lectura),200)).isEqualTo(guardado);
        assertThat(leer(otroEquipo)).isEqualTo(guardado);
        assertThat(leer(otraCuenta).get("segmento").isNull()).isTrue();
        respuesta(post(otroEquipo,orden(otroEquipo,v,"leer",Map.of("segmento","catalogo"))),409);
        respuesta(post(s,orden(s,guardado,"leer",Map.of("segmento","saldo"))),400);
        respuesta(post(s,orden(s,guardado,"leer",Map.of("ficha","folletos","segmento","precios"))),400);
        respuesta(post(s,orden(s,guardado,"completar",Map.of())),400);
        assertThat(leer(s)).isEqualTo(guardado);

        v = paso(s,guardado,"pausar",Map.of());
        respuesta(post(s,orden(s,v,"leer",Map.of("segmento","catalogo"))),409);
        v = paso(otroEquipo,leer(otroEquipo),"retomar",Map.of());
        assertThat(v.get("segmento").asString()).isEqualTo("precios");
        v = paso(otroEquipo,v,"completar",Map.of("ficha","impresiones"));
        assertThat(v.get("paso").asString()).isEqualTo("acceso");
        assertThat(v.get("segmento").isNull()).isTrue();
        v = paso(otroEquipo,v,"leer",Map.of("segmento","identidad"));
        v = paso(s,v,"reiniciar",Map.of());
        assertThat(v.get("segmento").isNull()).isTrue();
        respuesta(post(s,lectura),409);
    }

    @Test void autorizaCadaAccionConCuentaSesionCsrfYPermisoRevalidado() throws Exception {
        String correo = "tutorial-empleado@example.test";
        cuenta(correo,"EMPLEADO");
        cuenta("tutorial-empleada@example.test","EMPLEADO");
        var s = sesion(correo);
        var otra = sesion("tutorial-empleada@example.test");
        assertThat(get(HttpClient.newHttpClient(),RUTA).statusCode()).isEqualTo(401);
        var inicio = leer(s);
        assertThat(inicio.get("permisos").isEmpty()).isTrue();
        var sinCsrf = solicitud(s,orden(s,inicio,"iniciar",Map.of()),false);
        assertThat(s.http().send(sinCsrf,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);
        var v = paso(s,inicio,"iniciar",Map.of());
        for (String segmento : List.of("rol","alcance","administracion","consulta-admin")) {
            v = paso(s,v,"leer",Map.of("segmento",segmento));
            assertThat(leer(s).get("segmento").asString()).isEqualTo(segmento);
        }
        assertThat(leer(sesion(correo)).get("segmento").asString()).isEqualTo("consulta-admin");
        respuesta(post(s,orden(s,v,"completar",Map.of("sucursal","hecho"))),403);
        respuesta(post(s,orden(s,v,"guardar",Map.of("sede","centro"))),403);
        v = paso(s,v,"completar",Map.of("deriva-sucursal","responsable","sucursal","explicado"));
        respuesta(post(s,orden(s,v,"leer",Map.of("segmento","consulta-admin"))),400);
        v = paso(s,v,"completar",Map.of("deriva-archivo","responsable","archivo","explicado"));
        v = paso(s,v,"completar",Map.of("deriva-respuesta","responsable","respuesta","explicado"));
        long usuario = jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE correo=?",Long.class,correo);
        long admin = jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE correo=?",Long.class,DUENO);
        long sucursal = jdbc.queryForObject("""
                INSERT INTO lamontana.sucursal(id_usuario_alta,codigo_publico,codigo,nombre,calle,numero,localidad,provincia,codigo_postal,zona_horaria,estado)
                VALUES (?,gen_random_uuid(),'TUT','Sucursal de prueba','Calle','1','Localidad','Provincia','1000','America/Argentina/Buenos_Aires','ACTIVA')
                RETURNING id_sucursal
                """,Long.class,admin);
        jdbc.update("INSERT INTO lamontana.usuario_sucursal(id_usuario,id_sucursal) VALUES(?,?)",usuario,sucursal);
        jdbc.update("INSERT INTO lamontana.usuario_permiso(id_usuario,id_usuario_otorgante,id_permiso) SELECT ?,?,id_permiso FROM lamontana.permiso WHERE codigo='REGISTRAR_COBRO'",usuario,admin);
        assertThat(leer(s).get("permisos").toString()).contains("SUCURSAL_ACTIVA","REGISTRAR_COBRO");
        v = paso(s,v,"leer",Map.of("segmento","operacion"));
        assertThat(v.get("segmento").asString()).isEqualTo("operacion");
        respuesta(post(s,orden(s,v,"leer",Map.of("segmento","derivacion"))),400);
        v = paso(s,v,"guardar",Map.of("cobro","hecho","importeCobro","21","medioCobro","efectivo"));
        jdbc.update("UPDATE lamontana.usuario_permiso SET fecha_revocacion=now() WHERE id_usuario=?",usuario);
        assertThat(leer(s).get("segmento").isNull()).isTrue();
        respuesta(post(s,orden(s,v,"leer",Map.of("segmento","operacion"))),400);
        v = paso(s,v,"leer",Map.of("segmento","derivacion"));
        respuesta(post(s,orden(s,v,"completar",Map.of("cobro","hecho"))),403);
        v = paso(s,v,"pausar",Map.of());
        v = paso(s,v,"retomar",Map.of());
        var antes = negocio();
        for (String tarea : List.of("cobro","produccion","calidad","entrega"))
            v = paso(s,v,"completar",Map.of("deriva-"+tarea,"responsable",tarea,"explicado"));
        v = paso(s,v,"completar",Map.of("portada","papel","foto","impresos","descripcion","simple","alternativo","muestras","referencia","a4"));
        respuesta(post(s,orden(s,v,"guardar",Map.of("publicacion","publicada"))),400);
        v = paso(s,v,"completar",Map.of("vista","ambas"));
        v = completarNuevos(s,v);
        assertThat(v.get("estado").asString()).isEqualTo("COMPLETO");
        assertThat(leer(otra)).isEqualTo(inicio);
        assertThat(negocio()).isEqualTo(antes);
        jdbc.update("UPDATE lamontana.usuario SET version_acceso=version_acceso+1 WHERE id_usuario=?",usuario);
        assertThat(get(s.http(),RUTA).statusCode()).isEqualTo(401);
    }

    @Test void propietarioReintentaSinDuplicarRecuperaLaSucursalParcialYReiniciaEnParalelo() throws Exception {
        var s = sesion(DUENO);
        var v = leer(s);
        var iniciar = orden(s,v,"iniciar",Map.of());
        var a = s.http().sendAsync(solicitud(s,iniciar,true),HttpResponse.BodyHandlers.ofString());
        var b = s.http().sendAsync(solicitud(s,iniciar,true),HttpResponse.BodyHandlers.ofString());
        v = respuesta(a.get(),200);
        assertThat(respuesta(b.get(),200)).isEqualTo(v);
        var antes = negocio();
        for (String segmento : List.of("configuracion-local","correo","correo-prueba","red","impresoras-windows","recuperacion")) {
            v = paso(s,v,"leer",Map.of("segmento",segmento));
            var recuperado = leer(sesion(DUENO));
            assertThat(recuperado.get("segmento").asString()).isEqualTo(segmento);
            assertThat(recuperado.get("completados").isEmpty()).isTrue();
            assertThat(recuperado.get("elecciones").isEmpty()).isTrue();
            assertThat(recuperado.get("version").asInt()).isEqualTo(3);
        }
        long revisionAnterior = v.get("revision").asLong();
        var original = orden(s,v,"completar",Map.of("inicioDestino","Sucursales","inicioVisto","si"));
        var paralelo = orden(s,v,"completar",Map.of("inicioDestino","Sucursales","inicioVisto","si"));
        var r1 = s.http().sendAsync(solicitud(s,original,true),HttpResponse.BodyHandlers.ofString());
        var r2 = s.http().sendAsync(solicitud(s,paralelo,true),HttpResponse.BodyHandlers.ofString());
        assertThat(List.of(r1.get().statusCode(),r2.get().statusCode())).containsExactlyInAnyOrder(200,409);
        v = leer(s);
        assertThat(v.get("revision").asLong()).isEqualTo(revisionAnterior+1);
        assertThat(v.get("paso").asString()).isEqualTo("sucursal");
        v = paso(s,v,"leer",Map.of("segmento","identificacion"));
        v = paso(s,v,"guardar",Map.of("sucCodigo","SU","sucNombre","Taller"));
        assertThat(leer(s).get("elecciones").get("sucNombre").asString()).isEqualTo("Taller");
        respuesta(post(s,orden(s,v,"completar",Map.of())),400);
        assertThat(respuesta(post(s,iniciar),200)).isEqualTo(v);
        var reutilizada = new HashMap<>(iniciar);
        reutilizada.put("accion","reiniciar");
        respuesta(post(s,reutilizada),409);
        // El ejemplo conserva una edición parcial al volver al mismo capítulo.
        v = paso(s,v,"pausar",Map.of("sucNombre","Taller Sur"));
        assertThat(leer(sesion(DUENO)).get("segmento").asString()).isEqualTo("identificacion");
        assertThat(leer(s).get("elecciones").get("sucNombre").asString()).isEqualTo("Taller Sur");
        v = paso(s,v,"retomar",Map.of());
        assertThat(v.get("completados").size()).isEqualTo(1);
        var reiniciar = orden(s,v,"reiniciar",Map.of());
        var solicitudReinicio = solicitud(s,reiniciar,true);
        var reinicio1 = s.http().sendAsync(solicitudReinicio,HttpResponse.BodyHandlers.ofString());
        var reinicio2 = s.http().sendAsync(solicitudReinicio,HttpResponse.BodyHandlers.ofString());
        assertThat(respuesta(reinicio1.get(),200)).isEqualTo(respuesta(reinicio2.get(),200));
        respuesta(post(s,iniciar),409);
        assertThat(negocio()).isEqualTo(antes);
    }

    @Test void rolAdministradorSinPropiedadYSoporteAutorizadoNoAccedenAlTutorialDelPropietario() throws Exception {
        String correo = SoporteService.CORREO_CANONICO;
        String admin = "tutorial-administrador@example.test";
        cuenta(admin,"ADMIN_ADMIN");
        assertThat(get(sesion(admin).http(),RUTA).statusCode()).isEqualTo(403);
        var tecnico = app.getBean(SoporteService.class);
        tecnico.configurar(DUENO,CLAVE,CLAVE);
        tecnico.autorizar(DUENO,CLAVE,"Prueba",1,null);
        var s = sesion(correo);
        var v=leer(s);
        assertThat(v.get("recorrido").asString()).isEqualTo("soporte");
        assertThat(get(s.http(),RUTA+"?recorrido=propietario").statusCode()).isEqualTo(403);
        assertThat(get(s.http(),"/api/admin/asistencia/tickets").statusCode()).isEqualTo(403);
        assertThat(get(s.http(),"/api/admin/pagina-web/opciones").statusCode()).isEqualTo(200);
        var antes=negocio();
        completarNuevos(s,paso(s,v,"iniciar",Map.of()));
        assertThat(negocio()).isEqualTo(antes);
        jdbc.update("UPDATE lamontana.usuario SET debe_cambiar_contrasena=true WHERE correo=?",correo);
        assertThat(get(s.http(),RUTA).statusCode()).isEqualTo(403);
        jdbc.update("UPDATE lamontana.usuario SET debe_cambiar_contrasena=false WHERE correo=?",correo);
        tecnico.revocar(DUENO,CLAVE);
        assertThat(get(s.http(),RUTA).statusCode()).isEqualTo(401);
        tecnico.autorizar(DUENO,CLAVE,"Comprobar vencimiento",1,null);
        var vencida=sesion(correo);
        jdbc.update("UPDATE lamontana.autorizacion_soporte SET fecha_inicio=clock_timestamp()-interval '2 hours',fecha_fin=clock_timestamp()-interval '1 hour' WHERE estado='VIGENTE'");
        assertThat(get(vencida.http(),RUTA).statusCode()).isEqualTo(401);
    }
    private JsonNode completarNuevos(Sesion s,JsonNode v) throws Exception {
        var capitulos=JSON.readTree(getClass().getResourceAsStream("/tutorial/edicion3.json"));
        while(!v.get("estado").asString().equals("COMPLETO")){
            String id=v.get("paso").asString(),rol=v.get("recorrido").asString();
            JsonNode cap=null;for(var c:capitulos)if(c.get("id").asString().equals(id))cap=c;
            assertThat(cap).as(id).isNotNull();
            var permisos=new HashSet<String>();for(var permiso:v.get("permisos"))permisos.add(permiso.asString());
            boolean habilitado=true;var requisitos=cap.get("requirements").get(rol);
            if(requisitos!=null)for(var requisito:requisitos)habilitado &= permisos.contains(requisito.asString());
            var opciones=new HashMap<String,String>();
            if(habilitado){for(var campo:cap.get("fields"))opciones.put(campo.get("key").asString(),campo.get("answer").asString());opciones.put(id+"-resultado","hecho");}
            else {opciones.put(id+"-derivar","responsable");opciones.put(id+"-resultado","explicado");}
            v=paso(s,v,"leer",Map.of("segmento","contexto"));
            v=paso(s,v,"completar",opciones);
        }
        return v;
    }

    @Test void repartidorSinMostradorTieneRecorridoPropioYNoPuedeElegirOtroRol() throws Exception {
        String correo="rider-tutorial@example.test";cuenta(correo,"EMPLEADO");
        long id=jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE correo=?",Long.class,correo);
        jdbc.update("INSERT INTO lamontana.cuenta_repartidor(id_usuario) VALUES(?)",id);
        var s=sesion(correo);var v=leer(s);
        assertThat(v.get("recorrido").asString()).isEqualTo("repartidor");
        assertThat(v.get("permisos").isEmpty()).isTrue();
        assertThat(get(s.http(),RUTA+"?recorrido=propietario").statusCode()).isEqualTo(403);
        assertThat(respuesta(get(s.http(),RUTA+"?recorrido=empleado"),200).get("estado").asString()).isEqualTo("NUEVO");
        var antes=negocio();completarNuevos(s,paso(s,v,"iniciar",Map.of()));assertThat(negocio()).isEqualTo(antes);
        jdbc.update("UPDATE lamontana.cuenta_repartidor SET activa=false WHERE id_usuario=?",id);
        assertThat(get(s.http(),RUTA+"?recorrido=repartidor").statusCode()).isEqualTo(403);
        assertThat(leer(s).get("recorrido").asString()).isEqualTo("empleado");
    }

    @Test void puntoConYSinCobrosPracticaSinAbrirOperacionInterna() throws Exception {
        for(boolean cobros:List.of(false,true)){
            String correo="punto-tutorial-"+cobros+"@example.test";cuenta(correo,"EMPLEADO");
            long id=jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE correo=?",Long.class,correo);
            long admin=jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE correo=?",Long.class,DUENO);
            jdbc.update("UPDATE lamontana.usuario SET alias_acceso=? WHERE id_usuario=?","punto-tutorial-"+cobros,id);
            long punto=jdbc.queryForObject("INSERT INTO lamontana.punto_entrega(codigo_publico,codigo,id_usuario_creador) VALUES(gen_random_uuid(),?,?) RETURNING id_punto_entrega",Long.class,"TUTORIAL_"+String.valueOf(cobros).toUpperCase(),admin);
            jdbc.update("INSERT INTO lamontana.cuenta_punto(id_punto_entrega,id_usuario,responsable,cobros) VALUES(?,?,'Responsable',?)",punto,id,cobros);
            var s=sesion(correo);var v=leer(s);assertThat(v.get("recorrido").asString()).isEqualTo("punto_retiro");
            assertThat(v.get("permisos").toString().contains("PUNTO_COBROS")).isEqualTo(cobros);
            assertThat(get(s.http(),RUTA+"?recorrido=empleado").statusCode()).isEqualTo(403);
            assertThat(get(s.http(),"/api/operacion/contexto").statusCode()).isEqualTo(403);
            assertThat(get(s.http(),"/api/admin/puntos-entrega/cuentas").statusCode()).isEqualTo(403);
            assertThat(get(s.http(),"/api/tutorial/otra-ruta").statusCode()).isEqualTo(403);
            var antes=negocio();completarNuevos(s,paso(s,v,"iniciar",Map.of()));assertThat(negocio()).isEqualTo(antes);
            jdbc.update("UPDATE lamontana.cuenta_punto SET cobros=? WHERE id_usuario=?",!cobros,id);
            assertThat(leer(s).get("permisos").toString().contains("PUNTO_COBROS")).isEqualTo(!cobros);
            jdbc.update("UPDATE lamontana.cuenta_punto SET activa=false WHERE id_usuario=?",id);
            assertThat(get(s.http(),RUTA).statusCode()).isEqualTo(403);
        }
    }

    @Test void cajaExigeEncargoYAsignacionActivaSinConfundirPermisosFinancieros() throws Exception {
        String correo="encargado-tutorial@example.test";cuenta(correo,"EMPLEADO");
        long usuario=jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE correo=?",Long.class,correo);
        long admin=jdbc.queryForObject("SELECT id_usuario FROM lamontana.usuario WHERE correo=?",Long.class,DUENO);
        long sucursal=jdbc.queryForObject("""
                INSERT INTO lamontana.sucursal(id_usuario_alta,codigo_publico,codigo,nombre,calle,numero,localidad,provincia,codigo_postal,zona_horaria,estado)
                VALUES (?,gen_random_uuid(),'TUT_CAJA','Caja del tutorial','Calle','1','Localidad','Provincia','1000','America/Argentina/Buenos_Aires','ACTIVA')
                RETURNING id_sucursal
                """,Long.class,admin);
        jdbc.update("INSERT INTO lamontana.usuario_sucursal(id_usuario,id_sucursal) VALUES(?,?)",usuario,sucursal);
        jdbc.update("INSERT INTO lamontana.usuario_permiso(id_usuario,id_usuario_otorgante,id_permiso) SELECT ?,?,id_permiso FROM lamontana.permiso WHERE codigo IN ('REGISTRAR_COBRO','INFORMAR_RENDICION_PUNTO')",usuario,admin);
        var s=sesion(correo);
        assertThat(leer(s).get("permisos").toString()).contains("REGISTRAR_COBRO","INFORMAR_RENDICION_PUNTO").doesNotContain("CAJA_SUCURSAL");
        jdbc.update("INSERT INTO lamontana.sucursal_responsable(id_sucursal,id_usuario,asignado_por) VALUES(?,?,?)",sucursal,usuario,admin);
        assertThat(leer(s).get("permisos").toString()).contains("CAJA_SUCURSAL");
        jdbc.update("UPDATE lamontana.usuario_sucursal SET activa=false,fecha_hasta=clock_timestamp() WHERE id_usuario=?",usuario);
        assertThat(leer(s).get("permisos").isEmpty()).isTrue();
        jdbc.update("UPDATE lamontana.usuario_sucursal SET activa=true,fecha_hasta=null WHERE id_usuario=?",usuario);
        jdbc.update("DELETE FROM lamontana.sucursal_responsable WHERE id_usuario=?",usuario);
        assertThat(leer(s).get("permisos").toString()).contains("INFORMAR_RENDICION_PUNTO").doesNotContain("CAJA_SUCURSAL");
    }

    @Test void conservaEdicionDosConTitulosOriginalesYSinAcreditarCapitulosNuevos() throws Exception {
        String correo="edicion-dos@example.test";cuenta(correo,"CLIENTE");var s=sesion(correo);
        jdbc.update("INSERT INTO lamontana.tutorial_progreso(id_usuario,recorrido,version_lecciones,estado,pasos_completados) SELECT id_usuario,'cliente',2,'COMPLETO',7 FROM lamontana.usuario WHERE correo=?",correo);
        var v=leer(s);assertThat(v.get("version").asInt()).isEqualTo(3);
        assertThat(v.get("completados").isEmpty()).isTrue();assertThat(v.get("anterior").get("version").asInt()).isEqualTo(2);
        assertThat(v.get("anterior").get("total").asInt()).isEqualTo(7);
        var vieja=orden(s,v,"iniciar",Map.of());vieja.put("version",2);respuesta(post(s,vieja),409);
        paso(s,v,"iniciar",Map.of());
        assertThat(jdbc.queryForObject("SELECT pasos_completados FROM lamontana.tutorial_progreso t JOIN lamontana.usuario u USING(id_usuario) WHERE u.correo=? AND version_lecciones=2",Integer.class,correo)).isEqualTo(7);
    }

}
