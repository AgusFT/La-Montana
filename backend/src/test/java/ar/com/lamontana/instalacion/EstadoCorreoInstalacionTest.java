package ar.com.lamontana.instalacion;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.assertThat;

class EstadoCorreoInstalacionTest {
    @TempDir Path datos;

    @Test void reconocePerfilesAnterioresSinConsultarLaRecepcion() throws Exception {
        var cfg = datos.resolve("instalacion.properties");
        Files.writeString(cfg, "modo=DESARROLLO\n");
        assertThat(new EstadoCorreoInstalacion(datos.toString()).estado().configurado()).isTrue();
        Files.writeString(cfg, "modo=STANDARD\nsmtpHost=smtp.invalido.test\nsmtpFrom=imprenta@example.test\n");
        assertThat(new EstadoCorreoInstalacion(datos.toString()).estado().configurado()).isTrue();
        Files.writeString(cfg, "modo=STANDARD\ncorreoModo=NINGUNO\n");
        assertThat(new EstadoCorreoInstalacion(datos.toString()).estado().configurado()).isFalse();
    }
}
