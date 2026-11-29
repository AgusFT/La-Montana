package ar.com.lamontana.tutorial;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ar.com.lamontana.tutorial.Lecciones.Paso;

/** Decisiones de los ejercicios. Sólo se guardan identificadores de ejemplos. */
final class RolesV2 {
    private RolesV2() {}

    private static final Set<String> SI_NO = Set.of("si", "no");
    private static final Set<String> BANDEJAS = Set.of("preparacion", "pedido");
    private static final List<Paso> CLIENTE = List.of(
        new Paso("vidriera", Map.of("ficha", Set.of("impresiones", "folletos"))),
        new Paso("acceso", Map.of("acceso", Set.of("registro", "ingreso"), "correoPractica", Set.of("taller", "mara"),
                "clavePractica", SI_NO, "alta", Set.of("creada"),
                "nombreMara", Set.of("0", "1", "2", "3", "4"), "apellidoPaz", Set.of("0", "1", "2", "3"))),
        new Paso("archivo", Map.of("rechazo", Set.of("editable"), "archivo", Set.of("pdf-practica"), "lectura", Set.of("revisado"))),
        new Paso("presupuesto", Map.of("copias", Set.of("1", "2", "3", "5"), "caras", Set.of("simple", "doble"))),
        new Paso("pedido", Map.of("salida", Set.of("confirmar", "guardar"), "entrega", Set.of("sucursal", "domicilio"),
                "pago", Set.of("efectivo", "transferencia"), "franja", Set.of("manana", "tarde"), "acepta", SI_NO)),
        new Paso("seguimiento", Map.of("bandejaCliente", BANDEJAS, "revisionCliente", BANDEJAS)),
        new Paso("correccion-cliente", Map.of("reemplazo", Set.of("original", "margen"), "revisoCorreccion", SI_NO,
                "respuestaCliente", Set.of("enviada")))
    );

    private static Paso operativo(String id, String permiso, Map<String,Set<String>> opciones) {
        var campos = new HashMap<>(opciones);
        campos.put(id, Set.of("hecho", "explicado"));
        campos.put("deriva-" + id, Set.of("responsable", "otro"));
        return new Paso(id, Map.copyOf(campos), permiso);
    }

    private static final List<Paso> EMPLEADO = List.of(
        operativo("sucursal", Lecciones.SUCURSAL, Map.of("sede", Set.of("centro", "sur"), "pedidoBandeja", Set.of("024", "025"))),
        operativo("archivo", "GESTIONAR_PEDIDOS", Map.of("adjunto", Set.of("afiche", "orden"),
                "mensaje", Set.of("margen", "interno"), "motivo", Set.of("preimpresion", "entrega"))),
        operativo("respuesta", "GESTIONAR_PEDIDOS", Map.of("versionPdf", Set.of("corregido", "original"), "decisionPdf", Set.of("aprobar", "retener"))),
        operativo("cobro", "REGISTRAR_COBRO", Map.of("importeCobro", Set.of("9", "21", "30"), "medioCobro", Set.of("efectivo", "transferencia"))),
        operativo("produccion", "GESTIONAR_PRODUCCION", Map.of("equipo", Set.of("a4", "etiquetas"), "tirada", Set.of("tres", "una"))),
        operativo("calidad", "CONTROLAR_CALIDAD", Map.of("accionCalidad", Set.of("reimpresion", "aprobar", "cliente"),
                "incidencia", Set.of("registrada"), "controlNuevo", Set.of("conforme", "antes"))),
        operativo("entrega", "GESTIONAR_ENTREGAS", Map.of("retiro", Set.of("centro", "sur"), "autorizacion", Set.of("validada", "soloNombre"))),
        new Paso("edicion", Map.of("portada", Set.of("taller", "papel"), "foto", Set.of("impresos", "papel"),
                "descripcion", Set.of("simple", "rapida"), "alternativo", Set.of("muestras", "papeles"), "referencia", Set.of("a4", "ninguna"))),
        new Paso("vista", Map.of("vista", Set.of("ambas")))
    );

