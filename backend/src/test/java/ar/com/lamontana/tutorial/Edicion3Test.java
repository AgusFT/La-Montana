package ar.com.lamontana.tutorial;
import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class Edicion3Test {
    @Test void todasLasDecisionesSeValidanSinConcederPermisos() {
        for(var c:Edicion3.CAPITULOS) for(var rol:c.roles()) {
            var paso=Lecciones.de(rol).stream().filter(p->p.nombre().equals(c.id())).findFirst().orElseThrow();
            var permisos=c.requirements().getOrDefault(rol,List.of());
            var respuestas=new HashMap<String,String>();
            c.fields().forEach(f->respuestas.put(f.key(),f.answer()));respuestas.put(c.id()+"-resultado","hecho");
            assertThat(Lecciones.aplicar(rol,paso,permisos,Map.of(),respuestas,true)).containsAllEntriesOf(respuestas);
            var falsas=new HashMap<>(respuestas);falsas.put(c.fields().get(0).key(),"dato-real-no-admitido");
            assertThatThrownBy(()->Lecciones.aplicar(rol,paso,permisos,Map.of(),falsas,true)).isInstanceOf(ResponseStatusException.class);
            if(!permisos.isEmpty()) {
                assertThatThrownBy(()->Lecciones.aplicar(rol,paso,List.of(),Map.of(),respuestas,true)).isInstanceOf(ResponseStatusException.class);
                assertThatThrownBy(()->Lecciones.aplicar(rol,paso,List.of(),respuestas,Map.of(c.id()+"-resultado","hecho"),true)).isInstanceOf(ResponseStatusException.class);
                var derivacion=Map.of(c.id()+"-resultado","explicado",c.id()+"-derivar","responsable");
                assertThat(Lecciones.aplicar(rol,paso,List.of(),respuestas,derivacion,true)).containsAllEntriesOf(derivacion);
            }
            assertThat(Segmentos.admite(rol,paso,permisos,"contexto")).isTrue();
            assertThat(Segmentos.admite(rol,paso,permisos,"segmento-inventado")).isFalse();
        }
    }
    @Test void registrarCobroNoConcedeCajaYConfirmarRendicionNoConcedeInformarla() {
        var caja=Edicion3.capitulo("caja-arqueo");
        assertThat(Edicion3.habilitado(caja,"empleado",List.of("SUCURSAL_ACTIVA","REGISTRAR_COBRO"))).isFalse();
        assertThat(Edicion3.habilitado(caja,"empleado",List.of("CAJA_SUCURSAL"))).isTrue();
        assertThat(Edicion3.habilitado(Edicion3.capitulo("rendicion-informar"),"empleado",List.of("SUCURSAL_ACTIVA","CONFIRMAR_RENDICION_PUNTO"))).isFalse();
    }
}
