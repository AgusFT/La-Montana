package ar.com.lamontana.instalacion;

import ar.com.lamontana.identidad.CorreoService;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

/** Operaciones enumeradas de la instalación. La autorización local la confirma el asistente nativo. */
@RestController
public class ConfiguracionLocalController {
    private static final Set<String> CAMPOS = Set.of("bind","webPuerto","dominio","origenProxy","correoModo","smtpHost","smtpPuerto","smtpFrom","smtpUser","smtpPassword","seguridad");
    private final Path datos;
    private final String token;
    private final JdbcTemplate jdbc;
    private final SessionRepository<? extends Session> sesiones;
    private final CorreoService correo;
    private final EstadoCorreoInstalacion estadoCorreo;
    private final ObjectMapper json = new ObjectMapper();

    public ConfiguracionLocalController(@Value("${lamontana.instalacion.directorio:}") String directorio,
            @Value("${lamontana.instalacion.token:}") String token, JdbcTemplate jdbc,
            SessionRepository<? extends Session> sesiones, CorreoService correo, EstadoCorreoInstalacion estadoCorreo) {
        datos=directorio.isBlank()?null:Path.of(directorio).toAbsolutePath().normalize();
        this.token=token;this.jdbc=jdbc;this.sesiones=sesiones;this.correo=correo;this.estadoCorreo=estadoCorreo;
    }
    public record Solicitar(@NotNull UUID operacion,@Pattern(regexp="CONFIGURAR|IMPRESORAS") @NotNull String accion,
                            @Size(max=12) Map<String,String> valores,@Size(max=64) String version) {
        @JsonAnySetter public void desconocido(String campo,Object valor){throw new IllegalArgumentException("Campo desconocido.");}
        @Override public String toString(){return "SolicitudLocal[privada]";}
    }
    public record Prueba(@NotBlank @Email @Size(max=254) String destino){}
    public record Codigo(@Pattern(regexp="[A-Z0-9]{12}") @NotNull String codigo){}
    public record Peticion(String id,String instalacion,String sesion,String actor,String accion,String estado,long vence,
                           String version,Map<String,String> valores,String resultado) {
        @Override public String toString(){return "PeticionLocal[privada]";}
    }
    private ResponseStatusException error(HttpStatus status,String mensaje){return new ResponseStatusException(status,mensaje);}
    private void propietario(String actor){
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol) WHERE u.correo=? AND u.estado='ACTIVO' AND u.es_administrador_propietario AND NOT u.es_soporte AND NOT u.debe_cambiar_contrasena AND r.codigo='ADMIN_ADMIN' AND r.activo)",Boolean.class,actor)))
            throw error(HttpStatus.FORBIDDEN,"Solo el propietario puede configurar el servidor.");
    }
    private void disponible(){if(datos==null||token.length()<32)throw error(HttpStatus.SERVICE_UNAVAILABLE,"Abrí esta función en la instalación de Windows actualizada.");}
    private Properties config() throws IOException {disponible();var p=new Properties();try(var r=Files.newBufferedReader(datos.resolve("instalacion.properties"))){p.load(r);}return p;}
    private String identidad() throws IOException {return config().getProperty("id","");}
    private static String hash(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    private Path archivo(UUID id) throws IOException {disponible();Path dir=datos.resolve("configuracion-local/solicitudes");Files.createDirectories(dir);return dir.resolve(id+".json");}
    private Path permiso(HttpSession s)throws IOException{disponible();Path dir=datos.resolve("configuracion-local/autorizaciones");Files.createDirectories(dir);return dir.resolve(hash(s.getId())+".json");}
    private void escribir(Path p,Object objeto)throws IOException{
        Path tmp=Files.createTempFile(p.getParent(),".config-",".tmp");
        try{Files.writeString(tmp,json.writeValueAsString(objeto));Files.move(tmp,p,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}
    }
    private boolean local(HttpSession s,String actor)throws IOException{
        if(datos==null)return false;
        Path p=permiso(s);if(!Files.isRegularFile(p))return false;
        var v=json.readTree(Files.readString(p));
        return actor.equals(v.path("actor").asString())&&identidad().equals(v.path("instalacion").asString())&&v.path("sesionConfirmada").asBoolean();
    }
    private void exigirLocal(HttpSession s,String actor)throws IOException{propietario(actor);disponible();if(!local(s,actor))throw error(HttpStatus.FORBIDDEN,"Abrí Configuración en la PC servidor e ingresá como propietario.");}
    private void auditar(String actor,String accion,String resultado)throws IOException{
        Path p=datos.resolve("registros");Files.createDirectories(p);
        Files.writeString(p.resolve("configuracion-local.jsonl"),json.writeValueAsString(Map.of("fecha",Instant.now().toString(),"actor",actor,"accion",accion,"resultado",resultado))+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    private Peticion leer(UUID id)throws IOException{
        Path p=archivo(id);if(!Files.isRegularFile(p))throw error(HttpStatus.NOT_FOUND,"La solicitud no existe o venció.");
        Peticion v=json.readValue(Files.readString(p),Peticion.class);
        if(!id.toString().equals(v.id())||!identidad().equals(v.instalacion()))throw error(HttpStatus.CONFLICT,"La solicitud pertenece a otro servidor.");
        Path result=datos.resolve("configuracion-resultado.properties");
        if(v.estado().equals("EN_CURSO")&&Files.isRegularFile(result)){
            Properties outcome=new Properties();try(var r=Files.newBufferedReader(result)){outcome.load(r);}
            if(id.toString().equals(outcome.getProperty("id"))){
                boolean ok="COMPLETADA".equals(outcome.getProperty("estado"));
                v=estado(v,ok?"COMPLETADA":"RECUPERADA",v.accion().equals("IMPRESORAS")?"El servidor se reinició. Volvé a consultar las impresoras para verificar el resultado de Windows.":ok?"La configuración se aplicó y los servicios están disponibles.":"Se recuperó la configuración anterior. Revisá Mantenimiento antes de reintentar.");
                escribir(p,v);auditar(v.actor(),v.accion(),v.estado());
            }
        }
        return v;
    }
    private Map<String,Object> vista(Peticion v)throws IOException{
        var result=new LinkedHashMap<String,Object>(Map.of("id",v.id(),"accion",v.accion(),"estado",v.estado(),"resultado",v.resultado(),"vence",v.vence()));
        if(v.estado().equals("PENDIENTE"))result.put("enlace","lamontana-"+config().getProperty("modo").toLowerCase(Locale.ROOT)+"://local/"+v.id());
        return result;
    }
    private Peticion estado(Peticion v,String estado,String resultado){return new Peticion(v.id(),v.instalacion(),v.sesion(),v.actor(),v.accion(),estado,v.vence(),v.version(),Map.of(),resultado);}
    private void limpiar()throws IOException{
        try(var files=Files.list(archivo(UUID.randomUUID()).getParent())){
            for(Path p:files.filter(f->f.getFileName().toString().matches("[a-f0-9-]{36}[.]json")).toList()){
                Peticion v=leer(UUID.fromString(p.getFileName().toString().replace(".json","")));
                if(v.estado().equals("PENDIENTE")&&v.vence()<System.currentTimeMillis())escribir(p,estado(v,"VENCIDA","La solicitud venció. Volvé a iniciarla."));
                if(!v.estado().equals("EN_CURSO")&&v.vence()<System.currentTimeMillis()-86400000)Files.deleteIfExists(p);
            }
        }
    }
    @GetMapping("/api/admin/instalacion/estado")
    public synchronized Map<String,Object> estado(java.security.Principal p,HttpSession s)throws IOException{
        propietario(p.getName());
        var respuesta=new LinkedHashMap<String,Object>();
        respuesta.put("disponible",datos!=null);
        respuesta.put("correo",estadoCorreo.estado());
        boolean confirmada=local(s,p.getName());
        respuesta.put("autorizado",confirmada);
        if(datos!=null&&!confirmada){
            Properties cfg=config();
            UUID reto=(UUID)s.getAttribute("servidorReto");
            Long vence=(Long)s.getAttribute("servidorRetoVence");
            if(reto==null||vence==null||vence<System.currentTimeMillis()){
                reto=UUID.randomUUID();s.setAttribute("servidorReto",reto);s.setAttribute("servidorRetoVence",System.currentTimeMillis()+180000);
            }
            respuesta.put("entradaServidor",origenServidor(cfg));
            respuesta.put("control",Integer.parseInt(cfg.getProperty("controlPuerto")));
            respuesta.put("reto",reto);
        }
        return respuesta;
    }

    private String origenServidor(Properties cfg){
        return cfg.getProperty("dominio","").isBlank()
                ?"http://127.0.0.1:"+cfg.getProperty("webPuerto")
                :"http://127.0.0.1:"+cfg.getProperty("puertoInternoWeb");
    }
    private void soloControl(jakarta.servlet.http.HttpServletRequest peticion){
        if(!"127.0.0.1".equals(peticion.getRemoteAddr())||!("127.0.0.1:"+peticion.getLocalPort()).equals(peticion.getHeader("Host"))
                ||peticion.getHeader("Forwarded")!=null||peticion.getHeader("X-Forwarded-For")!=null)
            throw error(HttpStatus.FORBIDDEN,"Abrí la aplicación en la PC servidor.");
    }
    private String firma(UUID reto){
        try{
            var mac=javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(token.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(("presencia-local:"+reto).getBytes(StandardCharsets.UTF_8)));
        }catch(GeneralSecurityException e){throw new IllegalStateException(e);}
    }

    /** El navegador consulta este puerto de loopback directamente. El proxy web no publica esta ruta. */
    @GetMapping("/api/instalador/presencia/{reto}")
    public org.springframework.http.ResponseEntity<Map<String,String>> presencia(@PathVariable UUID reto,
            @RequestHeader("Origin") String origen,jakarta.servlet.http.HttpServletRequest peticion)throws IOException{
        soloControl(peticion);
        if(!origenServidor(config()).equals(origen))throw error(HttpStatus.FORBIDDEN,"Usá la dirección local del servidor.");
        return org.springframework.http.ResponseEntity.ok().header("Vary","Origin").header("Access-Control-Allow-Origin",origen)
                .header("Cache-Control","no-store").body(Map.of("firma",firma(reto)));
    }
    public record Presencia(@NotNull UUID reto,@NotNull @Pattern(regexp="[a-f0-9]{64}") String firma){}
    @PostMapping("/api/admin/instalacion/presencia")
    public synchronized Map<String,Boolean> vincular(java.security.Principal p,HttpSession s,@Valid @RequestBody Presencia in)throws IOException{
        propietario(p.getName());disponible();
        Long vence=(Long)s.getAttribute("servidorRetoVence");
        if(!in.reto().equals(s.getAttribute("servidorReto"))||vence==null||vence<System.currentTimeMillis()
                ||!MessageDigest.isEqual(firma(in.reto()).getBytes(StandardCharsets.US_ASCII),in.firma().getBytes(StandardCharsets.US_ASCII)))
            throw error(HttpStatus.FORBIDDEN,"No se pudo comprobar el acceso desde el servidor.");
        s.removeAttribute("servidorReto");s.removeAttribute("servidorRetoVence");
        escribir(permiso(s),Map.of("actor",p.getName(),"instalacion",identidad(),"sesionConfirmada",true));
        return Map.of("autorizado",true);
    }

    // El lanzador sin elevar solo puede cancelar una solicitud pendiente cuyo identificador recibió.
    @PostMapping("/api/instalador/local/{id}/cancelar")
    public synchronized Map<String,Boolean> cancelar(@PathVariable UUID id,@RequestHeader("X-LaMontana-Cancelar") UUID ticket,
            jakarta.servlet.http.HttpServletRequest peticion)throws IOException{
        soloControl(peticion);
        if(!id.equals(ticket)||peticion.getHeader("Origin")!=null)throw error(HttpStatus.FORBIDDEN,"Solicitud no válida.");
        Peticion v=leer(id);
        if(v.estado().equals("PENDIENTE")){
            escribir(archivo(id),estado(v,"CANCELADA","Se canceló el permiso de Windows. Podés revisar los cambios y volver a guardar."));
            auditar(v.actor(),v.accion(),"CANCELADA");
        }
        return Map.of("recibida",true);
    }
    @GetMapping("/api/admin/instalacion/configuracion")
    public synchronized Map<String,Object> configuracion(java.security.Principal p,HttpSession s)throws IOException{
        exigirLocal(s,p.getName());Properties cfg=config();var fields=new LinkedHashMap<String,String>();
        for(String k:CAMPOS)if(!k.equals("smtpPassword")&&!k.equals("seguridad"))fields.put(k,cfg.getProperty(k,""));
        fields.put("correoModo",cfg.getProperty("correoModo",cfg.getProperty("modo").equals("DESARROLLO")?"LOCAL":cfg.getProperty("smtpHost","").isBlank()?"NINGUNO":"REAL"));
        fields.put("seguridad",cfg.getProperty("smtpSsl","false").equals("true")?"TLS":cfg.getProperty("smtpTls","false").equals("true")?"STARTTLS":"Sin cifrado");
        fields.putIfAbsent("smtpPuerto","587");
        var runtime=new Properties();Path state=datos.resolve("estado-runtime.properties");if(Files.isRegularFile(state))try(var r=Files.newBufferedReader(state)){runtime.load(r);}
        return Map.of("perfil",cfg.getProperty("modo"),"valores",fields,"tieneClave",!cfg.getProperty("smtpPassword","").isEmpty(),
            "entradaLocal","http://"+(!cfg.getProperty("dominio","").isBlank()?"127.0.0.1:"+cfg.getProperty("puertoInternoWeb"):cfg.getProperty("bind")+":"+cfg.getProperty("webPuerto"))+"/",
            "entradaPublica",!cfg.getProperty("dominio","").isBlank()?"https://"+cfg.getProperty("dominio"):cfg.getProperty("origenProxy",""),
            "version",hash(Files.readString(datos.resolve("instalacion.properties"))),"estado",runtime.getProperty("estado","DESCONOCIDO"),
            "detalle",runtime.getProperty("detalle","Consultá el estado del servidor en Windows."),
            "buzon",fields.get("correoModo").equals("LOCAL")?"http://127.0.0.1:"+cfg.getProperty("buzonPuerto")+"/":"");
    }
    @PostMapping("/api/admin/instalacion/solicitudes")
    public synchronized Map<String,Object> solicitar(java.security.Principal p,HttpSession s,@Valid @RequestBody Solicitar in)throws IOException{
        propietario(p.getName());disponible();limpiar();
        exigirLocal(s,p.getName());
        Map<String,String> values=in.valores()==null?Map.of():in.valores();
        if(!CAMPOS.containsAll(values.keySet())||values.values().stream().anyMatch(v->v==null||v.length()>512||v.matches("(?s).*[\\r\\n\\x00].*")))throw error(HttpStatus.BAD_REQUEST,"Revisá los campos de configuración.");
        if(!in.accion().equals("CONFIGURAR")&&(!values.isEmpty()||in.version()!=null))throw error(HttpStatus.BAD_REQUEST,"Esta operación no admite configuración.");
        if(in.accion().equals("CONFIGURAR")){
            if(!values.keySet().equals(CAMPOS)||!Set.of("LOCAL","REAL","NINGUNO").contains(values.get("correoModo"))||in.version()==null||!in.version().matches("[a-f0-9]{64}"))throw error(HttpStatus.BAD_REQUEST,"Completá la configuración antes de continuar.");
            if(!in.version().equals(hash(Files.readString(datos.resolve("instalacion.properties")))))throw error(HttpStatus.CONFLICT,"La configuración cambió. Actualizá la pantalla.");
        }
        Path file=archivo(in.operacion());
        if(Files.exists(file)){
            Peticion old=leer(in.operacion());
            if(!old.actor().equals(p.getName())||!old.sesion().equals(s.getId())||!old.accion().equals(in.accion()))throw error(HttpStatus.CONFLICT,"La operación ya se usó.");
            return vista(old);
        }
        try(var files=Files.list(file.getParent())){
            long pending=files.filter(f->f.toString().endsWith(".json")).map(f->{try{return json.readValue(Files.readString(f),Peticion.class);}catch(IOException e){throw new java.io.UncheckedIOException(e);}})
                .filter(v->v.actor().equals(p.getName())&&(v.estado().equals("PENDIENTE")||v.estado().equals("EN_CURSO"))).count();
            if(pending>=5)throw error(HttpStatus.CONFLICT,"Completá o esperá que venzan las solicitudes anteriores.");
        }
        Peticion v=new Peticion(in.operacion().toString(),identidad(),s.getId(),p.getName(),in.accion(),"PENDIENTE",System.currentTimeMillis()+180000,in.version(),values,"Confirmá esta operación en la ventana de Windows.");
        escribir(file,v);auditar(v.actor(),v.accion(),"SOLICITADA");
        return vista(v);
    }
    @GetMapping("/api/admin/instalacion/solicitudes/{id}")
    public synchronized Map<String,Object> resultado(java.security.Principal p,HttpSession s,@PathVariable UUID id)throws IOException{
        propietario(p.getName());limpiar();Peticion v=leer(id);
        if(!v.actor().equals(p.getName())||!v.sesion().equals(s.getId()))throw error(HttpStatus.FORBIDDEN,"La solicitud pertenece a otra sesión.");
        return vista(v);
    }
    private Peticion instalador(String recibido,UUID id)throws IOException{
        disponible();if(!MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),recibido.getBytes(StandardCharsets.UTF_8)))throw error(HttpStatus.FORBIDDEN,"Autorización de instalación inválida.");
        Peticion v=leer(id);propietario(v.actor());
        if(sesiones.findById(v.sesion())==null||!v.estado().equals("PENDIENTE")||v.vence()<System.currentTimeMillis())throw error(HttpStatus.CONFLICT,"La solicitud venció, se utilizó o su sesión terminó.");
        return v;
    }
    public record Pausa(@NotNull UUID id){}
    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/api/instalador/local/pausa")
    public synchronized Map<String,String> pausa(@RequestHeader("X-LaMontana-Instalacion") String recibido,@Valid @RequestBody Pausa in)throws IOException{
        disponible();if(!MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),recibido.getBytes(StandardCharsets.UTF_8)))throw error(HttpStatus.FORBIDDEN,"Autorización de instalación inválida.");
        for(long lock:new long[]{764003,764001,764002,764004})jdbc.execute("SELECT pg_advisory_xact_lock("+lock+")");
        if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.envio_impresion_local WHERE estado NOT IN ('FINALIZADO_COLA','FINALIZADO_IMPRESORA','ERROR','CANCELADO','VERIFICADO_MANUAL'))",Boolean.class)))throw error(HttpStatus.CONFLICT,"Hay envíos pendientes. Revisá impresión antes de reiniciar.");
        Path pause=datos.resolve("configuracion-pausa");
        if(Files.exists(pause)&&!Files.readString(pause).equals(in.id().toString()))throw error(HttpStatus.CONFLICT,"Ya hay otra configuración en curso.");
        Files.writeString(pause,in.id().toString());return Map.of("estado","PAUSADA");
    }
    @GetMapping("/api/instalador/local/{id}")
    public synchronized Map<String,Object> consultar(@RequestHeader("X-LaMontana-Instalacion") String recibido,@PathVariable UUID id)throws IOException{
        Peticion v=instalador(recibido,id);return Map.of("actor",v.actor(),"accion",v.accion(),"instalacion",v.instalacion());
    }
    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/api/instalador/local/{id}/confirmar")
    public synchronized Map<String,Object> confirmar(@RequestHeader("X-LaMontana-Instalacion") String recibido,@PathVariable UUID id)throws IOException{
        Peticion v=instalador(recibido,id);
        for(long lock:new long[]{764003,764001,764002,764004})jdbc.execute("SELECT pg_advisory_xact_lock("+lock+")");
        if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.envio_impresion_local WHERE estado NOT IN ('FINALIZADO_COLA','FINALIZADO_IMPRESORA','ERROR','CANCELADO','VERIFICADO_MANUAL'))",Boolean.class)))throw error(HttpStatus.CONFLICT,"Terminá o verificá los envíos de impresión pendientes antes de cambiar la instalación o sus impresoras.");
        if(!Set.of("CONFIGURAR","IMPRESORAS").contains(v.accion()))throw error(HttpStatus.CONFLICT,"Volvé a abrir Configuración.");
        Path grant=datos.resolve("configuracion-local/autorizaciones/"+hash(v.sesion())+".json");
        if(!Files.isRegularFile(grant))throw error(HttpStatus.FORBIDDEN,"Abrí Configuración en la PC servidor.");
        var permiso=json.readTree(Files.readString(grant));
        if(!permiso.path("sesionConfirmada").asBoolean()||!v.actor().equals(permiso.path("actor").asString())||!v.instalacion().equals(permiso.path("instalacion").asString()))throw error(HttpStatus.FORBIDDEN,"Abrí Configuración en la PC servidor.");
        try(var files=Files.list(archivo(id).getParent())){
            if(files.filter(f->f.toString().endsWith(".json")).anyMatch(f->{try{return json.readValue(Files.readString(f),Peticion.class).estado().equals("EN_CURSO");}catch(IOException e){throw new java.io.UncheckedIOException(e);}}))throw error(HttpStatus.CONFLICT,"Ya hay una operación local en curso. Consultá Mantenimiento.");
        }
        v=new Peticion(v.id(),v.instalacion(),v.sesion(),v.actor(),v.accion(),"EN_CURSO",v.vence(),v.version(),v.valores(),"Operación confirmada en Windows.");
        Path pause=datos.resolve("configuracion-pausa");
        if(Files.exists(pause)&&!Files.readString(pause).equals(id.toString()))throw error(HttpStatus.CONFLICT,"Hay una operación pendiente. Usá Iniciar o recuperar La Montaña.");
        Files.writeString(pause,id.toString());
        escribir(archivo(id),v);auditar(v.actor(),v.accion(),v.estado());return vista(v);
    }
    @PostMapping("/api/admin/instalacion/correo")
    public synchronized Map<String,String> probar(java.security.Principal p,HttpSession s,@Valid @RequestBody Prueba in)throws IOException{
        exigirLocal(s,p.getName());String huella=estadoCorreo.huella();
        if(!estadoCorreo.estado().configurado())throw error(HttpStatus.CONFLICT,"Primero elegí correo real o buzón local y aplicá los cambios en Windows.");
        if(!estadoCorreo.aplicada(huella)||Files.exists(datos.resolve("configuracion-pausa")))throw error(HttpStatus.CONFLICT,"Esperá a que termine de aplicarse la configuración y se reinicien los servicios antes de enviar la prueba.");
        Long last=(Long)s.getAttribute("correoLocalPruebaFecha");
        if(last!=null&&last>System.currentTimeMillis()-30000)throw error(HttpStatus.TOO_MANY_REQUESTS,"Esperá 30 segundos antes de enviar otra prueba.");
        s.setAttribute("correoLocalPruebaFecha",System.currentTimeMillis());String codigo=UUID.randomUUID().toString().replace("-","").substring(0,12).toUpperCase(Locale.ROOT);
        s.removeAttribute("correoLocalPruebaHash");s.removeAttribute("correoLocalPruebaIntentos");
        correo.enviarCodigo(in.destino(),"Comprobación de correo de la imprenta",codigo);
        s.setAttribute("correoLocalPruebaConfiguracion",huella);s.setAttribute("correoLocalPruebaHash",hash(codigo));s.setAttribute("correoLocalPruebaIntentos",0);
        auditar(p.getName(),"CORREO","ENVIO_ACEPTADO");return Map.of("mensaje","Envío aceptado. Ingresá el código recibido para comprobar la recepción.");
    }
    @PostMapping("/api/admin/instalacion/correo/confirmar")
    public synchronized Map<String,String> recepcion(java.security.Principal p,HttpSession s,@Valid @RequestBody Codigo in)throws IOException{
        exigirLocal(s,p.getName());Long fecha=(Long)s.getAttribute("correoLocalPruebaFecha");Integer intentos=(Integer)s.getAttribute("correoLocalPruebaIntentos");
        if(fecha==null||fecha<System.currentTimeMillis()-900000||intentos==null||intentos>=5)throw error(HttpStatus.CONFLICT,"El código de prueba venció o ya se usó. Enviá otra prueba; la configuración guardada sigue vigente.");
        String huella=(String)s.getAttribute("correoLocalPruebaConfiguracion");
        if(huella==null||!huella.equals(estadoCorreo.huella())||!estadoCorreo.aplicada(huella))throw error(HttpStatus.CONFLICT,"El correo cambió después de enviar este código. Aplicá los cambios y enviá una nueva prueba.");
        s.setAttribute("correoLocalPruebaIntentos",intentos+1);
        if(!hash(in.codigo()).equals(s.getAttribute("correoLocalPruebaHash")))throw error(HttpStatus.BAD_REQUEST,"El código no coincide.");
        estadoCorreo.confirmar(huella);s.removeAttribute("correoLocalPruebaHash");s.removeAttribute("correoLocalPruebaIntentos");s.removeAttribute("correoLocalPruebaConfiguracion");auditar(p.getName(),"CORREO","RECEPCION_CONFIRMADA");return Map.of("mensaje","Recepción comprobada y guardada para esta configuración de correo.");
    }
    @PostMapping("/api/admin/instalacion/publicacion")
    public Map<String,String> publicacion(java.security.Principal p,HttpSession s)throws IOException{
        exigirLocal(s,p.getName());Properties cfg=config();String origin=cfg.getProperty("origenProxy","");if(origin.isBlank()&&!cfg.getProperty("dominio","").isBlank())origin="https://"+cfg.getProperty("dominio");
        if(origin.isBlank())return Map.of("mensaje","La imprenta está configurada para acceso local. No tiene publicación HTTPS.");
        if(!origin.matches("https://(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}"))throw error(HttpStatus.CONFLICT,"Revisá el dominio configurado.");
        try{
            var client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();
            var r=client.send(HttpRequest.newBuilder(URI.create(origin+"/health")).timeout(Duration.ofSeconds(12)).GET().build(),HttpResponse.BodyHandlers.discarding());
            if(r.statusCode()!=200)throw error(HttpStatus.CONFLICT,"La dirección pública no respondió correctamente. Revisá la publicación.");
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw error(HttpStatus.SERVICE_UNAVAILABLE,"La comprobación se interrumpió.");}catch(IOException e){throw error(HttpStatus.CONFLICT,"No se pudo comprobar HTTPS. Revisá dominio, certificado y conexión.");}
        return Map.of("mensaje","HTTPS responde desde esta PC con un certificado válido. Falta comprobar el acceso desde otra red.");
    }
}
