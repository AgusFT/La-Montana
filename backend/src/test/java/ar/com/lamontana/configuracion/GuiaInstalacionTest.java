package ar.com.lamontana.configuracion;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class GuiaInstalacionTest {
    private GuiaInstalacion.Estado estado(boolean[] hechos,boolean nativo){
        return GuiaInstalacion.crear(hechos[9],hechos[0],nativo,hechos[0],hechos[1],hechos[2],hechos[3],hechos[4],hechos[5],hechos[5],hechos[6],hechos[7],hechos[8],9L,List.of());
    }
    @Test void recorreCadaGuardadoYConservaLosCompletosAlQuitarUnRequisito(){
        var hechos=new boolean[10];
        var codigos=List.of("correo","sucursal","papeles","servicios","precios","modelo","pagos","recursos","entrega","activacion");
        for(int i=0;i<10;i++){
            var guia=estado(hechos,true);
            var actual=guia.etapas().stream().filter(e->!e.completa()).findFirst().orElseThrow();
            assertThat(actual.codigo()).isEqualTo(codigos.get(i));assertThat(actual.habilitada()).isTrue();
            assertThat(guia.etapas().subList(i+2,11)).noneMatch(GuiaInstalacion.Etapa::habilitada);
            hechos[i]=true;
        }
        assertThat(estado(hechos,true).primeraInstalacion()).isFalse();
        hechos[9]=false;hechos[2]=false;
        var corregir=estado(hechos,true);
        assertThat(corregir.etapas().get(3).completa()).isFalse();
        assertThat(corregir.etapas().subList(4,10)).allMatch(e->e.completa()&&e.habilitada());
        assertThat(corregir.etapas().get(10).habilitada()).isFalse();
    }
    @Test void correoGuardadoSinRecepcionLlevaDirectamenteALaPrueba(){
        var guia=GuiaInstalacion.crear(false,false,true,true,false,false,false,false,false,false,false,false,false,null,List.of());
        var correo=guia.etapas().get(1);assertThat(correo.completa()).isFalse();assertThat(correo.enlace()).endsWith("#instalacion-prueba");assertThat(correo.detalle()).contains("ya está aplicado");
    }
    @Test void destinosAbrenElApartadoExactoYCorreoExternoNoBloquea(){
        var guia=estado(new boolean[10],false);
        assertThat(guia.etapas().get(1).completa()).isTrue();
        assertThat(guia.etapas().stream().filter(e->!e.completa()).findFirst().orElseThrow().codigo()).isEqualTo("sucursal");
        assertThat(guia.etapas().get(3).enlace()).isEqualTo("/administracion/catalogo?bloque=papeles#catalogo-base");
        assertThat(guia.etapas().get(4).enlace()).isEqualTo("/administracion/catalogo?bloque=servicios#catalogo-base");
        assertThat(guia.etapas().get(6).enlace()).contains("fase=1#");
        var hechos=new boolean[10];Arrays.fill(hechos,true);hechos[9]=false;
        var lista=estado(hechos,true);assertThat(lista.faseDisponible()).isEqualTo(6);
        assertThat(lista.etapas().get(6).enlace()).contains("fase=2#");
        assertThat(lista.etapas().get(10).completa()).isFalse();
    }
}
