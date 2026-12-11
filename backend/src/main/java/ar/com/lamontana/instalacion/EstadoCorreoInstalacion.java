package ar.com.lamontana.instalacion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Comprobación duradera del correo aplicado; independiente de sesiones y permisos de edición. */
@Component
public class EstadoCorreoInstalacion {
    private final Path datos;
    private final String huellaEnUso;
    public record Estado(boolean gestionada, String modo, boolean configurado, boolean comprobado, String fecha) {}

    public EstadoCorreoInstalacion(@Value("${lamontana.instalacion.directorio:}") String directorio) throws IOException {
        datos=directorio.isBlank()?null:Path.of(directorio).toAbsolutePath().normalize();
        huellaEnUso=datos==null?"":huella();
    }
    private Properties leer(Path path) throws IOException {
        var p=new Properties();
        if(Files.isRegularFile(path))try(var r=Files.newBufferedReader(path)){p.load(r);}
        return p;
    }
    private String modo(Properties p) {
        return p.getProperty("correoModo","DESARROLLO".equals(p.getProperty("modo"))?"LOCAL":p.getProperty("smtpHost","").isBlank()?"NINGUNO":"REAL");
    }
    public String huella() throws IOException {
        var p=leer(datos.resolve("instalacion.properties"));
        String modo=modo(p);
        var valores=new ArrayList<String>(List.of(p.getProperty("id",""),modo));
        var campos=modo.equals("LOCAL")?List.of("smtpPruebaPuerto","buzonPuerto"):
            List.of("smtpHost","smtpPuerto","smtpFrom","smtpUser","smtpPassword","smtpTls","smtpSsl");
        for(String campo:campos)valores.add(p.getProperty(campo,switch(campo){case "smtpTls","smtpSsl"->"false";case "smtpPuerto"->"true".equals(p.getProperty("smtpSsl"))?"465":"587";default->"";}));
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(String.join("\u0000",valores).getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public boolean aplicada(String huella) {return huellaEnUso.equals(huella);}
    public Estado estado() throws IOException {
        if(datos==null)return new Estado(false,"EXTERNO",false,false,"");
        var p=leer(datos.resolve("instalacion.properties"));String modo=modo(p);
        boolean configurado=modo.equals("LOCAL")||modo.equals("REAL")&&!p.getProperty("smtpHost","").isBlank()&&!p.getProperty("smtpFrom","").isBlank();
        var prueba=leer(datos.resolve("configuracion-local/correo-verificado.properties"));
        boolean comprobado=configurado&&huella().equals(prueba.getProperty("huella"));
        return new Estado(true,modo,configurado,comprobado,comprobado?prueba.getProperty("fecha",""):"");
    }
    public synchronized void confirmar(String huella) throws IOException {
        if(!huella.equals(huella())||!aplicada(huella))throw new IllegalStateException("El correo cambió después del envío de prueba.");
        Path destino=datos.resolve("configuracion-local/correo-verificado.properties");Files.createDirectories(destino.getParent());
        Path temporal=Files.createTempFile(destino.getParent(),".correo-",".tmp");
        try{
            var p=new Properties();p.setProperty("huella",huella);p.setProperty("fecha",Instant.now().toString());
            try(var w=Files.newBufferedWriter(temporal)){p.store(w,"Recepcion comprobada para el correo aplicado");}
            Files.move(temporal,destino,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temporal);}
    }
}
