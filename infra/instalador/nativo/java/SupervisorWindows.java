import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.APPEND;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.WRITE;

public final class SupervisorWindows {
    private static final String LOCAL = "127.0.0.1";
    private static final String ROL_POSTGRES = "lamontana";
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    private static Path bin(Path base, String nombre) {
        return base.resolve(WINDOWS ? nombre : nombre.replaceFirst("\\.exe$", ""));
    }
    private static final Pattern DOMINIO = Pattern.compile(
        "(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z](?:[a-z0-9-]{0,61}[a-z0-9])?");
    private static final Pattern PROPIETARIO = Pattern.compile("\"cuentasCompletas\"\\s*:\\s*true\\b");
    private static final Pattern SOPORTE = Pattern.compile("\"soporteExiste\"\\s*:\\s*true\\b");

    private final Path programa;
    private final Path datos;
    private final Path registros;
    private final Path cluster;
    private final Map<String, Process> servicios = new LinkedHashMap<>();
    private final HttpClient http = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(2)).build();
    private Config config;
    private Properties cambioConfiguracion;
    private boolean configuracionRecuperada;
    private RutasNativas rutas;
    private ProcessHandle postgres;
    private boolean postgresArrancado;
    private String estado = "INICIANDO";
    private String propietario = "DESCONOCIDO";
    private String smtp = "NO_DISPONIBLE";
    private String caddy = "NO_CONFIGURADO";
    private String detalle = "Preparando los servicios locales.";

    private SupervisorWindows(Path programa, Path datos) throws IOException {
        // El instalador ya comprobó las rutas. La cuenta del servicio puede atravesar
        // los directorios privados superiores, pero Windows no le permite enumerarlos.
        this.programa = programa.toAbsolutePath().normalize();
        this.datos = datos.toAbsolutePath().normalize();
        this.registros = Files.createDirectories(this.datos.resolve("registros"));
        this.cluster = this.datos.resolve("postgres");
    }

    public static void main(String[] args) {
        try {
            if (args.length != 2) throw new IOException("Se esperan los directorios de programa y datos.");
            new SupervisorWindows(Path.of(args[0]), Path.of(args[1])).ejecutar();
        } catch (Exception error) {
            System.err.println("La Montaña: " + error.getMessage());
            System.exit(1);
        }
    }

    private void ejecutar() throws Exception {
        try (var canal = FileChannel.open(datos.resolve("supervisor.lock"), CREATE, WRITE);
             var bloqueo = canal.tryLock()) {
            if (bloqueo == null) throw new IOException("Otro supervisor ya administra esta instalación.");
            Thread trabajo = Thread.currentThread();
            CountDownLatch limpieza = new CountDownLatch(1);
            Thread cierre = new Thread(() -> {
                trabajo.interrupt();
                try { limpieza.await(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }, "cierre-supervisor");
            Runtime.getRuntime().addShutdownHook(cierre);
            try {
                publicarEstado();
                recuperarConfiguracion();
                config = Config.leer(datos.resolve("instalacion.properties"));
                ejecutarServicios();
            } catch (Detener | InterruptedException orden) {
                estado = "DETENIDO";
                detalle = "Servicios detenidos.";
            } catch (Exception error) {
                estado = "ERROR";
                detalle = error.getMessage();
                throw error;
            } finally {
                try {
                    Thread.interrupted();
                    cerrarServicios();
                    if (estado.equals("DETENIDO")) Files.deleteIfExists(datos.resolve("detener"));
                } catch (Exception error) {
                    estado = "ERROR";
                    detalle = "No se pudo completar la parada. " + error.getMessage();
                    throw error;
                } finally {
                    try {
                        smtp = "NO_DISPONIBLE";
                        if (estado.equals("DETENIDO") || !caddy.equals("ERROR")) caddy = "NO_CONFIGURADO";
                        publicarEstado();
                    } finally {
                        limpieza.countDown();
                        try { Runtime.getRuntime().removeShutdownHook(cierre); }
                        catch (IllegalStateException ignorado) { /* Windows ya inició el cierre de Java. */ }
                    }
                }
            }
        }
    }

    private void ejecutarServicios() throws Exception {
        comprobar();
        rutas = RutasNativas.abrir(programa, datos);
        recuperar("frontend", bin(programa, "node/node.exe"));
        recuperar("backend", bin(programa, "java/bin/java.exe"));
        recuperar("antivirus", bin(rutas.programa, "clamav/clamd.exe"));
        recuperar("correo", bin(programa, "correo/mailpit.exe"));
        recuperar("caddy", bin(programa, "caddy/caddy.exe"));
        recuperarPostgres();
        comprobar();

        verificarPuerto(LOCAL, config.pg());
        verificarPuerto(LOCAL, config.control());
        verificarPuerto(LOCAL, config.clam());
        verificarPuerto(config.webBind(), config.web());
        if (config.correoLocal()) {
            verificarPuerto(LOCAL, config.smtpPrueba());
            verificarPuerto(LOCAL, config.buzon());
        }
        prepararPostgres();
        arrancarAntivirus();
        if (config.correoLocal()) arrancarCorreo();
        arrancarBackend();
        servicio("frontend", programa.resolve("web"), Map.of(
            "PORT", Integer.toString(config.web()), "HOSTNAME", config.webBind(),
            "LM_PUBLIC_ORIGIN", config.origen(), "BACKEND_INTERNAL_URL", "http://" + LOCAL + ":" + config.control(), "NEXT_TELEMETRY_DISABLED", "1"),
            bin(programa, "node/node.exe").toString(), "server.js");
        esperar("frontend", 90, () -> httpBien(config.webBind(), config.web(), "/health"));
        confirmarConfiguracion();
        estado = "SALUDABLE";
        detalle = "Servicios locales disponibles.";
        if (!config.dominio().isEmpty()) caddy = "ESPERA_PROPIETARIO";
        actualizarPropietario();
        publicarEstado();

        while (true) {
            comprobar();
            if (!propietario.equals("CONFIRMADO")) actualizarPropietario();
            if (caddy.equals("ESPERA_PROPIETARIO") && propietario.equals("CONFIRMADO")) arrancarCaddy();
            Process proxy = servicios.get("caddy");
            if (proxy != null && !proxy.isAlive() && !caddy.equals("ERROR")) {
                errorCaddy("Caddy se detuvo (código " + proxy.exitValue() + "). Consultá registros/caddy.log.");
            }
            Thread.sleep(1500);
        }
    }

    private void prepararPostgres() throws Exception {
        Path provisional = datos.resolve("postgres.preparando");
        FirmasWindows.limpiar(provisional);
        if (!Files.exists(cluster)) {
            Files.createDirectory(provisional);
            try {
                Files.writeString(provisional.resolve("clave"), config.dbPassword() + "\n");
                Path temporal = rutas.datos.resolve(provisional.getFileName());
                comando("initdb", rutas.datos, 180, true,
                    bin(rutas.programa, "pg/bin/initdb.exe").toString(), "-D", temporal.resolve("cluster").toString(),
                    "-L", rutas.programa.resolve(WINDOWS ? "pg/share" : "pg/share/postgresql").toString(), "-U", ROL_POSTGRES,
                    "--pwfile=" + temporal.resolve("clave"), "-A", "scram-sha-256", "--encoding=UTF8", "--locale=C");
                Files.move(provisional.resolve("cluster"), cluster, ATOMIC_MOVE);
            } finally {
                FirmasWindows.limpiar(provisional);
            }
        }
        if (!Files.isRegularFile(cluster.resolve("PG_VERSION"))) {
            throw new IOException("Falta PG_VERSION en el clúster de PostgreSQL de esta instalación.");
        }
        postgresArrancado = true;
        comando("postgres", rutas.datos, 95, true, pgCtl(), "start", "-w", "-t", "80", "-D", clusterPg(),
            "-l", rutas.datos.resolve("registros/servidor-pg.log").toString(),
            "-o", "-h " + LOCAL + " -p " + config.pg()
                + (WINDOWS ? "" : " -k \"" + datos + "\""));
        postgres = procesoPostgres().orElseThrow(() -> new IOException("No se pudo identificar el servidor PostgreSQL iniciado."));
    }

    private void arrancarAntivirus() throws Exception {
        Path firmas = FirmasWindows.preparar(rutas.programa, rutas.datos);
        Path conf = rutas.datos.resolve("clamd.conf");
        Files.writeString(conf, "DatabaseDirectory \"" + firmas + "\"\nTCPAddr " + LOCAL + "\nTCPSocket " + config.clam()
            + "\nForeground yes\nStreamMaxLength 10M\nMaxFileSize 10M\nMaxScanSize 128M\nMaxScanTime 15000\n"
            + "MaxThreads 2\nAlertExceedsMax yes\nAlertEncrypted yes\nConcurrentDatabaseReload no\nSelfCheck 60\n");
        servicio("antivirus", rutas.datos, WINDOWS ? Map.of() : Map.of("LD_LIBRARY_PATH", rutas.programa.resolve("clamav/lib").toString()), bin(rutas.programa, "clamav/clamd.exe").toString(), "--config-file=" + conf);
        esperar("antivirus", 240, () -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(LOCAL, config.clam()), 500);
                socket.setSoTimeout(1200);
                socket.getOutputStream().write(new byte[] {'z', 'P', 'I', 'N', 'G', 0});
                return Arrays.equals(socket.getInputStream().readNBytes(5), new byte[] {'P', 'O', 'N', 'G', 0});
            }
        });
    }

    private void arrancarCorreo() throws Exception {
        servicio("correo", datos, Map.of("MP_SMTP_BIND_ADDR", LOCAL + ":" + config.smtpPrueba(),
            "MP_UI_BIND_ADDR", LOCAL + ":" + config.buzon(), "MP_IGNORE_DUPLICATE_IDS", "true", "MP_DISABLE_VERSION_CHECK", "true", "MP_DATABASE", datos.resolve("correo.db").toString()),
            bin(programa, "correo/mailpit.exe").toString());
        esperar("correo", 30, () -> httpBien(LOCAL, config.buzon(), "/") && abierto(LOCAL, config.smtpPrueba()));
        smtp = "LOCAL";
    }

    private void arrancarBackend() throws Exception {
        Map<String, String> env = new HashMap<>();
        env.put("DB_URL", "jdbc:postgresql://" + LOCAL + ":" + config.pg() + "/postgres");
        env.put("DB_USER", ROL_POSTGRES);
        env.put("DB_PASSWORD", config.dbPassword());
        env.put("SERVER_ADDRESS", LOCAL);
        env.put("SERVER_PORT", Integer.toString(config.control()));
        env.put("LAMONTANA_MODO", config.standard() ? "STANDARD" : "DESARROLLO");
        env.put("SETUP_TOKEN", config.token());
        env.put("SESSION_COOKIE_SECURE", Boolean.toString(!config.origen().isEmpty()));
        env.put("LM_PUBLIC_ORIGIN", config.origen());
        Path impresion = datos.resolve("impresion-restaurada");
        Path pagos = datos.resolve("pagos-restaurados");
        if (Files.isRegularFile(impresion)) {
            String restauracion = java.util.UUID.fromString(Files.readString(impresion).strip()).toString();
            Path temporal = Files.createTempFile(datos, "pagos-restaurados-", ".tmp");
            try {
                Files.writeString(temporal, restauracion);
                Files.move(temporal, pagos, ATOMIC_MOVE, REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temporal); }
        }
        env.put("LM_MP_RESTORE_FILE", pagos.toString());
        env.put("LM_MP_KEY_FILE", datos.resolveSibling("claves-pagos").resolve("maestra").toString());
        env.put("CLAMAV_HOST", LOCAL);
        env.put("CLAMAV_PORT", Integer.toString(config.clam()));
        env.put("FILES_DIR", Files.createDirectories(datos.resolve("archivos")).toString());
        env.put("WEB_SOURCE_DIR", Files.createDirectories(datos.resolve("entrada")).toString());
        env.put("LM_WEB_DIRECTORY_DLL",programa.resolve("entrada-web.dll").toString());
        env.put("WEB_SOURCE_HOST", env.get("WEB_SOURCE_DIR"));
        env.put("WEB_LIBRARY_DIR", Files.createDirectories(datos.resolve("imagenes-web")).toString());
        env.put("PDF_INSPECTOR_JAR", programa.resolve("backend.jar").toString());
        env.put("PRINT_HELPER", bin(programa, "impresion/impresion-local.exe").toString());
        env.put("PRINT_WORK_DIR", Files.createDirectories(datos.resolve("impresion")).toString());
        if (WINDOWS) env.put("LM_INSTALLATION_DIR", datos.toString());
        env.put("LM_CORREO_PRUEBA", Boolean.toString(config.correoLocal()));
        env.put("SMTP_HOST", config.smtpHost());
        env.put("SMTP_PORT", Integer.toString(config.smtpPuerto()));
        env.put("SMTP_FROM", config.smtpFrom());
        env.put("SMTP_USER", config.smtpUser());
        env.put("SMTP_PASSWORD", config.smtpPassword());
        env.put("SMTP_AUTH", Boolean.toString(!config.smtpUser().isEmpty()));
        env.put("SMTP_STARTTLS", Boolean.toString(config.smtpTls()));
        env.put("SMTP_SSL", Boolean.toString(config.smtpSsl()));
        env.put("LM_YG_URL", config.urlYg());
        servicio("backend", datos, env, bin(programa, "java/bin/java.exe").toString(),
            "-Dfile.encoding=UTF-8", "-jar", programa.resolve("backend.jar").toString());
        esperar("backend", 240, () -> httpBien(LOCAL, config.control(), "/actuator/health/readiness"));
        if (!config.correoLocal()) smtp = config.smtpConfigurado() ? "PENDIENTE_VERIFICACION" : "SIN_CONFIGURAR";
    }

    private void actualizarPropietario() throws IOException, InterruptedException {
        HttpRequest consulta = solicitud(LOCAL, config.control(), "/api/instalador/estado")
            .header("X-LaMontana-Instalacion", config.token()).build();
        String anterior = propietario;
        try {
            var respuesta = http.send(consulta, HttpResponse.BodyHandlers.ofString());
            if (respuesta.statusCode() == 200) {
                propietario = PROPIETARIO.matcher(respuesta.body()).find() && SOPORTE.matcher(respuesta.body()).find()
                    ? "CONFIRMADO" : "PENDIENTE";
            }
        } catch (IOException esperando) { /* El estado se vuelve a consultar sin abrir el proxy. */ }
        if (!anterior.equals(propietario)) publicarEstado();
    }

    private void arrancarCaddy() throws Exception {
        caddy = "INICIANDO";
        publicarEstado();
        try {
            verificarPuerto("0.0.0.0", 80);
            verificarPuerto("0.0.0.0", 443);
            Path directorio = Files.createDirectories(datos.resolve("caddy"));
            Path storage = Files.createDirectories(directorio.resolve("almacenamiento"));
            Path archivo = directorio.resolve("Caddyfile");
            String ruta = storage.toString().replace('\\', '/');
            Files.writeString(archivo, "{\n  admin off\n  skip_install_trust\n  storage file_system \"" + ruta
                + "\"\n}\n" + config.dominio() + " {\n  @privado path /api/instalador /api/instalador/* /api/setup /api/setup/*\n"
                + "  respond @privado 404\n  reverse_proxy " + LOCAL + ":" + config.web() + "\n}\n");
            servicio("caddy", directorio, Map.of(), bin(programa, "caddy/caddy.exe").toString(),
                "run", "--config", archivo.toString(), "--adapter", "caddyfile");
            esperar("caddy", 20, () -> abierto(LOCAL, 443));
            caddy = "EN_EJECUCION";
            publicarEstado();
        } catch (IOException error) {
            detenerServicio("caddy");
            errorCaddy(error.getMessage());
        }
    }

    private void errorCaddy(String mensaje) throws IOException {
        caddy = "ERROR";
        detalle = "Servicios locales disponibles. Publicación HTTPS pendiente. " + mensaje;
        publicarEstado();
    }

    private void comprobar() throws IOException, Detener {
        if (Files.exists(datos.resolve("detener"))) throw new Detener();
        if (postgres != null && !postgres.isAlive()) throw new IOException("Se detuvo PostgreSQL. Consultá registros/servidor-pg.log.");
        for (var servicio : servicios.entrySet()) {
            if (!servicio.getKey().equals("caddy") && !servicio.getValue().isAlive()) {
                throw new IOException("Se detuvo " + servicio.getKey() + " (código " + servicio.getValue().exitValue()
                    + "). Consultá registros/" + servicio.getKey() + ".log.");
            }
        }
    }

    private static final class Detener extends Exception {
        private static final long serialVersionUID = 1L;
    }

    @FunctionalInterface private interface Prueba {
        boolean disponible() throws IOException, InterruptedException;
    }

    private void esperar(String nombre, int segundos, Prueba prueba) throws Exception {
        long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(segundos);
        while (System.nanoTime() < fin) {
            comprobar();
            Process hijo = servicios.get(nombre);
            if (hijo != null && !hijo.isAlive()) {
                throw new IOException("Se detuvo " + nombre + " (código " + hijo.exitValue() + "). Consultá registros/" + nombre + ".log.");
            }
            try { if (prueba.disponible()) return; }
            catch (IOException esperando) { /* El servicio sigue iniciándose. */ }
            Thread.sleep(400);
        }
        throw new IOException("Se agotó la espera de " + nombre + ". Consultá registros/" + nombre + ".log.");
    }

    private static boolean abierto(String host, int puerto) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, puerto), 500);
            return true;
        }
    }

    private static void verificarPuerto(String host, int puerto) throws IOException {
        try (ServerSocket socket = new ServerSocket()) {
            socket.bind(new InetSocketAddress(InetAddress.getByName(host), puerto));
        } catch (IOException ocupado) {
            throw new IOException("No se puede usar " + host + ":" + puerto + ". Revisá la dirección y si el puerto está ocupado.");
        }
    }

    private static HttpRequest.Builder solicitud(String host, int puerto, String ruta) {
        return HttpRequest.newBuilder(URI.create("http://" + host + ":" + puerto + ruta)).timeout(Duration.ofSeconds(3));
    }

    private boolean httpBien(String host, int puerto, String ruta) throws IOException, InterruptedException {
        var respuesta = http.send(solicitud(host, puerto, ruta).build(), HttpResponse.BodyHandlers.discarding());
        return respuesta.statusCode() == 200;
    }

    private Properties propiedades(Path path) throws IOException {
        Properties p=new Properties();try(var input=Files.newBufferedReader(path)){p.load(input);}return p;
    }
    private void guardarPropiedades(Path path,Properties p) throws IOException {
        Path tmp=Files.createTempFile(datos,"configuracion-",".tmp");
        try {try(var out=Files.newBufferedWriter(tmp)){p.store(out,null);}Files.move(tmp,path,ATOMIC_MOVE,REPLACE_EXISTING);}
        finally {Files.deleteIfExists(tmp);}
    }
    private void recuperarConfiguracion() throws IOException {
        Path journal=datos.resolve("configuracion-pendiente.properties"), pause=datos.resolve("configuracion-pausa");
        if (Files.exists(journal)) {
            cambioConfiguracion=propiedades(journal);
            java.util.UUID.fromString(cambioConfiguracion.getProperty("id"));
            String phase=cambioConfiguracion.getProperty("fase","");
            if (!List.of("PREPARADA","INTENTANDO","RECUPERANDO","SALUDABLE","RECUPERADA").contains(phase)) throw new IOException("Estado de configuración desconocido. Abrí Mantenimiento.");
            configuracionRecuperada=List.of("INTENTANDO","RECUPERANDO","RECUPERADA").contains(phase);
            if (phase.equals("INTENTANDO") || phase.equals("RECUPERANDO")) {
                Files.copy(datos.resolve("configuracion-anterior.properties"),datos.resolve("instalacion.properties"),REPLACE_EXISTING);
                cambioConfiguracion.setProperty("fase","RECUPERANDO");
            } else if (phase.equals("PREPARADA")) cambioConfiguracion.setProperty("fase","INTENTANDO");
            guardarPropiedades(journal,cambioConfiguracion);
        } else if (Files.exists(pause)) {
            cambioConfiguracion=new Properties();cambioConfiguracion.setProperty("id",java.util.UUID.fromString(Files.readString(pause).strip()).toString());
            configuracionRecuperada=true;
        }
    }
    private void confirmarConfiguracion() throws IOException {
        if(cambioConfiguracion==null)return;
        String result=configuracionRecuperada?"RECUPERADA":"COMPLETADA";
        cambioConfiguracion.setProperty("fase",configuracionRecuperada?"RECUPERADA":"SALUDABLE");
        guardarPropiedades(datos.resolve("configuracion-pendiente.properties"),cambioConfiguracion);
        Properties p=new Properties();p.setProperty("id",cambioConfiguracion.getProperty("id"));p.setProperty("estado",result);
        guardarPropiedades(datos.resolve("configuracion-resultado.properties"),p);
        Files.deleteIfExists(datos.resolve("configuracion-anterior.properties"));
        Files.deleteIfExists(datos.resolve("configuracion-pendiente.properties"));
        Files.deleteIfExists(datos.resolve("configuracion-pausa"));
        cambioConfiguracion=null;
    }

    private void publicarEstado() throws IOException {
        Properties propiedades = new Properties();
        propiedades.setProperty("estado", estado);
        propiedades.setProperty("propietario", propietario);
        propiedades.setProperty("smtp", smtp);
        propiedades.setProperty("caddy", caddy);
        propiedades.setProperty("detalle", detalle == null ? "Revisá registros del servicio." : detalle);
        Path temporal = Files.createTempFile(datos, "estado-", ".tmp");
        try {
            try (var salida = Files.newBufferedWriter(temporal)) { propiedades.store(salida, null); }
            Files.move(temporal, datos.resolve("estado-runtime.properties"), ATOMIC_MOVE, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporal);
        }
    }

    private Process start(String nombre, Path directorio, Map<String, String> env, String... args) throws IOException {
        var builder = new ProcessBuilder(args).directory(directorio.toFile()).redirectErrorStream(true);
        builder.redirectOutput(ProcessBuilder.Redirect.appendTo(registros.resolve(nombre + ".log").toFile()));
        builder.environment().keySet().removeIf(clave -> {
            String variable = clave.toUpperCase(Locale.ROOT);
            return variable.startsWith("SPRING_") || variable.startsWith("MP_") || variable.startsWith("PG")
                || List.of("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "NODE_OPTIONS").contains(variable);
        });
        builder.environment().putAll(env);
        Process hijo = builder.start();
        try { hijo.getOutputStream().close(); }
        catch (IOException error) {
            hijo.destroyForcibly();
            throw error;
        }
        return hijo;
    }

    private Process servicio(String nombre, Path directorio, Map<String, String> env, String... args) throws IOException {
        Process hijo = start(nombre, directorio, env, args);
        servicios.put(nombre, hijo);
        Instant inicio = hijo.info().startInstant().orElseThrow(() -> new IOException("No se pudo identificar " + nombre + "."));
        Path temporal = Files.createTempFile(datos, nombre + "-", ".tmp");
        try {
            Files.writeString(temporal, hijo.pid() + "\n" + inicio + "\n");
            Files.move(temporal, marca(nombre), ATOMIC_MOVE, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporal);
        }
        return hijo;
    }

    private void comando(String nombre, Path directorio, int segundos, boolean cancelable, String... args) throws Exception {
        Process hijo = start(nombre, directorio, Map.of(), args);
        try {
            long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(segundos);
            while (!hijo.waitFor(400, TimeUnit.MILLISECONDS)) {
                if (cancelable) comprobar();
                if (System.nanoTime() >= fin) throw new IOException("Se agotó la espera de " + nombre + ". Consultá registros/" + nombre + ".log.");
            }
            if (hijo.exitValue() != 0) throw new IOException("Falló " + nombre + " (código " + hijo.exitValue() + "). Consultá registros/" + nombre + ".log.");
        } finally {
            if (hijo.isAlive()) terminar(hijo.toHandle());
        }
    }

    private Path marca(String nombre) {
        return datos.resolve(nombre + ".pid");
    }

    private void recuperar(String nombre, Path ejecutable) throws Exception {
        Path marca = marca(nombre);
        if (!Files.exists(marca)) return;
        List<String> lineas = Files.readAllLines(marca);
        if (lineas.size() != 2) throw new IOException("Marca de proceso inválida: " + marca.getFileName());
        long pid = Long.parseLong(lineas.get(0));
        Instant inicio = Instant.parse(lineas.get(1));
        Optional<ProcessHandle> activo = ProcessHandle.of(pid).filter(ProcessHandle::isAlive);
        if (activo.isPresent()) {
            var proceso = activo.get();
            var info = proceso.info();
            if (info.startInstant().orElseThrow(() -> sinIdentidad(nombre)).equals(inicio)) {
                if (!esEjecutable(info, ejecutable)) throw sinIdentidad(nombre);
                terminar(proceso);
            }
        }
        Files.delete(marca);
    }

    private static boolean esEjecutable(ProcessHandle.Info info, Path esperado) throws IOException {
        return info.command().isPresent() && Files.exists(esperado) && Files.isSameFile(Path.of(info.command().get()), esperado);
    }

    private static IOException sinIdentidad(String nombre) {
        return new IOException("No se pudo comprobar la identidad del proceso registrado para " + nombre + ".");
    }

    private static void terminar(ProcessHandle proceso) throws Exception {
        List<ProcessHandle> descendientes = proceso.descendants().toList();
        if (proceso.isAlive()) {
            proceso.destroy();
            try { proceso.onExit().get(3, TimeUnit.SECONDS); }
            catch (java.util.concurrent.TimeoutException espera) {
                proceso.destroyForcibly();
                proceso.onExit().get(5, TimeUnit.SECONDS);
            }
        }
        for (var hijo : descendientes) {
            if (hijo.isAlive()) {
                hijo.destroyForcibly();
                hijo.onExit().get(5, TimeUnit.SECONDS);
            }
        }
    }

    private String pgCtl() {
        return bin(rutas.programa, "pg/bin/pg_ctl.exe").toString();
    }

    private String clusterPg() {
        return rutas.datos.resolve(cluster.getFileName()).toString();
    }

    private Optional<ProcessHandle> procesoPostgres() throws IOException {
        Path candado = cluster.resolve("postmaster.pid");
        if (!Files.exists(candado)) return Optional.empty();
        try {
            List<String> lineas = Files.readAllLines(candado);
            if (lineas.size() < 3) throw sinIdentidad("PostgreSQL");
            long pid = Long.parseLong(lineas.get(0));
            long epoca = Long.parseLong(lineas.get(2));
            Optional<ProcessHandle> presente = ProcessHandle.of(Math.abs(pid)).filter(ProcessHandle::isAlive);
            if (presente.isEmpty()) return presente;
            if (pid < 1) throw sinIdentidad("PostgreSQL");
            var proceso = presente.get();
            var info = proceso.info();
            var inicio = info.startInstant().orElseThrow(() -> sinIdentidad("PostgreSQL"));
            // El postmaster registra la hora de arranque con precisión de segundos.
            if (inicio.getEpochSecond() > epoca) return Optional.empty();
            if (epoca - inicio.getEpochSecond() > 30 || !Files.isSameFile(Path.of(lineas.get(1)), cluster)
                || !esEjecutable(info, bin(rutas.programa, "pg/bin/postgres.exe"))) throw sinIdentidad("PostgreSQL");
            return presente;
        } catch (java.nio.file.NoSuchFileException desaparecido) {
            if (!Files.exists(candado)) return Optional.empty();
            throw desaparecido;
        }
    }

    private void recuperarPostgres() throws Exception {
        var activo = procesoPostgres();
        if (activo.isPresent()) detenerPostgres(activo.get());
    }

    private void detenerPostgres(ProcessHandle servidor) throws Exception {
        comando("postgres", rutas.datos, 40, false, pgCtl(), "stop", "-w", "-t", "30", "-m", "fast", "-D", clusterPg());
        servidor.onExit().get(5, TimeUnit.SECONDS);
    }

    private void detenerServicio(String nombre) throws Exception {
        var proceso = servicios.remove(nombre);
        if (proceso == null) return;
        terminar(proceso.toHandle());
        Files.deleteIfExists(marca(nombre));
    }

    private void cerrarServicios() throws Exception {
        Exception fallo = null;
        var nombres = new ArrayList<>(servicios.keySet());
        for (int i = nombres.size() - 1; i >= 0; i--) {
            try { detenerServicio(nombres.get(i)); }
            catch (Exception error) {
                if (fallo == null) fallo = error;
                else fallo.addSuppressed(error);
            }
        }
        if (postgresArrancado) {
            try {
                var activo = procesoPostgres();
                if (activo.isPresent()) detenerPostgres(activo.get());
            } catch (Exception error) {
                if (fallo == null) fallo = error;
                else fallo.addSuppressed(error);
            }
        }
        if (fallo != null) throw fallo;
        if (rutas != null) rutas.close();
    }

    record Config(boolean standard, String webBind, int web, int control, int pg, int clam, int smtpPrueba,
                  int buzon, String dominio, String origen, String token, String dbPassword, boolean smtpConfigurado,
                  String smtpHost, int smtpPuerto, String smtpFrom, String smtpUser, String smtpPassword,
                  boolean smtpTls, boolean smtpSsl, String urlYg, boolean correoLocal) {
        static Config leer(Path archivo) throws IOException {
            var p = new Properties();
            try (var entrada = Files.newBufferedReader(archivo)) { p.load(entrada); }
            String modo = p.getProperty("modo", "");
            if (!modo.equals("STANDARD") && !modo.equals("DESARROLLO")) throw invalido("modo");
            boolean standard = modo.equals("STANDARD");
            String bind = p.getProperty("bind", LOCAL);
            validarBind(bind);
            String dominio = p.getProperty("dominio", "").strip().toLowerCase(Locale.ROOT);
            if (!dominio.isEmpty() && (!standard || dominio.length() > 253 || !DOMINIO.matcher(dominio).matches())) {
                throw invalido("dominio");
            }
            int web = puerto(p, "webPuerto"), interna = puerto(p, "puertoInternoWeb");
            int control = puerto(p, "controlPuerto"), pg = puerto(p, "pgPuerto"), clam = puerto(p, "clamPuerto");
            int smtpPrueba = puerto(p, "smtpPruebaPuerto"), buzon = puerto(p, "buzonPuerto");
            String proxy = p.getProperty("origenProxy", "").strip().toLowerCase(Locale.ROOT);
            if (!proxy.isEmpty() && (!dominio.isEmpty() || !proxy.startsWith("https://") || !DOMINIO.matcher(proxy.substring(8)).matches())) throw invalido("origenProxy");
            String origen = dominio.isEmpty() ? proxy : "https://" + dominio;
            boolean publica = !dominio.isEmpty();
            int webActivo = publica ? interna : web;
            var activos = new ArrayList<>(List.of(control, pg, clam, webActivo));
            String correoModo=p.getProperty("correoModo",standard?(p.getProperty("smtpHost","").isBlank()?"NINGUNO":"REAL"):"LOCAL");
            if (!List.of("NINGUNO","REAL","LOCAL").contains(correoModo) || !standard&&!correoModo.equals("LOCAL")) throw invalido("correoModo");
            boolean correoLocal=correoModo.equals("LOCAL"), correoReal=correoModo.equals("REAL");
            if (correoLocal) activos.addAll(List.of(smtpPrueba, buzon));
            if (publica) activos.addAll(List.of(80, 443));
            if (new HashSet<>(activos).size() != activos.size()) throw invalido("puertos repetidos");
            String token = p.getProperty("token", "");
            String clave = p.getProperty("dbPassword", "");
            if (!token.matches("[A-Za-z0-9_+=/-]{32,256}")) throw invalido("token");
            if (!clave.matches("[^\\s\\p{Cntrl}]{32,256}")) throw invalido("dbPassword");
            String host = correoLocal ? LOCAL : correoReal ? p.getProperty("smtpHost", "").strip() : "";
            String remitente = correoReal ? p.getProperty("smtpFrom", "").strip() : "";
            String usuario = correoReal ? p.getProperty("smtpUser", "") : "";
            String contrasena = correoReal ? p.getProperty("smtpPassword", "") : "";
            boolean tls = correoReal && booleano(p, "smtpTls");
            boolean ssl = correoReal && booleano(p, "smtpSsl");
            if (tls && ssl) throw invalido("smtpTls/smtpSsl");
            if (usuario.isEmpty() != contrasena.isEmpty()) throw invalido("credenciales SMTP incompletas");
            int smtpPuerto = !correoLocal ? puerto(p, "smtpPuerto", ssl ? 465 : 587) : smtpPrueba;
            return new Config(standard, publica ? LOCAL : bind, webActivo, control, pg, clam, smtpPrueba, buzon,
                dominio, origen, token, clave, !host.isEmpty(), host.isEmpty() ? "smtp-sin-configurar.invalid" : host, smtpPuerto,
                remitente.isEmpty() ? "noreply@lamontana.local" : remitente, usuario, contrasena, tls, ssl,
                p.getProperty("lmYgUrl", ""), correoLocal);
        }

        private static int puerto(Properties p, String nombre) throws IOException {
            return puerto(p, nombre, -1);
        }

        private static int puerto(Properties p, String nombre, int defecto) throws IOException {
            String valor = p.getProperty(nombre, "").strip();
            if (valor.isEmpty() && defecto > 0) return defecto;
            if (!valor.matches("[0-9]{1,5}")) throw invalido(nombre);
            int puerto = Integer.parseInt(valor);
            if (puerto < 1 || puerto > 65535) throw invalido(nombre);
            return puerto;
        }

        private static boolean booleano(Properties p, String nombre) throws IOException {
            String valor = p.getProperty(nombre, "false").strip();
            if (valor.equals("true") || valor.equals("false")) return Boolean.parseBoolean(valor);
            throw invalido(nombre);
        }

        private static void validarBind(String direccion) throws IOException {
            String[] octetos = direccion.split("\\.", -1);
            if (octetos.length != 4) throw invalido("bind");
            for (String octeto : octetos) {
                if (!octeto.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(octeto) > 255) throw invalido("bind");
            }
            int prefijo = Integer.parseInt(octetos[0]);
            if (prefijo == 0 || prefijo >= 224) throw invalido("bind");
        }

        private static IOException invalido(String nombre) {
            return new IOException("Configuración inválida en instalacion.properties (" + nombre + ").");
        }
    }
}
