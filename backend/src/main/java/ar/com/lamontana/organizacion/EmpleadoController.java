//#region ENCABEZADO · EmpleadoController.java
/*
 * ========================================================================
 * ARCHIVO: EmpleadoController.java
 * ========================================================================
 * FUNCIÓN
 * Expone la administración de empleados y la consulta del contexto operativo y de sucursales
 * autorizadas para la persona autenticada.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] EmpleadoController(OrganizacionService organizacion)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] List<Empleado> listar()
 *   Entrada HTTP GET · ruta del método: /api/admin/empleados.
 * - [public] Map<String, UUID> crear(NuevoEmpleado input, Principal principal)
 *   Entrada HTTP POST · ruta del método: /api/admin/empleados.
 * - [public] Empleado actualizar(UUID codigo, EdicionEmpleado input, Principal principal)
 *   Entrada HTTP PUT · ruta del método: /api/admin/empleados/{codigo}.
 * - [public] OrganizacionService.Contexto contexto(Principal principal)
 *   Entrada HTTP GET · ruta del método: /api/operacion/contexto.
 * - [public] SucursalController.Sucursal sucursal(UUID codigo, Principal principal)
 *   Entrada HTTP GET · ruta del método: /api/operacion/sucursales/{codigo}.
 * - [public] NuevoEmpleado :: String toString()
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - EmpleadoController (clase).
 * - EmpleadoController.NuevoEmpleado (record).
 * - EmpleadoController.EdicionEmpleado (record).
 * - EmpleadoController.Empleado (record).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.organizacion;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
public class EmpleadoController {
    private final OrganizacionService organizacion;
    public EmpleadoController(OrganizacionService organizacion) { this.organizacion = organizacion; }

    @GetMapping("/api/admin/empleados")
    public List<Empleado> listar() { return organizacion.empleados(); }

    @PostMapping("/api/admin/empleados")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> crear(@Valid @RequestBody NuevoEmpleado input, Principal principal) {
        return Map.of("codigoPublico", organizacion.crearEmpleado(input, principal.getName()));
    }

    @PutMapping("/api/admin/empleados/{codigo}")
    public Empleado actualizar(@PathVariable UUID codigo, @Valid @RequestBody EdicionEmpleado input, Principal principal) {
        return organizacion.actualizarEmpleado(codigo, input, principal.getName());
    }

    @GetMapping("/api/admin/administradores")
    public List<Empleado> administradores(Principal principal) {
        return organizacion.administradores(principal.getName());
    }

    public record Version(@NotNull @PositiveOrZero Long version) {}
    public record ClaveLocal(@NotNull @PositiveOrZero Long version, @NotBlank @Size(min=12,max=128) String contrasena) {
        @Override public String toString() { return "ClaveLocal[privada]"; }
    }

    @PostMapping("/api/admin/empleados/{codigo}/eliminar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminar(@PathVariable UUID codigo,@RequestBody @Valid Version datos,Principal principal) {
        organizacion.eliminarCuenta(codigo,datos.version(),principal.getName());
    }

    @PostMapping("/api/admin/empleados/{codigo}/clave-local")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cambiarClave(@PathVariable UUID codigo,@RequestBody @Valid ClaveLocal datos,Principal principal) {
        organizacion.cambiarClaveLocal(codigo,datos,principal.getName());
    }

    @GetMapping("/api/operacion/contexto")
    public OrganizacionService.Contexto contexto(Principal principal) { return organizacion.contexto(principal.getName()); }

    @GetMapping("/api/operacion/sucursales/{codigo}")
    public SucursalController.Sucursal sucursal(@PathVariable UUID codigo, Principal principal) {
        return organizacion.sucursalAutorizada(principal.getName(), codigo);
    }

    public record NuevoEmpleado(
            @NotBlank @Size(max = 100) String nombre,
            @NotBlank @Size(max = 100) String apellido,
            @NotBlank @Email @Size(max = 254) String correo,
            @NotBlank @Size(min = 12, max = 128) String contrasena,
            @NotNull @Size(max = 100) List<@NotNull UUID> sucursales,
            @NotNull @Size(max = 20) List<@NotBlank String> permisos,
            Boolean repartidor,
            Boolean encargadoSucursal,
            @Pattern(regexp="EMPLEADO|ADMIN_ADMIN") String rol, Boolean correoLocal) {
        public NuevoEmpleado(String nombre,String apellido,String correo,String contrasena,List<UUID> sucursales,List<String> permisos,boolean repartidor){this(nombre,apellido,correo,contrasena,sucursales,permisos,repartidor,false,null,false);}
        @Override public String toString() { return "NuevoEmpleado[datos privados]"; }
    }
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties({"rol","correoLocal"})
    public record EdicionEmpleado(
            @NotBlank @Size(max = 100) String nombre,
            @NotBlank @Size(max = 100) String apellido,
            @NotBlank @Email @Size(max = 254) String correo,
            @NotBlank @Pattern(regexp = "ACTIVO|DESACTIVADO") String estado,
            @NotNull @PositiveOrZero Long version,
            @NotNull @Size(max = 100) List<@NotNull UUID> sucursales,
            @NotNull @Size(max = 20) List<@NotBlank String> permisos,
            Boolean repartidor,
            Boolean encargadoSucursal) {
        public EdicionEmpleado(String nombre,String apellido,String correo,String estado,Long version,List<UUID> sucursales,List<String> permisos,boolean repartidor){this(nombre,apellido,correo,estado,version,sucursales,permisos,repartidor,false);}
    }
    public record Empleado(UUID codigoPublico, String nombre, String apellido, String correo, String estado,
                           long version, List<UUID> sucursales, List<String> permisos, boolean repartidor,boolean encargadoSucursal,String rol,boolean correoLocal) {}
}
