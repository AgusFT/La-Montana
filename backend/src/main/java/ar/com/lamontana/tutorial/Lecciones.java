package ar.com.lamontana.tutorial;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Manifiestos del recorrido vigente y títulos históricos de la edición anterior. */
final class Lecciones {
    static final int VERSION = 2;
    static final String SUCURSAL = "SUCURSAL_ACTIVA";
    private Lecciones() {}

    record Paso(String nombre, Map<String, Set<String>> opciones, String permiso) {
        Paso(String nombre, Map<String, Set<String>> opciones) { this(nombre, opciones, null); }
    }

    // La edición 1 guardaba un contador de pasos. Sus títulos y orden son parte de ese formato.
    static final Map<String,List<String>> TITULOS_V1 = Map.of(
            "cliente", List.of("Elegir en la vidriera", "Entrar con una cuenta", "Preparar el archivo",
                    "Calcular el presupuesto", "Decidir cómo seguir", "Seguir el trabajo"),
            "empleado", List.of("Leer la bandeja", "Revisar el archivo", "Revisar el cobro", "Preparar la impresión",
                    "Controlar la calidad", "Entregar el pedido", "Preparar la vidriera", "Revisar el borrador"),
            "propietario", List.of("Interpretar el tablero", "Revisar la configuración", "Revisar la portada",
                    "Preparar el catálogo", "Comparar las versiones", "Publicar la vidriera",
                    "Actualizar una tarifa", "Consultar el historial")
    );

    static List<Paso> de(String recorrido) {
        return recorrido.equals("propietario") ? PropietarioV2.pasos() : RolesV2.pasos(recorrido);
    }

    static Map<String,String> aplicar(String recorrido, Paso paso, List<String> permisos, Map<String,String> anteriores,
                                      Map<String,String> cambios, boolean completar) {
        for (var cambio : cambios.entrySet()) {
            var valores = paso.opciones().get(cambio.getKey());
            if (valores == null || !valores.contains(cambio.getValue()))
                throw invalido("Elegí uno de los ejemplos disponibles para este paso.");
        }

        var resultado = new HashMap<>(anteriores);
        resultado.putAll(cambios);
        if (paso.permiso() != null) {
            boolean habilitado = permisos.contains(paso.permiso()) && permisos.contains(SUCURSAL);
            String derivacion = "deriva-" + paso.nombre();
            if (!habilitado && !Set.of(paso.nombre(), derivacion).containsAll(cambios.keySet()))
                throw permisoCambiado();
            if (habilitado && cambios.containsKey(derivacion)) throw permisoCambiado();
            if (completar || cambios.containsKey(paso.nombre())) {
                var accion = resultado.get(paso.nombre());
                if (accion != null && !(habilitado ? "hecho" : "explicado").equals(accion)) throw permisoCambiado();
            }
        }

        if (recorrido.equals("propietario")) PropietarioV2.validar(paso, resultado, anteriores, completar);
        else RolesV2.validar(recorrido, paso, resultado, anteriores, completar);
        return Map.copyOf(resultado);
    }

    static ResponseStatusException invalido(String mensaje) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
    }

    private static ResponseStatusException permisoCambiado() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "Tus permisos cambiaron. Volvé a abrir el paso.");
    }
}
