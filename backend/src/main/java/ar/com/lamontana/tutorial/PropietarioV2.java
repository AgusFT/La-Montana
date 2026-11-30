package ar.com.lamontana.tutorial;

import java.util.*;

/** Reglas de la práctica personal. Sólo se conservan ejemplos del manual, incluidos
 * sus prefijos mientras la persona escribe un campo ficticio. */
final class PropietarioV2 {
    private PropietarioV2() {}

    private record Campo(String clave, Set<String> opciones, Set<String> correctos) {}
    private record Grupo(String guardado, List<Campo> campos) {}
    private record Capitulo(Lecciones.Paso paso, List<Grupo> grupos) {}

    private static Campo texto(String clave, String ejemplo) {
        var prefijos = new HashSet<String>();
        for (int i = 0; i <= ejemplo.length(); i++) prefijos.add(ejemplo.substring(0, i));
        return new Campo(clave, Set.copyOf(prefijos), Set.of(ejemplo));
    }
    private static Campo elegir(String clave, String correcto, String... alternativas) {
        var opciones = new HashSet<>(List.of(alternativas));
        opciones.add(correcto);
        opciones.add("");
        return new Campo(clave, Set.copyOf(opciones), Set.of(correcto));
    }
    private static Campo libre(String clave, String primero, String segundo) {
        return new Campo(clave, Set.of("", primero, segundo), Set.of(primero, segundo));
    }
    private static Campo marca(String clave) {
        return new Campo(clave, Set.of("", "si"), Set.of("si"));
    }
    private static Grupo grupo(String guardado, Campo... campos) {
        return new Grupo(guardado, List.of(campos));
    }
    private static Capitulo capitulo(String id, Grupo... grupos) {
        var opciones = new LinkedHashMap<String,Set<String>>();
        for (var grupo : grupos) {
            opciones.put(grupo.guardado(), Set.of("si"));
            for (var campo : grupo.campos()) opciones.put(campo.clave(), campo.opciones());
        }
        return new Capitulo(new Lecciones.Paso(id, Map.copyOf(opciones)), List.of(grupos));
    }

