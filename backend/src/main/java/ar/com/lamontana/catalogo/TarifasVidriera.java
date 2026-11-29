package ar.com.lamontana.catalogo;

import static ar.com.lamontana.catalogo.CatalogoController.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Selección comercial mínima del editor. Una referencia identifica variante y unidad, nunca una revisión ni un importe. */
public final class TarifasVidriera {
    private TarifasVidriera() {}
    public record Servicio(UUID codigoPublico, String nombre, TipoServicio tipo) {}
    public record Precio(String importe, String moneda, String unidad, String variante, UUID servicio) {}
    public record Opcion(String referencia, String importe, String moneda, String unidad, String variante, UUID servicio) {
        public Precio porCantidad(Integer unidades) {
            int n = unidades == null ? 1 : unidades;
            String total = new BigDecimal(importe).multiply(BigDecimal.valueOf(n)).toPlainString();
            return new Precio(total, moneda, n == 1 ? unidad : n + " " + unidad + "s", variante, servicio);
        }
    }
    public record Opciones(List<Servicio> servicios, List<Opcion> tarifas) {}

    static Opciones opciones(List<OfertaServicio> ofertasVigentes, List<Tarifa> tarifasVigentes, List<CatalogoService.Formato> formatos,
                             List<CatalogoService.Papel> papeles, List<CatalogoService.Servicio> maestros) {
        var servicios = maestros.stream().filter(CatalogoService.Servicio::activo)
                .map(s -> new Servicio(s.codigoPublico(), s.nombre(), s.tipo())).toList();
        if (ofertasVigentes.isEmpty()) return new Opciones(servicios, List.of());

        var tipos = new HashMap<UUID, TipoServicio>();
        // El motor de cotización respeta la oferta vigente aunque se archive su maestro para futuras revisiones.
        maestros.forEach(s -> tipos.put(s.codigoPublico(), s.tipo()));
        var nombres = new HashMap<UUID, String>();
        formatos.forEach(f -> nombres.put(f.codigoPublico(), f.nombre()));
        papeles.forEach(p -> nombres.put(p.codigoPublico(), p.nombre() + " " + p.gramaje().stripTrailingZeros().toPlainString() + " g/m²"));
        var opciones = new ArrayList<Opcion>();
        for (var oferta : ofertasVigentes) {
            var tipo = tipos.get(oferta.servicio());
            if (!oferta.habilitado() || tipo == null) continue;
            if (tipo == TipoServicio.TERMINACION) {
                String unidad = switch (oferta.basePrecio()) {
                    case POR_HOJA -> "hoja"; case POR_CARILLA -> "carilla"; case POR_COPIA -> "copia"; case FIJO_POR_ITEM -> "trabajo";
                };
                opciones.add(opcion("T:" + oferta.servicio() + ":" + oferta.basePrecio(), oferta.precio(), unidad, oferta.nombreVisible(), oferta.servicio()));
                continue;
            }
            for (var t : tarifasVigentes) {
                if (!t.habilitada()) continue;
                String unidad = t.modoDobleFaz() == null ? "carilla" : "hoja";
                String ref = "I:" + oferta.servicio() + ":" + t.formato() + ":" + t.papel() + ":" + t.color() + ":" + unidad;
                String variante = oferta.nombreVisible() + " · " + nombres.get(t.formato()) + " · " + nombres.get(t.papel()) +
                        " · " + (t.color() == ModoColor.COLOR ? "Color" : "Blanco y negro");
                opciones.add(opcion(ref + ":S", PreciosTarifa.unidad(t, false), unidad, variante + " · simple faz", oferta.servicio()));
                opciones.add(opcion(ref + ":D", PreciosTarifa.unidad(t, true), unidad, variante + " · doble faz", oferta.servicio()));
            }
        }
        return new Opciones(servicios, List.copyOf(opciones));
    }
    private static Opcion opcion(String referencia, BigDecimal importe, String unidad, String variante, UUID servicio) {
        return new Opcion(referencia, importe.setScale(2, RoundingMode.HALF_UP).toPlainString(), "ARS", unidad, variante, servicio);
    }
}
