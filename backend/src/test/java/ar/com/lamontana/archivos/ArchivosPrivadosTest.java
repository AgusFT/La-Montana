package ar.com.lamontana.archivos;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArchivosPrivadosTest {
    @TempDir Path base;

    @Test
    void dosOriginalesSeGuardanEnDirectoriosPrivadosDelVolumen() throws IOException {
        var almacen = new ArchivosPrivados(base);
        byte[] contenido = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < 2; i++) {
            UUID id = UUID.randomUUID();
            var recibido = almacen.recibir(id, new ByteArrayInputStream(contenido));
            almacen.publicar(id);
            Path original = almacen.original(id, recibido.sha256(), recibido.bytes());
            assertArrayEquals(contenido, Files.readAllBytes(original));
            if (Files.getFileStore(base).supportsFileAttributeView(PosixFileAttributeView.class)) {
                var privados = PosixFilePermissions.fromString("rwx------");
                assertEquals(privados, Files.getPosixFilePermissions(base.resolve("pdf")));
                assertEquals(privados, Files.getPosixFilePermissions(original.getParent()));
            }
        }
    }

    @Test
    void rechazaUnArchivoEnElLugarDeLaRaizPrivada() throws IOException {
        var almacen = new ArchivosPrivados(base);
        Files.createFile(base.resolve("pdf"));
        assertThrows(IOException.class, () -> almacen.carpeta(UUID.randomUUID()));
    }
}
