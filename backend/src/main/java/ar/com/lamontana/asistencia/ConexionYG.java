package ar.com.lamontana.asistencia;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ConexionYG {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final JdbcTemplate db;
    private final JsonMapper json;
    private final String origen;

    public ConexionYG(JdbcTemplate db, JsonMapper json, @Value("${lamontana.asistencia.url:}") String url,
                      @Value("${lamontana.instalacion.modo}") String modo) {
        this.db = db;
        this.json = json;
        this.origen = origen(url.isBlank() && modo.equals("STANDARD") ? "https://yg-soluciones.com" : url, modo.equals("DESARROLLO"));
    }

    static String origen(String url, boolean desarrollo) {
        if (url.isBlank()) return "";
        URI uri = URI.create(url.trim());
        boolean local = Set.of("127.0.0.1","localhost","[::1]").contains(Objects.toString(uri.getHost(),""));
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null ||
            !Set.of("", "/").contains(uri.getRawPath()) ||
            !("https".equals(uri.getScheme()) || (desarrollo && local && "http".equals(uri.getScheme()))))
            throw new IllegalArgumentException("La URL de asistencia debe ser un origen HTTPS. Desarrollo admite HTTP en la interfaz local.");
        return uri.getScheme()+"://"+uri.getRawAuthority();
    }

    private record Datos(String origen,String cliente,String credencial,String evidencia,String claves,long proxima) {
        @Override public String toString() { return "Datos de instalación reservados"; }
    }
    private Optional<Datos> guardados() {
        return db.query("SELECT origen,cliente,credencial,evidencia,claves_publicas,proxima_validacion FROM lamontana.conexion_yg WHERE unica",
            (r,n)->new Datos(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getTimestamp(6).getTime())).stream().findFirst();
    }
    private String instalacion() {
        return db.queryForObject("SELECT id_instalacion::text FROM lamontana.entorno_instalacion WHERE unica",String.class);
    }
    private Datos vinculada() {
        Datos datos = guardados().orElseThrow(()->fallo(HttpStatus.CONFLICT,"Primero vinculá esta instalación con YG."));
        if (!datos.origen.equals(origen)) throw fallo(HttpStatus.CONFLICT,"El origen configurado difiere del que emitió la credencial.");
        return datos;
    }
    private void bloquear() { db.execute("SELECT pg_advisory_xact_lock(764049)"); }
    public Map<String,Object> estado() {
        var datos = guardados();
        var result = new LinkedHashMap<String,Object>();
        result.put("configurada", !origen.isEmpty());
        result.put("activada", datos.isPresent());
        result.put("installationId",instalacion());
        if (datos.isPresent()) {
            var d=vinculada();
            JsonNode verificada=EvidenciaYG.verificar(d.evidencia,json.readTree(d.claves),d.cliente,instalacion(),System.currentTimeMillis(),true);
            result.put("estado",verificada);
            result.put("vencida",verificada.path("validUntil").asLong() <= System.currentTimeMillis());
        }
        return result;
    }
    @Transactional
    public Map<String,Object> activar(String serial,String matricula) {
        bloquear();
        if (guardados().isPresent()) throw fallo(HttpStatus.CONFLICT,"La instalación ya está vinculada con YG.");
        String id=instalacion();
        // Obtener las claves primero evita consumir la matrícula si la infraestructura de firma está caída.
        JsonNode claves=respuesta(null,"GET","keys",null);
        JsonNode r=respuesta(null,"POST","activate",Map.of("serial",serial,"enrollmentToken",matricula,"installationId",id));
        String credencial=r.path("credential").asString("");
        String cliente=r.path("identity").path("clientId").asString("");
        if (credencial.isBlank() || cliente.isBlank() || !id.equals(r.path("identity").path("installationId").asString()))
            throw fallo(HttpStatus.BAD_GATEWAY,"La activación devolvió una identidad incompleta. Consultá a YG antes de reintentar.");
        guardar(cliente,id,credencial,r,claves);
        return estado();
    }
    @Transactional
    public Map<String,Object> recuperar(String credencial) {
        bloquear();
        String id=instalacion();
        JsonNode claves=respuesta(null,"GET","keys",null);
        JsonNode r=respuesta(credencial,"POST","validate",Map.of("requestId",UUID.randomUUID().toString()));
        String cliente=guardados().isPresent() ? vinculada().cliente : r.path("state").path("clientId").asString("");
        if (cliente.isBlank()) throw fallo(HttpStatus.BAD_GATEWAY,"YG no confirmó la imprenta.");
        guardar(cliente,id,credencial,r,claves);
        return estado();
    }
    @Transactional
    public Map<String,Object> validar() {
        bloquear();
        actualizar(vinculada());
        return estado();
    }
    @Scheduled(fixedDelay=300000, initialDelay=45000)
    @Transactional
    public void validarSiCorresponde() {
        if (origen.isBlank() || !Boolean.TRUE.equals(db.queryForObject("SELECT pg_try_advisory_xact_lock(764049)",Boolean.class))) return;
        guardados().filter(d -> d.origen.equals(origen) && d.proxima <= System.currentTimeMillis()).ifPresent(this::actualizar);
    }
    private void actualizar(Datos d) {
        // Una validación perdida puede vencer en YG antes de que la instalación recupere la red.
        // Los reintentos del período comparten clave; un período posterior pide evidencia fresca.
        String requestId=idValidacion(d.cliente,d.proxima,System.currentTimeMillis());
        JsonNode claves=respuesta(null,"GET","keys",null);
        JsonNode r=respuesta(d.credencial,"POST","validate",Map.of("requestId",requestId));
        guardar(d.cliente,instalacion(),d.credencial,r,claves);
    }
    static String idValidacion(String cliente,long proxima,long ahora) {
        long periodo=Math.max(0, (ahora-proxima)/EvidenciaYG.DIA);
        return UUID.nameUUIDFromBytes((cliente+":"+proxima+":"+periodo).getBytes(StandardCharsets.UTF_8)).toString();
    }
    private void guardar(String cliente,String instalacion,String credencial,JsonNode r,JsonNode claves) {
        String evidencia=r.path("evidence").asString("");
        JsonNode datos=EvidenciaYG.verificar(evidencia,claves,cliente,instalacion,System.currentTimeMillis(),false);
        db.update("""
            INSERT INTO lamontana.conexion_yg(unica,origen,cliente,credencial,evidencia,claves_publicas,proxima_validacion)
            VALUES (true,?,?,?,?,?,?) ON CONFLICT (unica) DO UPDATE SET credencial=excluded.credencial,evidencia=excluded.evidencia,
                claves_publicas=excluded.claves_publicas,proxima_validacion=excluded.proxima_validacion
            """,origen,cliente,credencial,evidencia,json.writeValueAsString(claves),new Timestamp(datos.path("nextCheckAt").asLong()));
    }
    public void comprobarTicket(String id) {
        JsonNode ticket=operacion("GET","tickets/"+id+"?limit=1",null).path("ticket");
        if (!"ticket".equals(ticket.path("recordKind").asString()) || "resolved".equals(ticket.path("status").asString()))
            throw fallo(HttpStatus.CONFLICT,"Elegí un ticket abierto de tu imprenta para la autorización.");
    }
    JsonNode operacion(String metodo,String ruta,Object body) {
        return respuesta(vinculada().credencial,metodo,ruta,body);
    }
    private JsonNode respuesta(String credencial,String metodo,String ruta,Object body) {
        var r=enviar(credencial,metodo,ruta,body==null ? null : "application/json",
            body==null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body)));
        return json.readTree(r.body());
    }
    HttpResponse<byte[]> archivo(String metodo,String ruta,String contentType,HttpRequest.BodyPublisher body) {
        return enviar(vinculada().credencial,metodo,ruta,contentType,body);
    }
    private HttpResponse<byte[]> enviar(String credencial,String metodo,String ruta,String contentType,HttpRequest.BodyPublisher body) {
        if (origen.isEmpty()) throw fallo(HttpStatus.SERVICE_UNAVAILABLE,"Falta configurar LM_YG_URL en el servidor de la imprenta.");
        var req=HttpRequest.newBuilder(URI.create(origen+"/api/v1/"+ruta)).timeout(Duration.ofSeconds(20)).method(metodo,body);
        // Next en desarrollo habla HTTP/1.1 en claro y cierra las solicitudes de upgrade h2c.
        if (origen.startsWith("http://")) req.version(HttpClient.Version.HTTP_1_1);
        if (credencial!=null) req.header("Authorization","Bearer "+credencial);
        if (contentType!=null) req.header("Content-Type",contentType);
        try {
            var r=http.send(req.build(), HttpResponse.BodyHandlers.ofByteArray());
            if (r.statusCode()>=200 && r.statusCode()<300) return r;
            String mensaje="YG no confirmó la operación. Podés reintentar con el mismo número de solicitud.";
            try { mensaje=json.readTree(r.body()).path("error").path("message").asString(mensaje); } catch (RuntimeException ignored) { }
            var status=HttpStatus.resolve(r.statusCode());
            throw fallo(status==HttpStatus.UNAUTHORIZED ? HttpStatus.CONFLICT : status==null || status.is3xxRedirection() ? HttpStatus.BAD_GATEWAY : status,mensaje);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw fallo(HttpStatus.SERVICE_UNAVAILABLE,"Se interrumpió la conexión con YG.");
        } catch (IOException ex) {
            throw fallo(HttpStatus.SERVICE_UNAVAILABLE,"No pudimos comunicarnos con YG. Conservá el borrador y volvé a intentar.");
        }
    }
    static ResponseStatusException fallo(HttpStatus status,String mensaje) { return new ResponseStatusException(status,mensaje); }
}
