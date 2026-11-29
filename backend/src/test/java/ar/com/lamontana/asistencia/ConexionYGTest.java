package ar.com.lamontana.asistencia;

import static org.assertj.core.api.Assertions.*;
import ar.com.lamontana.LaMontanaApplication;
import com.sun.net.httpserver.HttpServer;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.net.InetSocketAddress;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

class ConexionYGTest {
    private final JsonMapper json=JsonMapper.builder().build();
    private final Base64.Encoder base64=Base64.getUrlEncoder().withoutPadding();
    private final KeyPair llaves;
    ConexionYGTest() throws GeneralSecurityException { llaves=KeyPairGenerator.getInstance("Ed25519").generateKeyPair(); }

    private Map<String,Object> emision(String id,long ahora) throws GeneralSecurityException {
        var payload=Map.ofEntries(Map.entry("issuer","yg-soluciones"),Map.entry("audience","la-montana"),Map.entry("version",1),
            Map.entry("clientId","imprenta_test"),Map.entry("installationId",id),Map.entry("baseLicense","perpetual"),
            Map.entry("productActivated",true),Map.entry("supportStatus","active"),Map.entry("serverTime",ahora),Map.entry("lastValidatedAt",ahora),
            Map.entry("nextCheckAt",ahora+EvidenciaYG.DIA),Map.entry("validUntil",ahora+7*EvidenciaYG.DIA));
        String contenido=base64.encodeToString(json.writeValueAsBytes(Map.of("kid","test","typ","JWT","alg","EdDSA")))+"."+base64.encodeToString(json.writeValueAsBytes(payload));
        Signature firma=Signature.getInstance("Ed25519"); firma.initSign(llaves.getPrivate()); firma.update(contenido.getBytes(StandardCharsets.US_ASCII));
        return Map.of("evidence",contenido+"."+base64.encodeToString(firma.sign()),"state",payload);
    }
    private Map<String,Object> claves() {
        String pem="-----BEGIN PUBLIC KEY-----\n"+Base64.getEncoder().encodeToString(llaves.getPublic().getEncoded())+"\n-----END PUBLIC KEY-----";
        return Map.of("keys",List.of(Map.of("kid","test","algorithm","Ed25519","publicKeyPem",pem)));
    }
    @Test void verificaInstalacionFirmaTiemposYOrigen() throws Exception {
        long ahora=System.currentTimeMillis(); String entrada=(String)emision("correcta",ahora).get("evidence");
        var keys=json.valueToTree(claves());
        assertThat(ConexionYG.idValidacion("imprenta_test",ahora,ahora+1000)).isEqualTo(ConexionYG.idValidacion("imprenta_test",ahora,ahora+2000));
        assertThat(ConexionYG.idValidacion("imprenta_test",ahora,ahora+8*EvidenciaYG.DIA)).isNotEqualTo(ConexionYG.idValidacion("imprenta_test",ahora,ahora));
        assertThat(EvidenciaYG.verificar(entrada,keys,"imprenta_test","correcta",ahora,false).get("supportStatus").asString()).isEqualTo("active");
        assertThatThrownBy(()->EvidenciaYG.verificar(entrada,keys,"imprenta_test","otra",ahora,false)).isInstanceOf(ResponseStatusException.class);
        String[] partes=entrada.split("\\.");
        String alterada=partes[0]+"."+partes[1]+"."+(partes[2].startsWith("a")?"b":"a")+partes[2].substring(1);
        assertThatThrownBy(()->EvidenciaYG.verificar(alterada,keys,"imprenta_test","correcta",ahora,false)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->EvidenciaYG.verificar(entrada,keys,"imprenta_test","correcta",ahora+7*EvidenciaYG.DIA,false)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->ConexionYG.origen("http://127.0.0.1:8990",false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->ConexionYG.origen("http://example.test",true)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void conservaEvidenciaAisladaYCredencialEnElBackend() throws Exception {
        var api=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        String url="http://127.0.0.1:"+api.getAddress().getPort();
        String credencial="credencial-ficticia";
        var id=new AtomicReference<String>(); var mala=new AtomicBoolean(); var accion=new AtomicReference<String>();
        api.createContext("/api/v1/",e->{
            int codigo=200; Object result;
            try {
                if(e.getRequestHeaders().containsKey("Upgrade")) throw new IOException("El origen local admite HTTP/1.1");
                String ruta=e.getRequestURI().getPath().substring(8);
                if(ruta.equals("keys")) result=claves();
                else if(ruta.equals("activate")){
                    id.set(json.readTree(e.getRequestBody()).get("installationId").asString());
                    var auth=new HashMap<>(emision(id.get(),System.currentTimeMillis()));
                    auth.put("credential",credencial); auth.put("identity",Map.of("clientId","imprenta_test","installationId",id.get())); result=auth;
                } else if(!("Bearer "+credencial).equals(e.getRequestHeaders().getFirst("Authorization"))){
                    codigo=401;result=Map.of("error",Map.of("message","Credencial no válida"));
                } else if(ruta.equals("validate")){
                    result=emision(mala.get()?"otra":id.get(),System.currentTimeMillis());
                } else if(ruta.equals("consultations")){
                    accion.set(json.readTree(e.getRequestBody()).get("requestId").asString());result=Map.of("ticketId","consulta_1");
                } else {codigo=404; result=Map.of();}
            } catch(Exception ex) {codigo=500;result=Map.of();}
            byte[] bytes=json.writeValueAsBytes(result);e.sendResponseHeaders(codigo,bytes.length);e.getResponseBody().write(bytes);e.close();
        });
        api.start();
        try(var pg=EmbeddedPostgres.builder().start();var app=new SpringApplicationBuilder(LaMontanaApplication.class)
                .run("--server.port=0","--spring.datasource.url="+pg.getJdbcUrl("postgres","postgres"),"--spring.datasource.username=postgres",
                    "--spring.datasource.password=","--lamontana.asistencia.url="+url)){
            var yg=app.getBean(ConexionYG.class);
            assertThat(yg.estado()).containsEntry("activada",false);
            assertThat(yg.activar("serie-test","matricula-test")).containsEntry("activada",true);
            assertThat(json.writeValueAsString(yg.estado())).doesNotContain(credencial);
            assertThat(yg.operacion("POST","consultations",Map.of("requestId","mismo-id")).get("ticketId").asString()).isEqualTo("consulta_1");
            assertThat(accion.get()).isEqualTo("mismo-id");
            yg.validar();
            var db=app.getBean(JdbcTemplate.class);
            String ultima=db.queryForObject("SELECT evidencia FROM lamontana.conexion_yg",String.class);
            mala.set(true);
            assertThatThrownBy(yg::validar).isInstanceOfSatisfying(ResponseStatusException.class,x->assertThat(x.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));
            assertThat(db.queryForObject("SELECT evidencia FROM lamontana.conexion_yg",String.class)).isEqualTo(ultima);
            assertThat(new ConexionYG(db,json,url,"DESARROLLO").estado()).containsEntry("activada",true);
            assertThatThrownBy(()->new ConexionYG(db,json,"http://127.0.0.1:9","DESARROLLO").operacion("GET","tickets",null)).isInstanceOf(ResponseStatusException.class);
        } finally { api.stop(0); }
    }
}
