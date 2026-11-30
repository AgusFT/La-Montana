package ar.com.lamontana.identidad;
import ar.com.lamontana.asistencia.ConexionYG;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;import jakarta.validation.constraints.*;import java.security.Principal;import java.util.Map;import org.springframework.web.bind.annotation.*;
@RestController
public class SoporteController {
    private final SoporteService soporte; private final ConexionYG yg;
    public SoporteController(SoporteService soporte,ConexionYG yg){this.soporte=soporte;this.yg=yg;}
    @GetMapping("/api/admin/soporte") public Map<String,Object> estado(Principal actor){return soporte.estado(actor.getName());}
    @PostMapping("/api/admin/soporte") public Map<String,String> configurar(Principal actor,@Valid @RequestBody Alta v){soporte.configurar(actor.getName(),v.contrasenaActual(),v.contrasena());return Map.of("mensaje","Contraseña técnica guardada. Podés autorizar una intervención desde Asistencia.");}
    @PostMapping("/api/admin/soporte/autorizar") public Map<String,String> autorizar(Principal actor,@Valid @RequestBody Autorizacion v){
        if(v.ticketId()!=null){soporte.exigirPropietario(actor.getName());yg.comprobarTicket(v.ticketId());}
        soporte.autorizar(actor.getName(),v.contrasena(),v.motivo(),v.horas(),v.ticketId());return Map.of("mensaje","Soporte autorizado por el plazo indicado. Podés revocarlo en cualquier momento.");}
    @PostMapping("/api/admin/soporte/revocar") public Map<String,String> revocar(Principal actor,@Valid @RequestBody Revocacion v){soporte.revocar(actor.getName(),v.contrasena());return Map.of("mensaje","Acceso de soporte revocado y sesiones invalidadas.");}
    public record Autorizacion(@NotBlank @Size(max=128) String contrasena,@NotBlank @Size(max=2000) String motivo,@Min(1) @Max(24) int horas,@Pattern(regexp="[A-Za-z0-9_-]{1,100}") String ticketId){@Override public String toString(){return "Autorizacion[privada]";}}
    @PostMapping("/api/admin/soporte/rotar") public Map<String,String> rotar(Principal actor,@Valid @RequestBody Rotacion v){
        soporte.rotar(actor.getName(),v.contrasenaActual(),v.contrasena());
        return Map.of("mensaje","Contraseña de soporte actualizada y accesos anteriores revocados.");
    }
    public record Rotacion(@NotBlank @Size(max=128) String contrasenaActual,@NotBlank @Size(min=12,max=128) String contrasena){@Override public String toString(){return "Rotacion[privada]";}}
    public record Revocacion(@NotBlank @Size(max=128) String contrasena){@Override public String toString(){return "Revocacion[privada]";}}
    public record Alta(@NotBlank @Size(max=128) String contrasenaActual, @NotBlank @Size(min=12,max=128) String contrasena) {
        @JsonAnySetter
        public void rechazarCampo(String campo, Object valor) { throw new IllegalArgumentException("Campo de asistencia desconocido."); }
        @Override public String toString() { return "AltaSoporte[privada]"; }
    }
}