    private static final List<Capitulo> CAPITULOS = List.of(
        capitulo("inicio",
            grupo("inicioVisto",
                elegir("inicioDestino", "Sucursales", "Pendientes de revisión", "Página de la imprenta"))),
        capitulo("sucursal",
            grupo("sucursalDatos",
                texto("sucCodigo", "SUR-01"),
                texto("sucNombre", "Taller Sur"),
                texto("sucCalle", "Olmo"),
                texto("sucNumero", "120"),
                elegir("sucProvincia", "Buenos Aires", "Córdoba"),
                texto("sucLocalidad", "La Plata"),
                texto("sucCp", "1900")),
            grupo("sucursalCreada",
                marca("sucLunes"),
                elegir("sucDesde", "09:00", "10:00"),
                elegir("sucHasta", "17:00", "08:00"),
                marca("sucPropuesta"))),
        capitulo("papeles",
            grupo("papelActivo",
                elegir("papelTam", "A4", "A3"),
                elegir("papelPeso", "80 g/m²", "120 g/m²"))),
        capitulo("servicios",
            grupo("servicioCreado",
                texto("servNombre", "Impresión"),
                elegir("servTipo", "Impresión", "Terminación"))),
        capitulo("precios",
            grupo("precioAplicado",
                elegir("precioModo", "Blanco y negro", "Color"),
                elegir("precioPapel", "A4 · 80 g/m²", "A3 · 120 g/m²"),
                texto("precioBase", "10"),
                elegir("precioDoble", "Cobrar por cara", "Precio fijo por hoja")),
            grupo("precioVigente",
                marca("ofertaImpresion"))),
        capitulo("modelo",
            grupo("modeloAbierto"),
            grupo("modeloGuardado",
                elegir("modeloHumano", "Revisión humana", "Aprobación automática"),
                elegir("modeloBandeja", "Pendientes de revisión", "En producción"))),
        capitulo("pagos",
            grupo("pagosGuardados",
                elegir("pagoMedio", "Transferencia", "Efectivo"),
                texto("pagoInstr", "ALIAS.TALLER.EJEMPLO"),
                elegir("pagoSena", "20 %", "Pago previo total"),
                elegir("pagoSaldo", "$8 ARS", "$2 ARS", "$10 ARS"))),
        capitulo("recursos",
            grupo("equipoGuardado",
                texto("equipoNombre", "Laser Sur"),
                elegir("equipoPapel", "A4 · B/N", "A5 · B/N"),
                marca("equipoAsignacion"))),
        capitulo("entrega",
            grupo("matrizLista",
                elegir("matrizSede", "Taller Sur", "Sin confirmar"),
                marca("matrizHorario")),
            grupo("entregaLista",
                marca("retiroActivo"),
                elegir("retiroFranja", "Lunes de 15:00 a 17:00", "Lunes de 07:00 a 08:00"),
                texto("retiroCupo", "3"))),
        capitulo("activacion",
            grupo("conflictoUbicado",
                elegir("bloqueoDestino", "Recursos e impresoras", "Servicios y precios", "Pagos y reglas")),
            grupo("conflictoResuelto",
                marca("bloqueoEquipo")),
            grupo("versionActiva",
                marca("avisoLeido"),
                elegir("momento", "Activar ahora", "Programar para más adelante"),
                marca("autorizar"))),
        capitulo("cotizacion",
            grupo("cotizacionLista",
                elegir("cotiPapel", "A4 · 80 g/m²", "A4 · 120 g/m²"),
                elegir("cotiPrecio", "$10 ARS", "$20 ARS"),
                elegir("cotiRetiro", "Taller Sur · lunes de 15:00 a 17:00", "Taller Sur · lunes de 07:00 a 08:00"))),
        capitulo("tablero",
            grupo("pedidoEncontrado",
                marca("pedidoBandeja"),
                elegir("pedidoId", "PED-24", "PED-42")),
            grupo("tableroLeido",
                elegir("tableroActualizar", "Actualizar resumen", "Dar por hecho que hay cero entregas"),
                elegir("tableroPago", "Detalle de pagos del pedido", "Total de la bandeja"))),
        capitulo("empleados",
            grupo("personalListo",
                elegir("personalSede", "Taller Sur", "Sin sucursal activa"),
                elegir("personalPermiso", "Gestionar pedidos", "Registrar cobros"))),
        capitulo("identidad",
            grupo("identidadLista",
                texto("webNombre", "Imprenta Ejemplo"),
                texto("webContacto", "Taller Sur"),
                texto("webWhatsapp", "5491100000000"),
                libre("webPortada", "Muestras del taller", "Papelería del taller"),
                libre("webFoto", "Muestra de impresos", "Muestra de papel"))),
        capitulo("catalogo",
            grupo("catalogoListo",
                elegir("webRef", "A4 B/N · Simple faz", "Sin tarifa"),
                elegir("webOrden", "Impresiones", "Folletos"),
                marca("webFolletos"))),
        capitulo("revision",
            grupo("webComparada",
                marca("webBorrador"),
                elegir("webVista", "Borrador", "Portada pública actual"))),
        capitulo("publicacion",
            grupo("webPublicada",
                marca("webConfirma")),
            grupo("webVisitada")),
        capitulo("tarifa",
            grupo("precioNuevo",
                texto("webValor", "12")),
            grupo("precioVisible"),
            grupo("precioRetirado",
                marca("retirarTarifa")))
    );
    static List<Lecciones.Paso> pasos() {
        return CAPITULOS.stream().map(Capitulo::paso).toList();
    }
    static void validar(Lecciones.Paso paso, Map<String,String> opciones, Map<String,String> anteriores, boolean completar) {
        var capitulo = CAPITULOS.stream().filter(c -> c.paso().nombre().equals(paso.nombre())).findFirst().orElseThrow();
        boolean anterioresListos = true;
        for (var grupo : capitulo.grupos()) {
            boolean guardado = "si".equals(opciones.get(grupo.guardado()));
            if (guardado) {
                if (!anterioresListos) throw Lecciones.invalido("Guardá primero la sección anterior del capítulo.");
                for (var campo : grupo.campos()) {
                    if (!campo.correctos().contains(opciones.getOrDefault(campo.clave(), "")))
                        throw Lecciones.invalido("Revisá los datos del ejercicio antes de confirmar el resultado.");
                }
            }
            anterioresListos = anterioresListos && guardado;
        }
        if (completar && !anterioresListos)
            throw Lecciones.invalido("Comprobá el resultado de cada sección antes de terminar el capítulo.");
    }
}
