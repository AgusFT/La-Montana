package ar.com.lamontana;
import static org.assertj.core.api.Assertions.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.net.*;import java.net.http.*;import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;
class SoporteIntegrationTest {
    static final String TOKEN="token-de-prueba-local-solo-en-test-12345678",PASSWORD="SoloPruebasContrasena123";
    static final JsonMapper JSON=JsonMapper.builder().build();int port;
    @Test void altaLocalPermisoTemporalYRevocacionEfectiva() throws Exception {
        try(var pg=EmbeddedPostgres.builder().start();var app=new SpringApplicationBuilder(LaMontanaApplication.class).run("--server.port=0","--spring.datasource.url="+pg.getJdbcUrl("postgres","postgres"),"--spring.datasource.username=postgres","--spring.datasource.password=","--lamontana.instalacion.token="+TOKEN)){
            port=Integer.parseInt(app.getEnvironment().getProperty("local.server.port"));var admin=cliente();var soporte=cliente();
            String cuentas=JSON.writeValueAsString(Map.of("propietario",cuenta("admin@example.test"),"soporte",cuenta("soporte@example.test")));
            assertThat(instalar(cuentas,"incorrecto").statusCode()).isEqualTo(403);
            assertThat(instalar(cuentas,TOKEN).statusCode()).isEqualTo(200);
            assertThat(instalar(cuentas,TOKEN).statusCode()).isEqualTo(409);
            assertThat(login(soporte,"soporte@example.test").statusCode()).isEqualTo(401);
            assertThat(login(admin,"admin@example.test").statusCode()).isEqualTo(200);
            assertThat(post(admin,"/api/admin/soporte/autorizar",Map.of("contrasena",PASSWORD,"motivo","Asistencia solicitada","horas",25)).statusCode()).isEqualTo(400);
            assertThat(post(admin,"/api/admin/soporte/autorizar",Map.of("contrasena",PASSWORD,"motivo","Asistencia solicitada","horas",1)).statusCode()).isEqualTo(200);
            assertThat(login(soporte,"soporte@example.test").statusCode()).isEqualTo(200);
            assertThat(get(soporte,"/api/admin/configuracion").statusCode()).isEqualTo(200);
            assertThat(post(soporte,"/api/admin/soporte/autorizar",Map.of("contrasena",PASSWORD,"motivo","No puede autorizarse","horas",1)).statusCode()).isEqualTo(403);
            var jdbc=app.getBean(JdbcTemplate.class);
            jdbc.update("UPDATE lamontana.autorizacion_soporte SET fecha_inicio=now()-interval '2 hours',fecha_fin=now()-interval '1 hour' WHERE estado='VIGENTE'");
            assertThat(get(soporte,"/api/admin/configuracion").statusCode()).isEqualTo(401);
            assertThat(login(soporte,"soporte@example.test").statusCode()).isEqualTo(401);
            assertThat(post(admin,"/api/admin/soporte/autorizar",Map.of("contrasena",PASSWORD,"motivo","Nueva asistencia","horas",2)).statusCode()).isEqualTo(200);
            assertThat(login(soporte,"soporte@example.test").statusCode()).isEqualTo(200);
            assertThat(post(admin,"/api/admin/soporte/revocar",Map.of("contrasena",PASSWORD)).statusCode()).isEqualTo(200);
            assertThat(get(soporte,"/api/admin/configuracion").statusCode()).isEqualTo(401);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.evento_soporte WHERE tipo='SOLICITUD_APP'",Integer.class)).isGreaterThan(0);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.usuario WHERE es_soporte",Integer.class)).isEqualTo(1);
        }
    }
    Map<String,String> cuenta(String correo){return Map.of("nombre","Persona","apellido","Prueba","correo",correo,"contrasena",PASSWORD);}
    HttpClient cliente(){return HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();}
    URI uri(String p){return URI.create("http://127.0.0.1:"+port+p);}
    HttpResponse<String> get(HttpClient c,String p)throws Exception{return c.send(HttpRequest.newBuilder(uri(p)).build(),HttpResponse.BodyHandlers.ofString());}
    String csrf(HttpClient c)throws Exception{return JSON.readTree(get(c,"/api/auth/csrf").body()).get("token").asString();}
    HttpResponse<String> login(HttpClient c,String email)throws Exception{return c.send(HttpRequest.newBuilder(uri("/api/auth/login")).header("X-CSRF-TOKEN",csrf(c)).header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString("username="+URLEncoder.encode(email,java.nio.charset.StandardCharsets.UTF_8)+"&password="+PASSWORD)).build(),HttpResponse.BodyHandlers.ofString());}
    HttpResponse<String> post(HttpClient c,String p,Object value)throws Exception{return c.send(HttpRequest.newBuilder(uri(p)).header("X-CSRF-TOKEN",csrf(c)).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(value))).build(),HttpResponse.BodyHandlers.ofString());}
    HttpResponse<String> instalar(String body,String token)throws Exception{return HttpClient.newHttpClient().send(HttpRequest.newBuilder(uri("/api/instalador/cuentas")).header("Content-Type","application/json").header("X-LaMontana-Instalacion",token).POST(HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());}
}
