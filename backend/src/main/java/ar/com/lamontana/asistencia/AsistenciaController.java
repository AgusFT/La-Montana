package ar.com.lamontana.asistencia;

import ar.com.lamontana.identidad.SoporteService;
import ar.com.lamontana.identidad.IdentidadService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/admin/asistencia")
public class AsistenciaController {
    private static final String ID = "[A-Za-z0-9_-]{1,100}";
    private final ConexionYG yg;
    private final SoporteService acceso;
    private final JsonMapper json;
    private final IdentidadService identidad;
    public AsistenciaController(ConexionYG yg, SoporteService acceso, JsonMapper json, IdentidadService identidad) {
        this.yg=yg; this.acceso=acceso; this.json=json; this.identidad=identidad;
    }
    @ModelAttribute
    void verificarPropietario(Principal actor, jakarta.servlet.http.HttpServletResponse response) {
        acceso.exigirPropietario(actor.getName());
        response.setHeader("Cache-Control","private, no-store");
    }
    public record Alta(@NotBlank @Size(max=300) String serial,@NotBlank @Size(max=100) String enrollmentToken) {
        @Override public String toString(){return "Activación reservada";}
    }
    public record Recuperacion(@Pattern(regexp="[A-Za-z0-9._-]{1,150}") @NotNull String credential) {
        @Override public String toString(){return "Credencial reservada";}
    }
    @GetMapping("/conexion") public Map<String,Object> conexion() { return yg.estado(); }
    @PostMapping("/activar") public Map<String,Object> activar(@Valid @RequestBody Alta v) { return yg.activar(v.serial,v.enrollmentToken); }
    @PostMapping("/credencial") public Map<String,Object> recuperar(@Valid @RequestBody Recuperacion v) { return yg.recuperar(v.credential); }
    @PostMapping("/validar") public Map<String,Object> validar() { return yg.validar(); }

    private static String pagina(Integer limite,String cursor) {
        if (limite < 1 || limite > 100 || (cursor!=null && cursor.length()>2000)) throw ConexionYG.fallo(HttpStatus.BAD_REQUEST,"Los parámetros de paginación no son válidos.");
        return "?limit="+limite+(cursor==null || cursor.isBlank() ? "" : "&cursor="+URLEncoder.encode(cursor,StandardCharsets.UTF_8));
    }
    @GetMapping("/tickets")
    public JsonNode lista(@RequestParam(defaultValue="30") Integer limit,@RequestParam(required=false) String cursor) {
        return yg.operacion("GET","tickets"+pagina(limit,cursor),null);
    }
    @GetMapping("/tickets/{id}")
    public JsonNode detalle(@PathVariable @Pattern(regexp=ID) String id,@RequestParam(defaultValue="30") Integer limit,@RequestParam(required=false) String cursor) {
        return yg.operacion("GET","tickets/"+id+pagina(limit,cursor),null);
    }
    @PostMapping("/consultas")
    public JsonNode consulta(@RequestBody JsonNode datos) { return yg.operacion("POST","consultations",datos); }
    @PostMapping("/tickets/{id}/messages")
    public JsonNode mensaje(@PathVariable @Pattern(regexp=ID) String id,@RequestBody JsonNode datos) { return yg.operacion("POST","tickets/"+id+"/messages",datos); }
    @PostMapping("/tickets/{id}/decision")
    public JsonNode decision(@PathVariable @Pattern(regexp=ID) String id,@RequestBody tools.jackson.databind.node.ObjectNode datos, Principal actor) {
        var perfil=identidad.perfil(actor.getName());
        String firmante=(perfil.nombre()+" "+perfil.apellido()).strip();
        datos.put("ownerName",firmante.substring(0,Math.min(160,firmante.length())));
        return yg.operacion("POST","tickets/"+id+"/decision",datos);
    }
    @PostMapping("/tickets/{id}/messages/{messageId}/ack")
    public JsonNode acuse(@PathVariable @Pattern(regexp=ID) String id,@PathVariable @Pattern(regexp=ID) String messageId) {
        return yg.operacion("POST","tickets/"+id+"/messages/"+messageId+"/ack",Map.of());
    }
    @PostMapping(path={"/tickets/{id}/receipts","/tickets/{id}/attachments"}, consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public JsonNode adjuntar(@PathVariable @Pattern(regexp=ID) String id,@RequestParam @Pattern(regexp=ID) String requestId,
            @RequestParam(required=false) @Pattern(regexp=ID) String messageId,@RequestParam MultipartFile file,
            jakarta.servlet.http.HttpServletRequest request) throws IOException {
        boolean recibo = request.getServletPath().endsWith("/receipts");
        String nombre=file.getOriginalFilename(), mime=file.getContentType();
        if (file.isEmpty() || file.getSize()>5L*1024*1024) throw ConexionYG.fallo(HttpStatus.PAYLOAD_TOO_LARGE,"Elegí un archivo de hasta 5 MiB con contenido.");
        if (nombre==null || nombre.isBlank() || nombre.length()>255 || nombre.matches("(?s).*[\\p{Cntrl}\"\\\\/].*")) throw ConexionYG.fallo(HttpStatus.BAD_REQUEST,"Revisá el nombre del archivo.");
        if (mime==null || !Set.of("application/pdf","image/png","image/jpeg","text/plain").contains(mime) ||
            (recibo && !Set.of("application/pdf","image/png").contains(mime))) throw ConexionYG.fallo(HttpStatus.UNSUPPORTED_MEDIA_TYPE,"Elegí un tipo de archivo admitido.");
        if (!recibo && messageId==null) throw ConexionYG.fallo(HttpStatus.BAD_REQUEST,"Falta identificar el mensaje.");
        String boundary=UUID.randomUUID().toString();
        String cabecera=campo(boundary,"requestId",requestId)+(recibo ? "" : campo(boundary,"messageId",messageId))+
            "--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+nombre+"\"\r\nContent-Type: "+mime+"\r\n\r\n";
        var cuerpo=HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofString(cabecera),
            HttpRequest.BodyPublishers.ofByteArray(file.getBytes()),HttpRequest.BodyPublishers.ofString("\r\n--"+boundary+"--\r\n"));
        var r=yg.archivo("POST","tickets/"+id+(recibo?"/receipts":"/attachments"),"multipart/form-data; boundary="+boundary,cuerpo);
        return json.readTree(r.body());
    }
    private static String campo(String limite,String nombre,String valor) {
        return "--"+limite+"\r\nContent-Disposition: form-data; name=\""+nombre+"\"\r\n\r\n"+valor+"\r\n";
    }
    @GetMapping("/attachments/{id}")
    public ResponseEntity<byte[]> descargar(@PathVariable @Pattern(regexp=ID) String id) {
        var r=yg.archivo("GET","attachments/"+id,null,HttpRequest.BodyPublishers.noBody());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
            .header(HttpHeaders.CONTENT_DISPOSITION,r.headers().firstValue("Content-Disposition").orElse("attachment"))
            .contentType(MediaType.APPLICATION_OCTET_STREAM).body(r.body());
    }
}
