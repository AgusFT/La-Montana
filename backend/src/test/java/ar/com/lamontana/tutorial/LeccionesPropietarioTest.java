package ar.com.lamontana.tutorial;

import static org.assertj.core.api.Assertions.*;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class LeccionesPropietarioTest {
    // La ficha es la misma publicación: primero se actualiza la tarifa, se vuelve a abrir,
    // y recién después se puede retirar el precio de referencia.
    @Test void compruebaLosTresEstadosDelPrecioAntesDeCerrarElCapitulo() {
        var paso = Lecciones.de("propietario").stream().filter(p -> p.nombre().equals("tarifa")).findFirst().orElseThrow();
        var retiro = Map.of("retirarTarifa","si","precioRetirado","si");
        assertThatThrownBy(() -> Lecciones.aplicar("propietario",paso,List.of(),Map.of(),retiro,true))
                .isInstanceOf(ResponseStatusException.class);
        var doce = Lecciones.aplicar("propietario",paso,List.of(),Map.of(),Map.of("webValor","12","precioNuevo","si"),false);
        assertThatThrownBy(() -> Lecciones.aplicar("propietario",paso,List.of(),doce,retiro,true))
                .isInstanceOf(ResponseStatusException.class);
        var abierto = Lecciones.aplicar("propietario",paso,List.of(),doce,Map.of("precioVisible","si"),false);
        var finalizado = Lecciones.aplicar("propietario",paso,List.of(),abierto,retiro,true);
        assertThat(finalizado).containsAllEntriesOf(abierto).containsAllEntriesOf(retiro);
    }
}
