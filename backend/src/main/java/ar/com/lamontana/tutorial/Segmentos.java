package ar.com.lamontana.tutorial;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Claves públicas del manual. El cursor sólo identifica una parte de su capítulo;
 * nunca sustituye las validaciones de los ejercicios ni contiene texto libre. */
final class Segmentos {
    private Segmentos() {}

    private static final Map<String,Set<String>> PROPIETARIO = Map.ofEntries(
            Map.entry("inicio", Set.of("ubicacion","configuracion-local","correo","correo-prueba","red","impresoras-windows","recuperacion","contadores","estados","sucursal")),
            Map.entry("sucursal", Set.of("identificacion","direccion","horarios","matriz")),
            Map.entry("papeles", Set.of("papel-activo")),
            Map.entry("servicios", Set.of("servicio-creado")),
            Map.entry("precios", Set.of("variante","importes","precio-vigente")),
            Map.entry("modelo", Set.of("modelo-abierto","modelo-guardado")),
            Map.entry("pagos", Set.of("medio","sena")),
            Map.entry("recursos", Set.of("equipo","asignacion")),
            Map.entry("entrega", Set.of("matriz-lista","retiro","cupo")),
            Map.entry("activacion", Set.of("conflicto-ubicado","conflicto-resuelto","version-activa")),
            Map.entry("cotizacion", Set.of("documento","coti-papel","coti-retiro")),
            Map.entry("tablero", Set.of("con-pedido","vacia","contador-entrega","pedido-encontrado","tablero-leido")),
            Map.entry("empleados", Set.of("personal-listo")),
            Map.entry("identidad", Set.of("nombre-contacto","fotos")),
            Map.entry("catalogo", Set.of("referencia","fichas")),
            Map.entry("revision", Set.of("portada","borrador","web-comparada")),
            Map.entry("publicacion", Set.of("web-publicada","web-visitada","portada","catalogo")),
            Map.entry("tarifa", Set.of("portada","catalogo","precio-nuevo","precio-visible","precio-retirado")));

    private static final Map<String,Set<String>> CLIENTE = Map.of(
            "vidriera", Set.of("imprenta","precios","catalogo"),
            "acceso", Set.of("categoria","identidad","registro","confirmacion","ingreso"),
            "archivo", Set.of("destino","editable","rechazo","cargar","carilla","revisar"),
            "presupuesto", Set.of("variante","copias","importe","presupuesto"),
            "pedido", Set.of("trabajo","precio","sena","saldo","franja","decision"),
            "seguimiento", Set.of("definicion","bandeja","trabajo","etapas","comprobar"),
            "correccion-cliente", Set.of("pedido","mensaje","archivo","carilla","condiciones","responder","resultado"));

    static boolean admite(String rol, Lecciones.Paso paso, List<String> permisos, String segmento) {
        if (segmento == null) return false;
        if (Edicion3.contiene(paso.nombre())) return Edicion3.segmento(rol,paso,permisos,segmento);
        String capitulo = paso.nombre();
        return switch (rol) {
            case "propietario" -> PROPIETARIO.get(capitulo).contains(segmento)
                    || !capitulo.equals("inicio") && (segmento.equals("ubicacion") || segmento.equals("resultado"));
            case "cliente" -> CLIENTE.get(capitulo).contains(segmento);
            case "empleado" -> admiteEmpleado(paso,permisos,segmento);
            default -> false;
        };
    }

    private static boolean admiteEmpleado(Lecciones.Paso paso, List<String> permisos, String segmento) {
        String capitulo = paso.nombre();
        if (capitulo.equals("edicion"))
            return Set.of("borrador","fotos","ficha","referencia","guardar").contains(segmento);
        if (capitulo.equals("vista"))
            return Set.of("borrador","portada","catalogo","tamano","portada-movil","catalogo-movil","entregar").contains(segmento);
        boolean operativo = permisos.contains(Lecciones.SUCURSAL) && permisos.contains(paso.permiso());
        return switch (segmento) {
            case "rol","alcance","administracion","consulta-admin" -> capitulo.equals("sucursal");
            case "contexto","dato-1","dato-2" -> true;
            case "dato-3" -> capitulo.equals("cobro") || capitulo.equals("entrega");
            case "derivacion" -> !operativo;
            case "operacion","resultado" -> operativo;
            case "pdf" -> operativo && (capitulo.equals("archivo") || capitulo.equals("respuesta"));
            case "seleccionar-archivo" -> operativo && capitulo.equals("respuesta");
            case "incidencia","inspeccion" -> operativo && capitulo.equals("calidad");
            default -> false;
        };
    }
}