    static List<Paso> pasos(String recorrido) {
        return switch (recorrido) {
            case "cliente" -> CLIENTE;
            case "empleado" -> EMPLEADO;
            default -> throw Lecciones.invalido("Recorrido desconocido.");
        };
    }

    static void validar(String recorrido, Paso paso, Map<String,String> opciones, Map<String,String> anteriores, boolean completar) {
        if (recorrido.equals("cliente")) {
            validarCliente(paso, opciones, completar);
        } else {
            validarEmpleado(paso, opciones, completar);
        }
    }

    private static void validarCliente(Paso paso, Map<String,String> datos, boolean completar) {
        var id = paso.nombre();
        if (id.equals("acceso") && datos.containsKey("alta"))
            exigir("4".equals(datos.get("nombreMara")) && "3".equals(datos.get("apellidoPaz")));
        if (id.equals("archivo") && datos.containsKey("archivo")) exigir("editable".equals(datos.get("rechazo")));
        if (id.equals("correccion-cliente") && datos.containsKey("respuestaCliente"))
            exigir("margen".equals(datos.get("reemplazo")) && "si".equals(datos.get("revisoCorreccion")));
        if (!completar) return;
        switch (id) {
            case "vidriera", "archivo", "presupuesto" -> {
                exigir(datos.keySet().containsAll(paso.opciones().keySet()));
                if (id.equals("presupuesto")) exigir(!"1".equals(datos.get("copias")));
            }
            case "acceso" -> exigir("mara".equals(datos.get("correoPractica")) && "si".equals(datos.get("clavePractica"))
                    && ("ingreso".equals(datos.get("acceso")) || ("registro".equals(datos.get("acceso")) && "creada".equals(datos.get("alta")))));
            case "pedido" -> exigir("guardar".equals(datos.get("salida")) || ("confirmar".equals(datos.get("salida"))
                    && datos.keySet().containsAll(paso.opciones().keySet()) && "si".equals(datos.get("acepta"))));
            case "seguimiento" -> {
                String destino = "guardar".equals(datos.get("salida")) ? "preparacion" : "pedido";
                exigir(destino.equals(datos.get("revisionCliente")) && destino.equals(datos.get("bandejaCliente")));
            }
            case "correccion-cliente" -> exigir("enviada".equals(datos.get("respuestaCliente")));
            default -> throw Lecciones.invalido("Capítulo de cliente desconocido.");
        }
    }

    private static final Map<String,Map<String,String>> RESULTADO = Map.of(
        "sucursal", Map.of("sede", "centro", "pedidoBandeja", "024"),
        "archivo", Map.of("adjunto", "afiche", "mensaje", "margen", "motivo", "preimpresion"),
        "respuesta", Map.of("versionPdf", "corregido", "decisionPdf", "aprobar"),
        "cobro", Map.of("importeCobro", "21", "medioCobro", "efectivo"),
        "produccion", Map.of("equipo", "a4", "tirada", "tres"),
        "calidad", Map.of("accionCalidad", "reimpresion", "incidencia", "registrada", "controlNuevo", "conforme"),
        "entrega", Map.of("retiro", "centro", "autorizacion", "validada")
    );

    private static void validarEmpleado(Paso paso, Map<String,String> datos, boolean completar) {
        var id = paso.nombre();
        if (paso.permiso() == null) {
            if (completar) exigir(datos.keySet().containsAll(paso.opciones().keySet()));
            return;
        }
        if (id.equals("calidad") && datos.containsKey("incidencia")) exigir("reimpresion".equals(datos.get("accionCalidad")));
        if (id.equals("calidad") && datos.containsKey("controlNuevo")) exigir(datos.containsKey("incidencia"));
        var accion = datos.get(id);
        if (completar || accion != null) {
            if ("explicado".equals(accion)) exigir("responsable".equals(datos.get("deriva-" + id)));
            else exigir("hecho".equals(accion) && datos.entrySet().containsAll(RESULTADO.get(id).entrySet()));
        }
    }

    private static void exigir(boolean condicion) {
        if (!condicion) throw Lecciones.invalido("Revisá las indicaciones y completá el ejercicio antes de continuar.");
    }
}
