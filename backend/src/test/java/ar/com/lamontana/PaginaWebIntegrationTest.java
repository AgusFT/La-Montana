//#region ENCABEZADO · PaginaWebIntegrationTest.java
/*
 * ========================================================================
 * ARCHIVO: PaginaWebIntegrationTest.java
 * ========================================================================
 * FUNCIÓN
 * Comprueba separación entre borrador y publicación, contenido visible, validaciones, conflictos
 * entre pestañas, reintentos, permisos y persistencia del sitio web.
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [paquete] void iniciar() throws Exception
 *   Preparación antes de cada prueba.
 * - [paquete] void arrancar()
 * - [paquete] void cerrar() throws Exception
 *   Limpieza después de cada prueba.
 * - [paquete] JsonNode estado() throws Exception
 * - [paquete] Map<String, Object> contenido()
 * - [paquete] Map<String, Object> ficha(String nombre, boolean visible)
 * - [paquete] Map<String, Object> guardarDatos(long v, Map<String, Object> c)
 * - [paquete] JsonNode guardar(long v, Map<String, Object> c) throws Exception
 * - [paquete] Map<String, Object> publicarDatos(long v)
 * - [paquete] HttpResponse<String> publicar(Map<String, Object> datos) throws Exception
 * - [paquete] JsonNode publico() throws Exception
 * - [paquete] void borradorPrivadoPublicacionExplicitaYContenidoVisible() throws Exception
 *   Caso de prueba.
 * - [paquete] void validacionNoPublicaDatosIncompletosNiReemplazaVersionAnterior() throws
 *   Exception
 *   Caso de prueba.
 * - [paquete] void conflictosEntrePestanasReintentosYConcurrenciaNoDuplicanPublicaciones() throws
 *   Exception
 *   Caso de prueba.
 * - [paquete] void permisosCsrfYRemotoNoImplementado() throws Exception
 *   Caso de prueba.
 * - [paquete] void reinicioConservaBorradorYPublicacionSeparados() throws Exception
 *   Caso de prueba.
 * - [paquete] HttpClient cliente()
 * - [paquete] URI uri(String p)
 * - [paquete] HttpResponse<String> get(HttpClient c, String p) throws Exception
 * - [paquete] String csrf(HttpClient c) throws Exception
 * - [paquete] HttpRequest solicitud(HttpClient c, String method, String path, Object body) throws
 *   Exception
 * - [paquete] HttpResponse<String> mutar(HttpClient c, String method, String path, Object body)
 *   throws Exception
 * - [paquete] void login(HttpClient c, String correo) throws Exception
 * - [paquete] void status(HttpResponse<String> r, int expected)
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - PaginaWebIntegrationTest (clase).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana;

import static org.assertj.core.api.Assertions.*;
import ar.com.lamontana.catalogo.CatalogoController.ModoColor;
import ar.com.lamontana.catalogo.CatalogoService;
import ar.com.lamontana.catalogo.EvaluadorPrecioItem;
import ar.com.lamontana.identidad.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class PaginaWebIntegrationTest {
    static final JsonMapper JSON=JsonMapper.builder().build();
    static final String EMAIL="sitio@example.test",PASSWORD="SitioPruebas2026!",TOKEN="instalacion-web-test-exclusiva-2026-09";
    EmbeddedPostgres pg;ConfigurableApplicationContext app;JdbcTemplate jdbc;Path files;HttpClient admin;int port;
    @BeforeEach void iniciar()throws Exception{
        pg=EmbeddedPostgres.builder().start();files=Files.createTempDirectory("lamontana-web-test-");arrancar();
        status(get(cliente(),"/api/admin/pagina-web"),401);
        app.getBean(IdentidadService.class).crearPropietario(new IdentidadController.AltaPropietario(TOKEN,"Dueño","Sitio",EMAIL,PASSWORD));admin=cliente();login(admin,EMAIL);
    }
    void arrancar(){app=new SpringApplicationBuilder(LaMontanaApplication.class).run("--server.port=0","--spring.datasource.url="+pg.getJdbcUrl("postgres","postgres"),"--spring.datasource.username=postgres","--spring.datasource.password=","--lamontana.archivos.directorio="+files,"--lamontana.instalacion.token="+TOKEN);port=Integer.parseInt(app.getEnvironment().getProperty("local.server.port"));jdbc=app.getBean(JdbcTemplate.class);}
    @AfterEach void cerrar()throws Exception{if(app!=null)app.close();if(pg!=null)pg.close();Files.deleteIfExists(files);}
    JsonNode estado()throws Exception{var r=get(admin,"/api/admin/pagina-web");status(r,200);return JSON.readTree(r.body());}
    Map<String,Object> contenido(){var c=new LinkedHashMap<String,Object>();c.putAll(Map.of("nombre","Imprenta propia","titulo","Trabajos de nuestra imprenta","descripcion","Presentación configurada por su propietario","logoAlt","","portadaAlt","","correo","contacto@example.test","telefono","","direccion","","secciones",List.of("PORTADA","CATALOGO","CONTACTO"),"fichas",List.of()));c.put("logo",null);c.put("portada",null);return c;}
    Map<String,Object> ficha(String nombre,boolean visible){var f=new LinkedHashMap<String,Object>();f.putAll(Map.of("codigo",UUID.randomUUID(),"tipo","PRODUCTO","nombre",nombre,"descripcion","Descripción propia","imagenes",List.of(),"orden",1,"visible",visible));f.put("servicio",null);return f;}
    Map<String,Object> guardarDatos(long v,Map<String,Object> c){return Map.of("operacion",UUID.randomUUID(),"version",v,"contenido",c,"carpeta","entrada-propia");}
    JsonNode guardar(long v,Map<String,Object> c)throws Exception{var r=mutar(admin,"PUT","/api/admin/pagina-web/borrador",guardarDatos(v,c));status(r,200);return JSON.readTree(r.body());}
    Map<String,Object> publicarDatos(long v){return Map.of("operacion",UUID.randomUUID(),"version",v,"confirmado",true);}
    HttpResponse<String> publicar(Map<String,Object> datos)throws Exception{return mutar(admin,"POST","/api/admin/pagina-web/publicar",datos);}
    JsonNode publico()throws Exception{var r=get(cliente(),"/api/publico/pagina-web");status(r,200);return JSON.readTree(r.body());}

    @Test void borradorPrivadoPublicacionExplicitaYContenidoVisible()throws Exception{
        assertThat(publico().get("configurada").asBoolean()).isFalse();
        var c=contenido();c.put("fichas",List.of(ficha("Trabajo público",true),ficha("SECRETO-OCULTO",false)));c.put("secciones",List.of("PORTADA","CATALOGO"));
        var b=guardar(1,c);assertThat(publico().get("contenido").isNull()).isTrue();
        var r=get(admin,"/api/admin/pagina-web/revision");status(r,200);assertThat(JSON.readTree(r.body()).get("publicable").asBoolean()).isTrue();
        var solicitud=publicarDatos(b.get("borrador").get("version").asLong());status(publicar(solicitud),200);
        var visible=publico();assertThat(visible.get("contenido").get("fichas").size()).isEqualTo(1);
        assertThat(visible.toString()).contains("Trabajo público").doesNotContain("SECRETO-OCULTO","entrada-propia",EMAIL,"contacto@example.test");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.configuracion_version",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.catalogo_revision",Integer.class)).isZero();
        assertThatThrownBy(()->jdbc.update("UPDATE lamontana.web_publicacion SET autor='alterado'")).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @Test void validacionNoPublicaDatosIncompletosNiReemplazaVersionAnterior()throws Exception{
        status(publicar(publicarDatos(1)),409);
        var b=guardar(1,contenido());long v=b.get("borrador").get("version").asLong();status(publicar(publicarDatos(v)),200);String publicada=publico().toString();
        var c=contenido();c.put("nombre","");c.put("fichas",List.of(ficha("",true)));b=guardar(v,c);v=b.get("borrador").get("version").asLong();
        status(publicar(publicarDatos(v)),409);assertThat(publico().toString()).isEqualTo(publicada);
        var sinConfirmar=new HashMap<>(publicarDatos(v));sinConfirmar.put("confirmado",false);status(publicar(sinConfirmar),400);
        c=contenido();c.put("logo",UUID.randomUUID());status(mutar(admin,"PUT","/api/admin/pagina-web/borrador",guardarDatos(v,c)),400);
        var ruta=new HashMap<>(guardarDatos(v,contenido()));ruta.put("carpeta","../privados");status(mutar(admin,"PUT","/api/admin/pagina-web/borrador",ruta),400);
        assertThat(publico().toString()).isEqualTo(publicada);assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.web_publicacion",Integer.class)).isEqualTo(1);
    }
    @Test void conflictosEntrePestanasReintentosYConcurrenciaNoDuplicanPublicaciones()throws Exception{
        var save=guardarDatos(1,contenido());var first=mutar(admin,"PUT","/api/admin/pagina-web/borrador",save);status(first,200);status(mutar(admin,"PUT","/api/admin/pagina-web/borrador",save),200);
        status(mutar(admin,"PUT","/api/admin/pagina-web/borrador",guardarDatos(1,contenido())),409);
        long version=estado().get("borrador").get("version").asLong();assertThat(version).isEqualTo(2);
        var command=publicarDatos(version);var request=solicitud(admin,"POST","/api/admin/pagina-web/publicar",command);
        var a=admin.sendAsync(request,HttpResponse.BodyHandlers.ofString());var b=admin.sendAsync(request,HttpResponse.BodyHandlers.ofString());status(a.get(),200);status(b.get(),200);assertThat(a.get().body()).isEqualTo(b.get().body());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.web_publicacion",Integer.class)).isEqualTo(1);
        var changed=contenido();changed.put("titulo","Segunda publicación");version=guardar(version,changed).get("borrador").get("version").asLong();status(publicar(publicarDatos(version)),200);
        status(publicar(command),200);assertThat(publico().get("version").asLong()).isEqualTo(2);assertThat(publico().toString()).contains("Segunda publicación");
        var altered=new HashMap<>(command);altered.put("version",version);status(publicar(altered),409);
    }
    @Test void permisosCsrfYRemotoNoImplementado()throws Exception{
        var anon=cliente();status(get(anon,"/api/publico/pagina-web"),200);status(get(anon,"/api/admin/pagina-web/revision"),401);
        var csrfMissing=HttpRequest.newBuilder(uri("/api/admin/pagina-web/borrador")).header("Content-Type","application/json").PUT(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(guardarDatos(1,contenido())))).build();status(admin.send(csrfMissing,HttpResponse.BodyHandlers.ofString()),403);
        for(String rol:List.of("CLIENTE","ADMIN_ADMIN")){
            String correo=rol.toLowerCase()+"-web@example.test";
            jdbc.update("INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado) SELECT ?,r.id_rol,?,u.hash_contrasena,'Interno','Test','ACTIVO' FROM lamontana.usuario u CROSS JOIN lamontana.rol r WHERE u.correo=? AND r.codigo=?",UUID.randomUUID(),correo,EMAIL,rol);
            var user=cliente();login(user,correo);status(get(user,"/api/admin/pagina-web"),403);status(mutar(user,"PUT","/api/admin/pagina-web/borrador",guardarDatos(1,contenido())),403);status(mutar(user,"POST","/api/admin/pagina-web/publicar",publicarDatos(1)),403);
        }
        status(mutar(admin,"POST","/api/admin/pagina-web/remoto",Map.of("dominio","ejemplo.test")),403);
        assertThat(estado().get("borrador").get("version").asLong()).isEqualTo(1);
    }
    @Test void empleadoEditaSinCarpetaYSoloPropietarioPublica() throws Exception {
        var inicial = guardar(1,contenido());
        long version = inicial.get("borrador").get("version").asLong();
        assertThat(inicial.get("permisos").get("publicar").asBoolean()).isTrue();
        String correo = "empleada-web@example.test";
        jdbc.update("INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado) SELECT ?,r.id_rol,?,u.hash_contrasena,'Empleada','Test','ACTIVO' FROM lamontana.usuario u CROSS JOIN lamontana.rol r WHERE u.correo=? AND r.codigo='EMPLEADO'",UUID.randomUUID(),correo,EMAIL);
        var empleado = cliente();
        login(empleado,correo);
        var estadoEmpleado = JSON.readTree(get(empleado,"/api/admin/pagina-web").body());
        assertThat(estadoEmpleado.get("permisos").get("publicar").asBoolean()).isFalse();
        assertThat(estadoEmpleado.get("permisos").get("carpeta").asBoolean()).isFalse();
        assertThat(estadoEmpleado.get("borrador").get("carpeta").asString()).isEmpty();
        status(get(empleado,"/api/admin/pagina-web/opciones"),200);
        status(get(empleado,"/api/admin/catalogo"),403);
        status(get(empleado,"/api/admin/pagina-web/revision"),200);
        var cambio = new HashMap<>(guardarDatos(version,contenido()));
        cambio.put("carpeta","otra");
        status(mutar(empleado,"PUT","/api/admin/pagina-web/borrador",cambio),403);
        cambio.put("carpeta","");
        var guardado = mutar(empleado,"PUT","/api/admin/pagina-web/borrador",cambio);
        status(guardado,200);
        assertThat(JSON.readTree(guardado.body()).get("borrador").get("carpeta").asString()).isEmpty();
        assertThat(estado().get("borrador").get("carpeta").asString()).isEqualTo("entrada-propia");
        long nuevaVersion = version+1;
        status(mutar(empleado,"PUT","/api/admin/pagina-web/borrador",cambio),200);
        cambio.put("operacion",UUID.randomUUID());
        status(mutar(empleado,"PUT","/api/admin/pagina-web/borrador",cambio),409);
        status(mutar(empleado,"POST","/api/admin/pagina-web/publicar",publicarDatos(nuevaVersion)),403);

        String correoSoporte = "soporte-web@example.test";
        status(mutar(admin,"POST","/api/admin/soporte",Map.of("contrasenaActual",PASSWORD,"nombre","Soporte","apellido","Sitio","correo",correoSoporte,"contrasena",PASSWORD)),200);
        status(mutar(admin,"POST","/api/admin/soporte/autorizar",Map.of("contrasena",PASSWORD,"motivo","Revisar la portada","horas",1)),200);
        var soporte = cliente();login(soporte,correoSoporte);
        var vistaSoporte = JSON.readTree(get(soporte,"/api/admin/pagina-web").body());
        assertThat(vistaSoporte.get("permisos").get("publicar").asBoolean()).isFalse();
        assertThat(vistaSoporte.get("permisos").get("carpeta").asBoolean()).isTrue();
        status(mutar(soporte,"PUT","/api/admin/pagina-web/borrador",guardarDatos(nuevaVersion,contenido())),200);
        status(mutar(soporte,"POST","/api/admin/pagina-web/publicar",publicarDatos(nuevaVersion+1)),403);
        assertThat(publico().get("configurada").asBoolean()).isFalse();
        status(publicar(publicarDatos(nuevaVersion+1)),200);
        status(mutar(admin,"POST","/api/admin/soporte/revocar",Map.of("contrasena",PASSWORD)),200);
        status(get(soporte,"/api/admin/pagina-web"),401);
    }
    @Test void reinicioConservaBorradorYPublicacionSeparados()throws Exception{
        long v=guardar(1,contenido()).get("borrador").get("version").asLong();status(publicar(publicarDatos(v)),200);
        var c=contenido();c.put("nombre","Cambio todavía privado");guardar(v,c);String antes=estado().toString(),publicada=publico().toString();
        app.close();arrancar();assertThat(estado().toString()).isEqualTo(antes);assertThat(publico().toString()).isEqualTo(publicada).doesNotContain("Cambio todavía privado");
    }
    @Test void camposNuevosConvivenConJsonAnteriorYWhatsAppSePublicaSoloConContacto() throws Exception {
        var c=contenido(); var f=ficha("Cuadernos",true); c.put("fichas",List.of(f));
        long version=guardar(1,c).get("borrador").get("version").asLong();
        status(publicar(publicarDatos(version)),200);
        // El JSON grabado antes de asociar una tarifa/canal conserva la forma anterior.
        assertThat(jdbc.queryForObject("SELECT jsonb_exists(contenido,'whatsapp') FROM lamontana.web_publicacion WHERE numero=1",Boolean.class)).isFalse();
        assertThat(publico().get("contenido").get("fichas").get(0).get("nombre").asString()).isEqualTo("Cuadernos");
        assertThat(publico().get("precios").size()).isZero();

        for(String invalido:List.of("sin número","---","+01 234 5678")) {
            c.put("whatsapp",invalido);status(mutar(admin,"PUT","/api/admin/pagina-web/borrador",guardarDatos(version,c)),400);
        }
        c.put("whatsapp","+54 (9) 221-555-0101");
        version=guardar(version,c).get("borrador").get("version").asLong();
        assertThat(publico().toString()).doesNotContain("5492215550101");
        c.remove("whatsapp"); // cliente de una versión anterior
        c.put("secciones",List.of("PORTADA","CATALOGO"));
        var guardada=guardar(version,c).get("borrador"); version=guardada.get("version").asLong();
        assertThat(guardada.get("contenido").get("whatsapp").asString()).isEqualTo("5492215550101");
        status(publicar(publicarDatos(version)),200);assertThat(publico().toString()).doesNotContain("5492215550101");
        c.put("secciones",List.of("PORTADA","CONTACTO","CATALOGO"));
        version=guardar(version,c).get("borrador").get("version").asLong();status(publicar(publicarDatos(version)),200);
        assertThat(publico().get("contenido").get("whatsapp").asString()).isEqualTo("5492215550101");
        c.put("whatsapp","");version=guardar(version,c).get("borrador").get("version").asLong();status(publicar(publicarDatos(version)),200);
        assertThat(publico().toString()).doesNotContain("5492215550101");
    }

    @Test void precioVigenteProgramadoYRetiradoSinRepublicar() throws Exception {
        String prefijo="/api/admin/catalogo";
        status(mutar(admin,"POST",prefijo+"/papeles-predefinidos/habilitar-todos",Map.of()),200);
        status(mutar(admin,"POST",prefijo+"/servicios",Map.of("codigo","IMP","nombre","Impresión","tipo","IMPRESION")),201);
        status(mutar(admin,"POST",prefijo+"/servicios",Map.of("codigo","TER","nombre","Anillado","tipo","TERMINACION")),201);
        var catalogo=JSON.readTree(get(admin,prefijo).body());var papel=catalogo.get("papelesHabilitados").get(0);
        String servicio=catalogo.get("servicios").get(0).get("codigoPublico").asString();
        String terminacion=catalogo.get("servicios").get(1).get("codigoPublico").asString();
        var tarifa=new HashMap<String,Object>(Map.of("formato",papel.get("formato").asString(),"papel",papel.get("papel").asString(),
                "color","BLANCO_NEGRO","precio","10","recargoDobleFaz","0","habilitada",true,
                "grupo",UUID.randomUUID(),"nombre","Tarifa de prueba","modoDobleFaz","PORCENTAJE","valorDobleFaz","50"));
        var historica=Map.of("formato",papel.get("formato").asString(),"papel",papel.get("papel").asString(),
                "color","COLOR","precio","10","recargoDobleFaz","7","habilitada",true);
        var oferta=Map.of("servicio",servicio,"nombreVisible","Impresión","basePrecio","POR_CARILLA","precio","0",
                "preparacionMinutos",1,"habilitado",true,"compatibilidades",List.of());
        var anillado=Map.of("servicio",terminacion,"nombreVisible","Anillado","basePrecio","POR_COPIA","precio","35",
                "preparacionMinutos",10,"habilitado",true,"compatibilidades",List.of(Map.of("formato",papel.get("formato").asString(),"papel",papel.get("papel").asString())));
        var revision=new HashMap<String,Object>();
        revision.put("operacion",UUID.randomUUID());revision.put("motivo","Integración con la web");revision.put("tarifas",List.of(tarifa,historica));revision.put("servicios",List.of(oferta,anillado));
        var r=mutar(admin,"POST",prefijo+"/revisiones",revision);status(r,200);
        revision.put("versionBase",JSON.readTree(r.body()).get("codigoPublico").asString());
        var opciones=get(admin,"/api/admin/pagina-web/opciones");status(opciones,200);
        assertThat(opciones.body()).doesNotContain("historial","actor","carpeta","motivo","programadaPara");
        var tarifas=JSON.readTree(opciones.body()).get("tarifas");
        assertThat(tarifas.size()).isEqualTo(5);
        String ref=null;
        for(var t:tarifas){
            String variante=t.get("variante").asString();
            if(variante.contains("Blanco y negro · doble faz")){
                ref=t.get("referencia").asString(); assertThat(t.get("importe").asString()).isEqualTo("15.00"); assertThat(t.get("servicio").asString()).isEqualTo(servicio);
            } else if(variante.contains("Color · doble faz")){
                assertThat(t.get("importe").asString()).isEqualTo("17.00"); assertThat(t.get("unidad").asString()).isEqualTo("carilla");
            } else if(variante.equals("Anillado")){
                assertThat(t.get("importe").asString()).isEqualTo("35.00"); assertThat(t.get("unidad").asString()).isEqualTo("copia");
            }
        }
        assertThat(ref).isNotBlank();
        var c=contenido();var f=ficha("Volantes",true);String id=f.get("codigo").toString();
        var libre=ficha("Otro producto",true);var oculta=ficha("Privada",false);oculta.put("referenciaPrecio",ref);
        c.put("fichas",List.of(f,libre,oculta));
        f.put("referenciaPrecio","precio-manual");status(mutar(admin,"PUT","/api/admin/pagina-web/borrador",guardarDatos(1,c)),400);
        f.put("referenciaPrecio",ref);f.put("cantidadReferencia",100);
        f.put("tipo","SERVICIO");f.put("servicio",terminacion);status(mutar(admin,"PUT","/api/admin/pagina-web/borrador",guardarDatos(1,c)),400);
        f.put("tipo","PRODUCTO");f.put("servicio",null);
        var borrador=guardar(1,c);long v=borrador.get("borrador").get("version").asLong();
        assertThat(borrador.get("precios").get(id).get("importe").asString()).isEqualTo("1500.00");
        f.remove("referenciaPrecio");f.remove("cantidadReferencia"); // el guardado antiguo no pierde los campos agregados
        v=guardar(v,c).get("borrador").get("version").asLong();status(publicar(publicarDatos(v)),200);
        var pub=publico();assertThat(pub.get("precios").size()).isEqualTo(1);
        assertThat(pub.get("precios").get(id).get("unidad").asString()).isEqualTo("100 hojas");
        assertThat(pub.get("precios").get(id).get("moneda").asString()).isEqualTo("ARS");
        assertThat(pub.get("precios").get(id).get("importe").asString()).isEqualTo("1500.00");
        var item = new EvaluadorPrecioItem.Item(UUID.fromString(servicio), UUID.fromString(papel.get("formato").asString()),
                UUID.fromString(papel.get("papel").asString()), ModoColor.BLANCO_NEGRO, 2, 100, true, List.of());
        var evaluador = app.getBean(EvaluadorPrecioItem.class);
        var comercial = app.getBean(CatalogoService.class);
        assertThat(evaluador.calcular(comercial.estado(),item).subtotal()).isEqualTo(pub.get("precios").get(id).get("importe").asString());

        tarifa.put("precio","20");revision.put("operacion",UUID.randomUUID());
        revision.put("programadaPara",java.time.Instant.now().plusSeconds(3600).toString());
        var programada=mutar(admin,"POST",prefijo+"/revisiones",revision);status(programada,200);
        String codigo=JSON.readTree(programada.body()).get("codigoPublico").asString();
        assertThat(publico().get("precios").get(id).get("importe").asString()).isEqualTo("1500.00");
        jdbc.update("UPDATE lamontana.catalogo_revision SET creada_en=now()-interval '2 days', programada_para=now()-interval '1 day' WHERE codigo_publico=?",UUID.fromString(codigo));
        assertThat(publico().get("precios").get(id).get("importe").asString()).isEqualTo("3000.00");
        assertThat(estado().get("precios").get(id).get("importe").asString()).isEqualTo("3000.00");
        tarifa.put("habilitada",false);revision.remove("programadaPara");revision.put("versionBase",codigo);revision.put("operacion",UUID.randomUUID());
        status(mutar(admin,"POST",prefijo+"/revisiones",revision),200);
        assertThat(publico().get("version").asLong()).isEqualTo(1);assertThat(publico().get("precios").size()).isZero();
        assertThat(publico().get("contenido").get("fichas").size()).isEqualTo(2);
        f.put("referenciaPrecio","");var quitada=guardar(v,c);
        assertThat(quitada.get("borrador").get("contenido").toString()).doesNotContain("cantidadReferencia");
    }

    HttpClient cliente(){return HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();}
    URI uri(String p){return URI.create("http://127.0.0.1:"+port+p);}
    HttpResponse<String> get(HttpClient c,String p)throws Exception{return c.send(HttpRequest.newBuilder(uri(p)).GET().build(),HttpResponse.BodyHandlers.ofString());}
    String csrf(HttpClient c)throws Exception{return JSON.readTree(get(c,"/api/auth/csrf").body()).get("token").asString();}
    HttpRequest solicitud(HttpClient c,String method,String path,Object body)throws Exception{return HttpRequest.newBuilder(uri(path)).header("Content-Type","application/json").header("X-CSRF-TOKEN",csrf(c)).method(method,HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build();}
    HttpResponse<String> mutar(HttpClient c,String method,String path,Object body)throws Exception{return c.send(solicitud(c,method,path,body),HttpResponse.BodyHandlers.ofString());}
    void login(HttpClient c,String correo)throws Exception{var r=HttpRequest.newBuilder(uri("/api/auth/login")).header("Content-Type","application/x-www-form-urlencoded").header("X-CSRF-TOKEN",csrf(c)).POST(HttpRequest.BodyPublishers.ofString("username="+URLEncoder.encode(correo,java.nio.charset.StandardCharsets.UTF_8)+"&password="+PASSWORD)).build();status(c.send(r,HttpResponse.BodyHandlers.ofString()),200);}
    void status(HttpResponse<String> r,int expected){assertThat(r.statusCode()).withFailMessage("Esperado %s recibido %s: %s",expected,r.statusCode(),r.body()).isEqualTo(expected);}
}
