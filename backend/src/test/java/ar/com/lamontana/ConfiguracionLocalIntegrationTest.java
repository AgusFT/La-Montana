package ar.com.lamontana;

import static org.assertj.core.api.Assertions.*;
import ar.com.lamontana.identidad.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

class ConfiguracionLocalIntegrationTest {
    static final JsonMapper JSON=JsonMapper.builder().build();
    static final String TOKEN="token-de-instalacion-solo-para-test-local",EMAIL="propietario@example.test",CLAVE="ConfiguracionLocal123!",BASE="/api/admin/instalacion";
    EmbeddedPostgres pg; ConfigurableApplicationContext app; Path datos; HttpClient owner; int port; JdbcTemplate db;
    @BeforeEach void iniciar()throws Exception{
        datos=Files.createTempDirectory("config-local-");
        Files.writeString(datos.resolve("instalacion.properties"),"id=instalacion-test\nmodo=STANDARD\nbind=127.0.0.1\nwebPuerto=18080\ncontrolPuerto=18081\ncorreoModo=REAL\nsmtpHost=smtp.example.test\nsmtpPuerto=587\nsmtpFrom=correo@example.test\nsmtpUser=usuario\nsmtpPassword=secreto-no-visible\nsmtpTls=true\nbuzonPuerto=18085\n");
        pg=EmbeddedPostgres.builder().start();
        app=new SpringApplicationBuilder(LaMontanaApplication.class).run("--server.port=0","--spring.mail.host=127.0.0.1","--spring.mail.port=1","--spring.datasource.url="+pg.getJdbcUrl("postgres","postgres"),"--spring.datasource.username=postgres","--spring.datasource.password=","--lamontana.archivos.directorio="+datos.resolve("archivos"),"--lamontana.instalacion.token="+TOKEN,"--lamontana.instalacion.directorio="+datos);
        port=Integer.parseInt(app.getEnvironment().getProperty("local.server.port"));db=app.getBean(JdbcTemplate.class);
        app.getBean(IdentidadService.class).crearPropietario(new IdentidadController.AltaPropietario(TOKEN,"Dueño","Prueba",EMAIL,CLAVE));
        owner=cliente();login(owner);
    }
    @AfterEach void cerrar()throws Exception{if(app!=null)app.close();if(pg!=null)pg.close();if(datos!=null)org.springframework.util.FileSystemUtils.deleteRecursively(datos);}
    @Test void soloElPropietarioEnElServidorPuedeEditarEnSuSesion()throws Exception{
        status(get(cliente(),BASE+"/estado"),401);
        status(get(owner,BASE+"/configuracion"),403);
        var forged=HttpRequest.newBuilder(uri(BASE+"/configuracion")).header("X-Forwarded-For","127.0.0.1").header("X-Forwarded-Host","localhost").GET().build();
        status(owner.send(forged,HttpResponse.BodyHandlers.ofString()),403);
        var noCsrf=HttpRequest.newBuilder(uri(BASE+"/solicitudes")).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(Map.of("operacion",UUID.randomUUID(),"accion","IMPRESORAS")))).build();
        status(owner.send(noCsrf,HttpResponse.BodyHandlers.ofString()),403);
        var reto=JSON.readTree(get(owner,BASE+"/estado").body()).get("reto").asString();
        var proofPath="/api/instalador/presencia/"+reto;
        var other=cliente().send(HttpRequest.newBuilder(uri(proofPath)).header("Origin","https://imprenta.example.test").GET().build(),HttpResponse.BodyHandlers.ofString());
        status(other,403);
        var proof=proof(reto);
        var anotherSession=cliente();login(anotherSession);
        status(post(anotherSession,BASE+"/presencia",Map.of("reto",reto,"firma",proof)),403);
        authorize();
        UUID id=UUID.randomUUID();
        status(post(owner,BASE+"/solicitudes",Map.of("operacion",id,"accion","IMPRESORAS")),200);
        status(nativeCall(id,false,"incorrecto"),403);
        var r=get(owner,BASE+"/configuracion");
        r=get(owner,BASE+"/configuracion");status(r,200);assertThat(r.body()).contains("tieneClave\":true").doesNotContain("secreto-no-visible",TOKEN,"smtpPassword");
        var another=cliente();login(another);status(get(another,BASE+"/configuracion"),403);status(get(another,BASE+"/solicitudes/"+id),403);
        status(post(owner,BASE+"/solicitudes",Map.of("operacion",UUID.randomUUID(),"accion","EJECUTAR","valores",Map.of("comando","calc.exe"))),400);
        try(var paths=Files.list(datos.resolve("configuracion-local/autorizaciones"))){Path p=paths.findFirst().orElseThrow();var grant=JSON.readTree(Files.readString(p));((tools.jackson.databind.node.ObjectNode)grant).put("vence",0);Files.writeString(p,JSON.writeValueAsString(grant));}
        status(get(owner,BASE+"/configuracion"),200); // El vencimiento antiguo no limita la sesión confirmada.
        try(var paths=Files.list(datos.resolve("configuracion-local/autorizaciones"))){Path p=paths.findFirst().orElseThrow();var grant=(tools.jackson.databind.node.ObjectNode)JSON.readTree(Files.readString(p));grant.put("instalacion","otra-instalacion");Files.writeString(p,JSON.writeValueAsString(grant));}
        status(get(owner,BASE+"/configuracion"),403);
        db.update("UPDATE lamontana.usuario SET es_administrador_propietario=false WHERE correo=?",EMAIL);
        status(get(owner,BASE+"/estado"),403);
    }
    @Test void caducidadIdempotenciaRecuperacionYSecretos()throws Exception{
        authorize();UUID expired=UUID.randomUUID();post(owner,BASE+"/solicitudes",Map.of("operacion",expired,"accion","IMPRESORAS"));
        Path old=datos.resolve("configuracion-local/solicitudes/"+expired+".json");var oldJson=(tools.jackson.databind.node.ObjectNode)JSON.readTree(Files.readString(old));oldJson.put("vence",0);Files.writeString(old,JSON.writeValueAsString(oldJson));status(nativeCall(expired,true,TOKEN),409);
        var cfg=JSON.readTree(get(owner,BASE+"/configuracion").body());
        var values=new HashMap<String,String>();cfg.get("valores").properties().forEach(e->values.put(e.getKey(),e.getValue().asString()));values.put("smtpPassword","nuevo-secreto");
        UUID id=UUID.randomUUID();var body=Map.of("operacion",id,"accion","CONFIGURAR","version",cfg.get("version").asString(),"valores",values);
        var r=post(owner,BASE+"/solicitudes",body);status(r,200);assertThat(r.body()).doesNotContain("nuevo-secreto");status(post(owner,BASE+"/solicitudes",body),200);
        values.put("smtpHost","localhost\ncomando=mal");status(post(owner,BASE+"/solicitudes",body),400);values.put("smtpHost","smtp.example.test");
        status(nativeCall(id,true,TOKEN),200);assertThat(Files.readString(datos.resolve("configuracion-pausa"))).isEqualTo(id.toString());
        Files.writeString(datos.resolve("configuracion-resultado.properties"),"id="+id+"\nestado=RECUPERADA\n");
        r=get(owner,BASE+"/solicitudes/"+id);status(r,200);assertThat(r.body()).contains("RECUPERADA").doesNotContain("nuevo-secreto");
        assertThat(Files.readString(datos.resolve("configuracion-local/solicitudes/"+id+".json"))).doesNotContain("nuevo-secreto");
        assertThat(Files.readString(datos.resolve("registros/configuracion-local.jsonl"))).doesNotContain("nuevo-secreto",TOKEN,CLAVE);
        assertThat(Files.readString(datos.resolve("instalacion.properties"))).contains("secreto-no-visible");
        status(post(owner,BASE+"/publicacion",Map.of()),200);
        UUID loggedOut=UUID.randomUUID();post(owner,BASE+"/solicitudes",Map.of("operacion",loggedOut,"accion","IMPRESORAS"));post(owner,"/api/auth/logout",Map.of());status(nativeCall(loggedOut,true,TOKEN),409);
    }
    @Test void correoGuardadoAvanzaSinPruebaInclusoEnUnPerfilAnterior() throws Exception {
        var archivo = datos.resolve("instalacion.properties");
        var original = Files.readString(archivo);
        var viejo = datos.resolve("configuracion-local/correo-verificado.properties");
        assertThat(viejo).doesNotExist();
        for (String modo : List.of("REAL", "LOCAL", "NINGUNO")) {
            Files.writeString(archivo, original.replace("correoModo=REAL", "correoModo=" + modo));
            var estado = JSON.readTree(get(owner, BASE+"/estado").body()).path("correo");
            boolean listo = !modo.equals("NINGUNO");
            assertThat(estado.path("configurado").asBoolean()).isEqualTo(listo);
            var etapas = JSON.readTree(get(owner, "/api/admin/preparacion").body()).path("guia").path("etapas");
            assertThat(etapas.get(1).path("completa").asBoolean()).isEqualTo(listo);
            assertThat(etapas.get(2).path("habilitada").asBoolean()).isEqualTo(listo);
        }
        assertThat(viejo).doesNotExist();
    }
    String proof(String reto)throws Exception{
        var r=cliente().send(HttpRequest.newBuilder(uri("/api/instalador/presencia/"+reto)).header("Origin","http://127.0.0.1:18080").GET().build(),HttpResponse.BodyHandlers.ofString());
        status(r,200);assertThat(r.headers().firstValue("access-control-allow-origin")).contains("http://127.0.0.1:18080");
        return JSON.readTree(r.body()).get("firma").asString();
    }
    void authorize()throws Exception{
        String reto=JSON.readTree(get(owner,BASE+"/estado").body()).get("reto").asString();
        var body=Map.of("reto",reto,"firma",proof(reto));
        status(post(owner,BASE+"/presencia",body),200);
        status(post(owner,BASE+"/presencia",body),403);
    }
    @Test void cancelarAntesDeElevarConservaLaConfiguracion()throws Exception{
        authorize();
        UUID id=UUID.randomUUID();
        status(post(owner,BASE+"/solicitudes",Map.of("operacion",id,"accion","IMPRESORAS")),200);
        var cancel=HttpRequest.newBuilder(uri("/api/instalador/local/"+id+"/cancelar")).header("X-LaMontana-Cancelar",id.toString()).POST(HttpRequest.BodyPublishers.noBody()).build();
        status(cliente().send(cancel,HttpResponse.BodyHandlers.ofString()),200);
        assertThat(get(owner,BASE+"/solicitudes/"+id).body()).contains("CANCELADA");
        status(nativeCall(id,true,TOKEN),409);
        assertThat(datos.resolve("configuracion-pausa")).doesNotExist();
    }
    @Test void laInterfazDeRedNoEmitePruebasDePresenciaLocal()throws Exception{
        var direccion=NetworkInterface.networkInterfaces().flatMap(NetworkInterface::inetAddresses)
                .filter(ip -> ip instanceof Inet4Address && !ip.isLoopbackAddress()).findFirst();
        Assumptions.assumeTrue(direccion.isPresent(),"Se necesita una interfaz IPv4 de red");
        var reto=JSON.readTree(get(owner,BASE+"/estado").body()).get("reto").asString();
        var url=new URI("http",null,direccion.orElseThrow().getHostAddress(),port,"/api/instalador/presencia/"+reto,null,null);
        var consulta=HttpRequest.newBuilder(url).header("Origin","http://127.0.0.1:18080").GET().build();
        status(cliente().send(consulta,HttpResponse.BodyHandlers.ofString()),403);
    }
    HttpClient cliente(){return HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();}
    URI uri(String p){return URI.create("http://127.0.0.1:"+port+p);}
    HttpResponse<String> get(HttpClient c,String p)throws Exception{return c.send(HttpRequest.newBuilder(uri(p)).GET().build(),HttpResponse.BodyHandlers.ofString());}
    String csrf(HttpClient c)throws Exception{return JSON.readTree(get(c,"/api/auth/csrf").body()).get("token").asString();}
    HttpResponse<String> post(HttpClient c,String p,Object body)throws Exception{return c.send(HttpRequest.newBuilder(uri(p)).header("Content-Type","application/json").header("X-CSRF-TOKEN",csrf(c)).POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());}
    HttpResponse<String> nativeCall(UUID id,boolean confirm,String token)throws Exception{return cliente().send(HttpRequest.newBuilder(uri("/api/instalador/local/"+id+(confirm?"/confirmar":""))).header("X-LaMontana-Instalacion",token).method(confirm?"POST":"GET",HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString());}
    void login(HttpClient c)throws Exception{status(c.send(HttpRequest.newBuilder(uri("/api/auth/login")).header("Content-Type","application/x-www-form-urlencoded").header("X-CSRF-TOKEN",csrf(c)).POST(HttpRequest.BodyPublishers.ofString("username="+URLEncoder.encode(EMAIL,StandardCharsets.UTF_8)+"&password="+URLEncoder.encode(CLAVE,StandardCharsets.UTF_8))).build(),HttpResponse.BodyHandlers.ofString()),200);}
    void status(HttpResponse<String> r,int code){assertThat(r.statusCode()).withFailMessage("HTTP esperado %s, recibido %s: %s",code,r.statusCode(),r.body()).isEqualTo(code);}
}
