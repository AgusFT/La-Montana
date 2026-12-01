package ar.com.lamontana.produccion;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Frontera con el SO. El ejecutable y la carpeta provienen del instalador, nunca de una petición. */
@Component
public class ColaLocal {
    public record Cola(String cola, String nombre) {}
    public record Papel(String codigo, int ancho, int alto) {}
    public record Capacidades(String cola, String destino, boolean color, boolean duplex, int copias, List<Papel> papeles) {}
    public record Opciones(int copias, boolean color, boolean duplex, String papel, int orientacion) {}
    public record Recibo(int id, UUID token, String fase) {}
    public record Candado(java.nio.channels.FileChannel canal,java.nio.channels.FileLock lock) implements AutoCloseable {
        public void close() throws IOException {try{lock.close();}finally{canal.close();}}
    }
    private final String auxiliar, jar;
    private final Path root;
    private final boolean windows = System.getProperty("os.name").startsWith("Windows");
    private final JsonMapper json = JsonMapper.builder().build();
    private final Semaphore processes = new Semaphore(2);
    private UUID identity;

    public ColaLocal(@Value("${lamontana.impresion.auxiliar:${PRINT_HELPER:}}") String auxiliar,
                     @Value("${lamontana.impresion.directorio:${PRINT_WORK_DIR:var/impresion}}") String directory,
                     @Value("${lamontana.archivos.inspector-jar:${PDF_INSPECTOR_JAR:}}") String jar) {
        this.auxiliar = auxiliar; this.root = Path.of(directory).toAbsolutePath().normalize(); this.jar = jar;
    }
    public boolean disponible() { return !auxiliar.isBlank() && Files.isRegularFile(Path.of(auxiliar)) && Files.isExecutable(Path.of(auxiliar)); }
    public synchronized UUID instalacion() throws IOException {
        if (!disponible()) throw new IOException("La impresión local no está preparada en esta instalación.");
        if (identity != null) return identity;
        privado(root);
        Path marker = root.getParent().resolve("impresion-restaurada");
        Path file = root.resolve("identidad");
        if (Files.isSymbolicLink(file)) throw new IOException("Identidad local enlazada.");
        if (!Files.exists(file) || Files.exists(marker)) {
            Path tmp = Files.createTempFile(root, "identidad-", ".tmp");
            Files.writeString(tmp, UUID.randomUUID().toString());
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(marker);
        }
        identity = UUID.fromString(Files.readString(file).strip());
        return identity;
    }
    public List<Cola> colas() throws IOException {
        return List.of(json.readValue(call(Duration.ofSeconds(20), "listar").toString(), Cola[].class));
    }
    public Capacidades capacidades(String queue) throws IOException {
        if (queue == null || queue.isBlank() || queue.length() > 255 || queue.codePoints().anyMatch(Character::isISOControl))
            throw new IOException("Nombre de cola no válido.");
        var caps = json.readValue(call(Duration.ofSeconds(20), "capacidades", queue).toString(), Capacidades.class);
        if (!queue.equals(caps.cola()) || caps.destino() == null || caps.destino().isBlank() || caps.papeles() == null)
            throw new IOException("No se pudo identificar el destino y sus capacidades.");
        try {
            String fingerprint=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(caps.destino().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            return new Capacidades(caps.cola(),fingerprint,caps.color(),caps.duplex(),caps.copias(),caps.papeles());
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public Path preparar(UUID job, Path pdf, String hash) throws IOException {
        instalacion();
        Path dir = root.resolve(job.toString()); privado(dir);
        Path document = dir.resolve("documento.pdf");
        if (Files.exists(dir.resolve("cola.json"))) throw new IOException("El intento ya tiene identidad en la cola; no se vuelve a preparar.");
        Files.copy(pdf, document, StandardCopyOption.REPLACE_EXISTING);
        try (var in = Files.newInputStream(document)) {
            var digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536]; int n;
            while ((n=in.read(buffer)) != -1) digest.update(buffer,0,n);
            if (!hash.equals(HexFormat.of().formatHex(digest.digest()))) throw new IOException("El PDF cambió durante la preparación.");
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        if (windows) {
            // PREPARANDO puede repetirse tras una caída; todavía no hubo un efecto en la impresora.
            try (var files = Files.list(dir)) {
                for (Path p : files.filter(p -> p.getFileName().toString().matches("pagina-[0-9]{6}\\.bmp|paginas\\.txt")).toList()) Files.delete(p);
            }
            var cmd = new ArrayList<String>();
            cmd.add(Path.of(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java").toString());
            cmd.addAll(List.of("-Xmx256m", "-XX:MaxMetaspaceSize=128m", "-Djava.awt.headless=true", "-Djava.io.tmpdir="+dir, "-Duser.home="+dir));
            if (jar.isBlank()) cmd.addAll(List.of("-cp", System.getProperty("java.class.path"), PdfImpresionMain.class.getName()));
            else cmd.addAll(List.of("-Dloader.main="+PdfImpresionMain.class.getName(), "-cp", Path.of(jar).toAbsolutePath().toString(), "org.springframework.boot.loader.launch.PropertiesLauncher"));
            cmd.addAll(List.of(document.toString(), dir.toString()));
            execute(cmd, Duration.ofMinutes(5), false);
        }
        return dir;
    }
    public Optional<Candado> bloquear(UUID job) throws IOException {
        instalacion();Path dir=root.resolve(job.toString());privado(dir);
        var channel=java.nio.channels.FileChannel.open(dir.resolve("ejecucion.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
        try {
            var lock=channel.tryLock();
            if(lock!=null)return Optional.of(new Candado(channel,lock));
        } catch(java.nio.channels.OverlappingFileLockException ocupado) { }
        channel.close();return Optional.empty();
    }
    public Recibo enviar(String queue, UUID token, Opciones options) throws IOException {
        Path dir = root.resolve(token.toString());
        String source = windows ? Files.readString(dir.resolve("paginas.txt")).strip() : dir.resolve("documento.pdf").toString();
        call(Duration.ofMinutes(5), "enviar", queue, token.toString(), Integer.toString(options.copias()), options.color()?"1":"0",
            options.duplex()?"1":"0", options.papel(), Integer.toString(options.orientacion()), dir.toString(), source);
        var receipt=recibo(token).orElseThrow(() -> new IOException("Falta el comprobante de aceptación de la cola."));
        if(!receipt.fase().equals("ENVIADO"))throw new IOException("No se confirmó el envío completo del documento; verificá el resultado.");
        return receipt;
    }
    public Optional<Recibo> recibo(UUID job) throws IOException {
        Path file = root.resolve(job.toString()).resolve("cola.json");
        if (!Files.exists(file)) return Optional.empty();
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file)>1024) throw new IOException("Comprobante de cola inválido.");
        Recibo r = json.readValue(Files.readString(file), Recibo.class);
        if (r.id()<1 || !job.equals(r.token()) || !Set.of("CREADO","ENVIADO").contains(r.fase())) throw new IOException("Identidad de cola inválida.");
        return Optional.of(r);
    }
    public String estado(String queue, int id, UUID token, boolean cancel) throws IOException {
        String state = call(Duration.ofSeconds(20), cancel?"cancelar":"estado",queue,Integer.toString(id),token.toString()).path("estado").asString();
        if (!Set.of("EN_COLA","IMPRIMIENDO","ATENCION","CANCELACION_SOLICITADA","FINALIZADO_COLA","ERROR","CANCELADO","DESCONOCIDO").contains(state))
            throw new IOException("El sistema devolvió un estado desconocido.");
        return state;
    }
    public void liberar(String queue, int id, UUID token) throws IOException {
        if (windows) call(Duration.ofSeconds(20), "liberar", queue, Integer.toString(id), token.toString());
    }
    public void limpiar(UUID job) throws IOException {
        Path dir = root.resolve(job.toString());
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return;
        try (var files = Files.list(dir)) {
            for (Path p : files.toList()) {
                String n = p.getFileName().toString();
                if (n.equals("documento.pdf") || n.equals("paginas.txt") || n.matches("pagina-[0-9]{6}\\.bmp")) Files.deleteIfExists(p);
            }
        }
    }
    private JsonNode call(Duration limit, String... args) throws IOException {
        instalacion();
        var cmd = new ArrayList<String>(List.of(auxiliar)); cmd.addAll(List.of(args));
        return json.readTree(execute(cmd, limit, true));
    }
    private String execute(List<String> cmd, Duration limit, boolean output) throws IOException {
        boolean acquired = false; Process p = null; Path capture = null;
        try {
            acquired = processes.tryAcquire(5, TimeUnit.SECONDS);
            if (!acquired) throw new IOException("La preparación de impresión está ocupada.");
            privado(root); capture = Files.createTempFile(root,"respuesta-",".tmp");
            var builder = new ProcessBuilder(cmd).directory(root.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
            builder.redirectOutput(output ? ProcessBuilder.Redirect.to(capture.toFile()) : ProcessBuilder.Redirect.DISCARD);
            for (String key : List.of("JAVA_TOOL_OPTIONS","JDK_JAVA_OPTIONS","_JAVA_OPTIONS","LD_PRELOAD","CUPS_SERVER","LPDEST","PRINTER")) builder.environment().remove(key);
            p = builder.start(); p.getOutputStream().close();
            if (!p.waitFor(limit.toMillis(), TimeUnit.MILLISECONDS)) throw new IOException("El sistema no respondió a tiempo; revisá el estado antes de reimprimir.");
            if (Files.size(capture)>8*1024*1024) throw new IOException("Respuesta del sistema demasiado grande.");
            String response = output ? Files.readString(capture) : "";
            if (p.exitValue()!=0) {
                String message = "No se completó la operación del sistema de impresión.";
                if (output) try { String detail=json.readTree(response).path("error").asString(); if(detail!=null&&!detail.isBlank()&&detail.length()<=500)message=detail; } catch (RuntimeException ignored) {}
                throw new IOException(message);
            }
            return response;
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("Impresión interrumpida; verificá su resultado.",e); }
        finally {
            if (p!=null && p.isAlive()) { p.descendants().forEach(ProcessHandle::destroyForcibly); p.destroyForcibly(); }
            if (capture!=null) Files.deleteIfExists(capture);
            if (acquired) processes.release();
        }
    }
    private static void privado(Path dir) throws IOException {
        if (Files.isSymbolicLink(dir)) throw new IOException("Carpeta de impresión enlazada.");
        Files.createDirectories(dir);
        if (Files.getFileStore(dir).supportsFileAttributeView("posix")) Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
    }
}
