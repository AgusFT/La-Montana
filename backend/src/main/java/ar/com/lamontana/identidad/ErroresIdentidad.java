//#region ENCABEZADO · ErroresIdentidad.java
/*
 * ========================================================================
 * ARCHIVO: ErroresIdentidad.java
 * ========================================================================
 * FUNCIÓN
 * Traduce errores de formato, validación, conflicto, correo y estado HTTP en respuestas JSON
 * controladas para los clientes de la API.
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [paquete] ResponseEntity<Map<String, String>>
 *   formato(org.springframework.http.converter.HttpMessageNotReadableException ex)
 *   Convierte la excepción indicada en una respuesta HTTP controlada.
 * - [paquete] ResponseEntity<Map<String, String>>
 *   conflicto(org.springframework.dao.DataIntegrityViolationException ex)
 *   Convierte la excepción indicada en una respuesta HTTP controlada.
 * - [paquete] ResponseEntity<Map<String, String>> correo(CorreoService.CorreoNoDisponible ex)
 *   Convierte la excepción indicada en una respuesta HTTP controlada.
 * - [paquete] ResponseEntity<Map<String, String>> estado(ResponseStatusException ex)
 *   Convierte la excepción indicada en una respuesta HTTP controlada.
 * - [paquete] ResponseEntity<Map<String, String>> validacion(MethodArgumentNotValidException ex)
 *   Convierte la excepción indicada en una respuesta HTTP controlada.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - ErroresIdentidad (clase).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.identidad;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ErroresIdentidad {
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String,String>> formato(org.springframework.http.converter.HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(Map.of("mensaje", "Revisá el formato y los valores de los datos enviados."));
    }
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> conflicto(org.springframework.dao.DataIntegrityViolationException ex) {
        return ResponseEntity.status(409).body(Map.of("mensaje", "Los datos entran en conflicto con un registro existente. Revisá el correo o el código."));
    }
    @ExceptionHandler(CorreoService.CorreoNoDisponible.class)
    ResponseEntity<Map<String,String>> correo(CorreoService.CorreoNoDisponible ex,jakarta.servlet.http.HttpServletRequest request) {
        boolean admin=request.isUserInRole("ADMIN_ADMIN") || request.getServletPath().startsWith("/api/instalador/");
        String ayuda=admin ? (ex.sinConfigurar
            ? "Abrí Mantenimiento → Configurar red y correo. Guardá el servidor, remitente y credenciales. Después elegí Comprobar publicación y correo."
            : "Revisá servidor, puerto, cifrado y credenciales en Mantenimiento → Configurar red y correo y comprobá el envío.")
            : "Contactá a la imprenta para que revise el correo.";
        return ResponseEntity.status(503).body(Map.of("codigo",ex.sinConfigurar ? "SMTP_SIN_CONFIGURAR" : "SMTP_ENVIO_FALLIDO", "mensaje",ex.getMessage()+" "+ayuda));
    }
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> estado(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("mensaje", ex.getReason() == null ? "No se pudo completar la operación." : ex.getReason()));
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> validacion(MethodArgumentNotValidException ex) {
        String campos = ex.getBindingResult().getFieldErrors().stream().map(error -> error.getField()).distinct().sorted().collect(java.util.stream.Collectors.joining(", "));
        return ResponseEntity.badRequest().body(Map.of("mensaje", "Revisá los campos: " + campos + "."));
    }
}
