package ar.com.lamontana.tutorial;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Lista cerrada de decisiones ficticias. Ningún paso acepta datos libres de la imprenta. */
final class Lecciones {
    static final int VERSION = 1;
    static final String SUCURSAL = "SUCURSAL_ACTIVA";
    private Lecciones() {}

    record Paso(String nombre, Map<String, Set<String>> opciones, String permiso) {
        Paso(String nombre, Map<String, Set<String>> opciones) { this(nombre, opciones, null); }
    }

    private static Paso accionEmpleado(String nombre, String permiso) {
        return new Paso(nombre, Map.of(nombre, Set.of("hecho","explicado")), permiso);
    }

    private static final Map<String,List<Paso>> RECORRIDOS = Map.of(
        "cliente", List.of(
            new Paso("vidriera", Map.of("ficha", Set.of("impresiones","folletos"))),
            new Paso("acceso", Map.of("acceso", Set.of("registro","ingreso"))),
            new Paso("archivo", Map.of("archivo", Set.of("pdf-practica"), "lectura", Set.of("revisado"))),
            new Paso("presupuesto", Map.of("copias", Set.of("1","2","3","5"), "caras", Set.of("simple","doble"))),
            new Paso("pedido", Map.of("salida", Set.of("guardar","confirmar"), "entrega", Set.of("sucursal","domicilio"),
                    "pago", Set.of("efectivo","transferencia"))),
            new Paso("seguimiento", Map.of("revisionCliente", Set.of("preparacion","pedido")))),
        "empleado", List.of(
            accionEmpleado("sucursal", SUCURSAL), accionEmpleado("archivo", "GESTIONAR_PEDIDOS"),
            accionEmpleado("cobro", "REGISTRAR_COBRO"), accionEmpleado("produccion", "GESTIONAR_PRODUCCION"),
            accionEmpleado("calidad", "CONTROLAR_CALIDAD"), accionEmpleado("entrega", "GESTIONAR_ENTREGAS"),
            new Paso("edicion", Map.of("portada", Set.of("taller","papel"), "foto", Set.of("impresos","papel"),
                    "descripcion", Set.of("simple","rapida"), "alternativo", Set.of("muestras","papeles"),
                    "referencia", Set.of("a4","ninguna"))),
            new Paso("vista", Map.of("vista", Set.of("ambas")))),
        "propietario", List.of(
            new Paso("tablero", Map.of("tablero", Set.of("revisado"))),
            new Paso("configuracion", Map.of("horario", Set.of("manana","tarde"))),
            new Paso("identidad", Map.of("contacto", Set.of("con","sin"), "portada", Set.of("taller","papel"))),
            new Paso("catalogo", Map.of("orden", Set.of("impresion","folletos"), "ficha", Set.of("visible","retirada"))),
            new Paso("revision", Map.of("revision", Set.of("comparada"))),
            new Paso("publicacion", Map.of("publicacion", Set.of("publicada"))),
            new Paso("tarifa", Map.of("valor", Set.of("12","ausente"))),
            new Paso("historial", Map.of("historial", Set.of("revisado"))))
    );

    static List<Paso> de(String recorrido) { return RECORRIDOS.get(recorrido); }

    static Map<String,String> aplicar(Paso paso, List<String> permisos, Map<String,String> anteriores,
                                      Map<String,String> cambios, boolean completar) {
        for (var cambio : cambios.entrySet()) {
            var valores = paso.opciones().get(cambio.getKey());
            if (valores == null || cambio.getValue() == null || !valores.contains(cambio.getValue()))
                throw invalido("Elegí uno de los ejemplos disponibles para este paso.");
        }
        var resultado = new HashMap<>(anteriores);
        resultado.putAll(cambios);

        // Una revocación impide ejecutar la acción. Siempre se puede pausar y retomar en modo lectura.
        if (paso.permiso() != null && (completar || cambios.containsKey(paso.nombre())) && resultado.containsKey(paso.nombre())) {
            String autorizado = permisos.contains(paso.permiso()) ? "hecho" : "explicado";
            if (!autorizado.equals(resultado.get(paso.nombre())))
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tus permisos cambiaron. Volvé a abrir el paso.");
        }
        if (paso.nombre().equals("seguimiento") && resultado.containsKey("revisionCliente")) {
            String destino = "guardar".equals(resultado.get("salida")) ? "preparacion" : "pedido";
            if (!destino.equals(resultado.get("revisionCliente"))) throw invalido("Revisá el resultado de tu preparación.");
        }
        if (paso.nombre().equals("tarifa") && "ausente".equals(resultado.get("valor"))
                && !anteriores.containsKey("valor")) throw invalido("Aplicá primero la tarifa de $12.");
        if (completar) {
            var requeridas = paso.opciones().keySet();
            if (paso.nombre().equals("pedido") && "guardar".equals(resultado.get("salida"))) requeridas = Set.of("salida");
            if (!resultado.keySet().containsAll(requeridas)) throw invalido("Completá la práctica antes de continuar.");
            if (paso.nombre().equals("tarifa") && !"ausente".equals(resultado.get("valor")))
                throw invalido("Comprobá también qué muestra la ficha cuando falta una tarifa.");
        }
        return Map.copyOf(resultado);
    }

    static ResponseStatusException invalido(String mensaje) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
    }
}
