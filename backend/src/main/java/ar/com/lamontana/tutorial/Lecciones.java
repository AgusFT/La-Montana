package ar.com.lamontana.tutorial;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Manifiestos del recorrido vigente y títulos históricos de la edición anterior. */
final class Lecciones {
    static final int VERSION = 3;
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

    private static final Map<String,List<String>> TITULOS_V2 = Map.of(
        "propietario", List.of("Orientarte en el Dashboard administrativo","Preparar sucursal para atención o retiro","Elegir papeles","Crear al menos un servicio base","Guardar tarifas y servicios","Guardar modelo operativo","Guardar pagos y reglas","Configurar las impresoras de cada sucursal","Completar horarios y entrega","Revisar y activar","Comprobar la primera cotización","Leer los pedidos del tablero","Asignar sucursal y permisos al personal","Preparar identidad, contacto y fotos","Vincular las fichas a sus precios","Comparar la portada pública y el borrador","Publicar y abrir la vidriera","Ver cómo cambia el precio de una ficha"),
        "cliente", List.of("Elegir un trabajo en la vidriera","Crear una cuenta de cliente o ingresar","Corregir una carga y revisar el PDF","Comparar copias y presupuesto","Guardar la cotización o crear el pedido","Encontrar mi cotización o mi pedido","Responder a una corrección"),
        "empleado", List.of("Mi rol, mis permisos y mi sucursal","Detectar y pedir una corrección de PDF","Revisar el archivo corregido","Comprobar el cobro y el saldo","Elegir el equipo e imprimir","Corregir un defecto de impresión","Entregar en la sucursal","Preparar el borrador de la vidriera","Comprobar el borrador en dos tamaños"));
    static List<String> titulosHistoricos(String recorrido, int version) {
        return (version == 1 ? TITULOS_V1 : TITULOS_V2).getOrDefault(recorrido,List.of());
    }
    static List<Paso> de(String recorrido) {
        var pasos = new ArrayList<Paso>();
        if (recorrido.equals("propietario")) pasos.addAll(PropietarioV2.pasos());
        else if (Set.of("cliente","empleado").contains(recorrido)) pasos.addAll(RolesV2.pasos(recorrido));
        pasos.addAll(Edicion3.pasos(recorrido));
        if (pasos.isEmpty()) throw invalido("Recorrido desconocido.");
        return List.copyOf(pasos);
    }

    static Map<String,String> aplicar(String recorrido, Paso paso, List<String> permisos, Map<String,String> anteriores,
                                      Map<String,String> cambios, boolean completar) {
        if (Edicion3.contiene(paso.nombre())) return Edicion3.aplicar(recorrido,paso,permisos,anteriores,cambios,completar);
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
