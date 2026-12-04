//#region ENCABEZADO · SucursalController.java
/*
 * ========================================================================
 * ARCHIVO: SucursalController.java
 * ========================================================================
 * FUNCIÓN
 * Expone el listado, alta, edición y baja lógica de sucursales y el catálogo de ubicaciones
 * disponible para resolver la zona horaria argentina.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] SucursalController(OrganizacionService organizacion)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] List<Sucursal> listar()
 *   Entrada HTTP GET · ruta del método: /api/admin/sucursales.
 * - [public] List<Ubicacion> ubicaciones()
 *   Entrada HTTP GET · ruta del método: /api/admin/sucursales/ubicaciones.
 * - [public] Map<String, UUID> crear(NuevaSucursal input, Principal principal)
 *   Entrada HTTP POST · ruta del método: /api/admin/sucursales.
 * - [public] Sucursal actualizar(UUID codigo, EdicionSucursal input, Principal principal)
 *   Entrada HTTP PUT · ruta del método: /api/admin/sucursales/{codigo}.
 * - [public] void eliminar(UUID codigo, EliminacionSucursal input, Principal principal)
 *   Entrada HTTP POST · ruta del método: /api/admin/sucursales/{codigo}/eliminar; eliminación definitiva tras revisar los vínculos.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - SucursalController (clase).
 * - SucursalController.Ubicacion (record).
 * - SucursalController.NuevaSucursal (record).
 * - SucursalController.EdicionSucursal (record).
 * - SucursalController.EliminacionSucursal (record).
 * - SucursalController.Sucursal (record).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.organizacion;

import jakarta.validation.Valid;
import ar.com.lamontana.organizacion.HorarioAtencion.Dia;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
public class SucursalController {
    private final OrganizacionService organizacion;
    public SucursalController(OrganizacionService organizacion) { this.organizacion = organizacion; }

    @GetMapping("/api/admin/sucursales")
    public List<Sucursal> listar() { return organizacion.sucursales(); }

    @GetMapping("/api/admin/sucursales/ubicaciones")
    public List<Ubicacion> ubicaciones() {
        return UbicacionSucursal.PROVINCIAS.stream().map(p -> new Ubicacion(p.nombre(), p.zonaHoraria(), UbicacionSucursal.desfase(p.zonaHoraria()), p.alias())).toList();
    }
    public record Ubicacion(String provincia, String zonaHoraria, String desfase, List<String> alias) {}

    @PostMapping("/api/admin/sucursales")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> crear(@Valid @RequestBody NuevaSucursal input, Principal principal) {
        return Map.of("codigoPublico", organizacion.crearSucursal(input, principal.getName()));
    }

    @PutMapping("/api/admin/sucursales/{codigo}")
    public Sucursal actualizar(@PathVariable UUID codigo, @Valid @RequestBody EdicionSucursal input, Principal principal) {
        return organizacion.actualizarSucursal(codigo, input, principal.getName());
    }

    @GetMapping("/api/admin/sucursales/{codigo}/eliminar")
    public OrganizacionService.Impacto impacto(@PathVariable UUID codigo,Principal principal) {
        return organizacion.impactoBaja(codigo,principal.getName());
    }

    @PostMapping("/api/admin/sucursales/{codigo}/eliminar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminar(@PathVariable UUID codigo, @Valid @RequestBody EliminacionSucursal input, Principal principal) {
        organizacion.eliminarSucursal(codigo, input.version(), input.huella(), principal.getName());
    }

    public record EliminacionSucursal(@NotNull @PositiveOrZero Long version,@NotBlank @Size(max=64) String huella) {}

    public record NuevaSucursal(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,40}") String codigo,
            @NotBlank @Size(max = 140) String nombre,
            @NotBlank @Size(max = 160) String calle,
            @NotBlank @Size(max = 20) String numero,
            @NotBlank @Size(max = 120) String localidad,
            @NotBlank @Size(max = 120) String provincia,
            @NotBlank @Size(max = 12) String codigoPostal,
            @Email @Size(max = 254) String correo,
            @Size(max = 40) String telefono,
            @Size(max = 64) String zonaHoraria,
            @Size(min = 7, max = 7) List<@NotNull @Valid Dia> horarioAtencion,
            Boolean propuestaMatriz) {
        public NuevaSucursal(String codigo,String nombre,String calle,String numero,String localidad,String provincia,String codigoPostal,String correo,String telefono,String zonaHoraria,List<Dia> horarioAtencion){this(codigo,nombre,calle,numero,localidad,provincia,codigoPostal,correo,telefono,zonaHoraria,horarioAtencion,null);}
    }
    public record EdicionSucursal(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,40}") String codigo,
            @NotBlank @Size(max = 140) String nombre,
            @NotBlank @Size(max = 160) String calle,
            @NotBlank @Size(max = 20) String numero,
            @NotBlank @Size(max = 120) String localidad,
            @NotBlank @Size(max = 120) String provincia,
            @NotBlank @Size(max = 12) String codigoPostal,
            @Email @Size(max = 254) String correo,
            @Size(max = 40) String telefono,
            @Size(max = 64) String zonaHoraria,
            @NotBlank @Pattern(regexp = "ACTIVA|DESACTIVADA") String estado,
            @NotNull @PositiveOrZero Long version,
            @Size(max = 7) List<@NotNull @Valid Dia> horarioAtencion,
            Boolean propuestaMatriz) {
        public EdicionSucursal(String codigo,String nombre,String calle,String numero,String localidad,String provincia,String codigoPostal,String correo,String telefono,String zonaHoraria,String estado,Long version,List<Dia> horarioAtencion){this(codigo,nombre,calle,numero,localidad,provincia,codigoPostal,correo,telefono,zonaHoraria,estado,version,horarioAtencion,null);}
    }
    public record Sucursal(UUID codigoPublico, String codigo, String nombre, String calle, String numero,
                           String localidad, String provincia, String codigoPostal, String correo,
                           String telefono, String zonaHoraria, String estado, long version, List<HorarioAtencion.Dia> horarioAtencion,
                           boolean propuestaMatriz, boolean casaMatrizVigente,String encargado,String accesoEncargado,boolean pausada) {
        public Sucursal(UUID codigoPublico,String codigo,String nombre,String calle,String numero,String localidad,String provincia,String codigoPostal,String correo,String telefono,String zonaHoraria,String estado,long version,List<Dia> horarioAtencion,boolean propuestaMatriz,boolean casaMatrizVigente,String encargado,String accesoEncargado){this(codigoPublico,codigo,nombre,calle,numero,localidad,provincia,codigoPostal,correo,telefono,zonaHoraria,estado,version,horarioAtencion,propuestaMatriz,casaMatrizVigente,encargado,accesoEncargado,false);}
        public Sucursal(UUID codigoPublico,String codigo,String nombre,String calle,String numero,String localidad,String provincia,String codigoPostal,String correo,String telefono,String zonaHoraria,String estado,long version,List<Dia> horarioAtencion){this(codigoPublico,codigo,nombre,calle,numero,localidad,provincia,codigoPostal,correo,telefono,zonaHoraria,estado,version,horarioAtencion,false,false,null,null);}
        public Sucursal(UUID codigoPublico,String codigo,String nombre,String calle,String numero,String localidad,String provincia,String codigoPostal,String correo,String telefono,String zonaHoraria,String estado,long version,List<Dia> horarioAtencion,boolean propuestaMatriz,boolean casaMatrizVigente){this(codigoPublico,codigo,nombre,calle,numero,localidad,provincia,codigoPostal,correo,telefono,zonaHoraria,estado,version,horarioAtencion,propuestaMatriz,casaMatrizVigente,null,null);}
    }
}
