import java.io.IOException;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

final class FirmasWindows {
    private FirmasWindows() {}

    static Path preparar(Path app, Path datos) throws IOException {
        Path destino = Files.createDirectories(datos.resolve("firmas"));
        for (String nombre : List.of("daily.cld", "main.cvd")) {
            Path copia = destino.resolve(nombre);
            Path original = app.resolve("firmas").resolve(nombre);
            String base = nombre.substring(0, nombre.lastIndexOf('.'));
            Path otra = destino.resolve(base + (nombre.endsWith(".cld") ? ".cvd" : ".cld"));
            long incluida = version(original);
            if (incluida < 0) throw new IOException("Base de firmas incluida inválida: " + nombre);
            if (Math.max(version(copia), version(otra)) < incluida) {
                Path temporal = Files.createTempFile(destino, "base-", ".tmp");
                try {
                    Files.copy(original, temporal, REPLACE_EXISTING);
                    Files.move(temporal, copia, ATOMIC_MOVE, REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(temporal);
                }
            }
        }
        return destino;
    }

    private static long version(Path archivo) throws IOException {
        if (!Files.isRegularFile(archivo)) return -1;
        try (var input = Files.newInputStream(archivo)) {
            String[] cabecera = new String(input.readNBytes(512), StandardCharsets.US_ASCII).split(":", 4);
            if (cabecera.length < 4 || !cabecera[0].equals("ClamAV-VDB")) return -1;
            try { return Long.parseLong(cabecera[2]); }
            catch (NumberFormatException invalida) { return -1; }
        }
    }

    static void limpiar(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}
