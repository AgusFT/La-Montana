package ar.com.lamontana.instalacion;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.assertThat;

class EstadoCorreoInstalacionTest {
 @TempDir Path datos;
 @Test void mailpitPersisteAlReiniciarYNoDependeDeCredencialesInactivas()throws Exception{
  Path cfg=datos.resolve("instalacion.properties");
  String original="id=instalacion-a\nmodo=STANDARD\ncorreoModo=LOCAL\nsmtpPruebaPuerto=18084\nbuzonPuerto=18085\nsmtpPassword=clave-no-utilizada\n";
  Files.writeString(cfg,original);var estado=new EstadoCorreoInstalacion(datos.toString());
  assertThat(estado.estado().comprobado()).isFalse();estado.confirmar(estado.huella());
  Files.writeString(cfg,original.replace("clave-no-utilizada","otra-clave-inactiva")+"origenProxy=https://imprenta.example\n");
  assertThat(new EstadoCorreoInstalacion(datos.toString()).estado().comprobado()).isTrue();
  Files.writeString(cfg,original.replace("18084","18094"));assertThat(estado.estado().comprobado()).isFalse();
  Files.writeString(cfg,original.replace("instalacion-a","instalacion-b"));assertThat(estado.estado().comprobado()).isFalse();
  assertThat(new EstadoCorreoInstalacion("").estado().gestionada()).isFalse();
 }
}
