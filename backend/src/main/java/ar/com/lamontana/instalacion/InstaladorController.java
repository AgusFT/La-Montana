package ar.com.lamontana.instalacion;

import ar.com.lamontana.identidad.*;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** API de aprovisionamiento local; el proxy público no publica estas rutas. Token de 256 bits, sin cookie. */
@RestController
@RequestMapping("/api/instalador")
public class InstaladorController {
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;private final IdentidadService identidad;private final CorreoService correo;private final String token;
    public InstaladorController(org.springframework.jdbc.core.JdbcTemplate jdbc,IdentidadService identidad,CorreoService correo,@Value("${lamontana.instalacion.token}") String token){this.jdbc=jdbc;this.identidad=identidad;this.correo=correo;this.token=token;}
    private void autenticar(String recibido){if(token.length()<32||!MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),recibido.getBytes(StandardCharsets.UTF_8)))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Token de instalación no válido.");}
    @GetMapping("/estado")
    public Map<String,Boolean> estado(@RequestHeader("X-LaMontana-Instalacion") String recibido) {
        autenticar(recibido);
        return jdbc.queryForObject("""
                SELECT i.completada_en IS NOT NULL AND p.es_administrador_propietario AS propietario,
                       EXISTS(SELECT 1 FROM lamontana.usuario WHERE es_soporte AND correo=?) AS soporte
                FROM lamontana.inicializacion_sistema i
                LEFT JOIN lamontana.usuario p ON p.id_usuario=i.id_usuario_propietario
                WHERE i.unica
                """, (rs, row) -> {
                    boolean soporteExiste = rs.getBoolean("soporte");
                    return Map.of("cuentasCompletas", rs.getBoolean("propietario") && soporteExiste, "soporteExiste", soporteExiste);
                }, SoporteService.CORREO_CANONICO);
    }
    @PostMapping("/cuentas")
    public Map<String,String> cuentas(@RequestHeader("X-LaMontana-Instalacion") String recibido,@Valid @RequestBody Cuentas v){
        autenticar(recibido);
        var propietario = v.propietario();
        identidad.crearPropietario(new IdentidadController.AltaPropietario(token, propietario.nombre(), propietario.apellido(), propietario.correo(), propietario.contrasena()));
        return Map.of("mensaje","Propietario creado. La identidad de soporte quedó reservada. Podés definir su acceso desde la aplicación.");
    }
    @PostMapping("/correo")
    public Map<String,String> probarCorreo(@RequestHeader("X-LaMontana-Instalacion") String recibido,@Valid @RequestBody PruebaCorreo v){
        autenticar(recibido);
        if (v.codigo() == null) {
            correo.enviarAviso(v.destino(), "Prueba de envío", "La imprenta envió este mensaje desde Mantenimiento para probar el proveedor de correo configurado.");
        } else {
            // Versiones anteriores del asistente todavía esperan este código.
            correo.enviarCodigo(v.destino(), "Comprobación SMTP del instalador", v.codigo());
        }
        return Map.of("mensaje", "El proveedor aceptó el mensaje de prueba para su envío.");
    }
    public record Cuenta(@NotBlank @Size(max=100) String nombre,@NotBlank @Size(max=100) String apellido,@NotBlank @Email @Size(max=254) String correo,@NotBlank @Size(min=12,max=128) String contrasena){@Override public String toString(){return "Cuenta[privada]";}}
    public record Cuentas(@NotNull @Valid Cuenta propietario) {
        @JsonAnySetter
        public void rechazarCampo(String campo, Object valor) { throw new IllegalArgumentException("Campo de instalación desconocido."); }
        @Override public String toString() { return "Cuentas[privadas]"; }
    }
    public record PruebaCorreo(@NotBlank @Email @Size(max=254) String destino,@Pattern(regexp="[A-Z0-9]{10,32}") String codigo){}
}
