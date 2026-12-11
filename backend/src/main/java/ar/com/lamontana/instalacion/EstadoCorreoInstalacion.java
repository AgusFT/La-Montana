package ar.com.lamontana.instalacion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Modo de correo guardado por el servidor, incluidas versiones anteriores del perfil. */
@Component
public class EstadoCorreoInstalacion {
    private final Path datos;
    public record Estado(boolean gestionada, String modo, boolean configurado) {}

    public EstadoCorreoInstalacion(@Value("${lamontana.instalacion.directorio:}") String directorio) {
        datos = directorio.isBlank() ? null : Path.of(directorio).toAbsolutePath().normalize();
    }

    public Estado estado() throws IOException {
        if (datos == null) return new Estado(false, "EXTERNO", false);
        var ajustes = new Properties();
        Path archivo = datos.resolve("instalacion.properties");
        if (Files.isRegularFile(archivo)) {
            try (var lector = Files.newBufferedReader(archivo)) { ajustes.load(lector); }
        }
        String host = ajustes.getProperty("smtpHost", "");
        String modo = ajustes.getProperty("correoModo");
        if (modo == null) {
            modo = "DESARROLLO".equals(ajustes.getProperty("modo")) ? "LOCAL" : host.isBlank() ? "NINGUNO" : "REAL";
        }
        boolean configurado = "LOCAL".equals(modo) || ("REAL".equals(modo) && !host.isBlank()
                && !ajustes.getProperty("smtpFrom", "").isBlank());
        return new Estado(true, modo, configurado);
    }
}
