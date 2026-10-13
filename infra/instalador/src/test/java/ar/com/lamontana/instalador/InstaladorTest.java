package ar.com.lamontana.instalador;
import java.net.*;import java.net.http.*;import java.nio.file.*;import java.util.*;
public class InstaladorTest {
    public static void main(String[] args) throws Exception {
        assert Util.decodificar("Ubuntu: ejecución correcta".getBytes(java.nio.charset.StandardCharsets.UTF_16LE)).equals("Ubuntu: ejecución correcta");
        assert Util.decodificar("La Montaña".getBytes(java.nio.charset.StandardCharsets.UTF_8)).equals("La Montaña");
        assert Paquete.comparar("1.10.0","1.9.0")>0;
        falla(()->Paquete.validarOperacion("actualizar","2.0.0","1.0.0"));
        falla(()->Paquete.validarOperacion("reparar","1.0.0","1.1.0"));
        assert Equipo.windowsArgument("C:\\Program Files\\La Montana").equals("\"C:\\Program Files\\La Montana\"");
        falla(()->Equipo.windowsArgument("x\ny"));
        assert Util.form("nombre=La+Monta%C3%B1a").get("nombre").equals("La Montaña");
        falla(()->Util.form("x=1&x=2"));
        Path dir=Files.createTempDirectory("instalador-test-");
        Path original=dir.resolve("release.properties"),copia=dir.resolve("version.properties");
        Files.writeString(original,"version=1\n");
        if(System.getProperty("os.name").startsWith("Windows"))Files.setAttribute(original,"dos:readonly",true);
        Util.copiarManifiesto(original,copia);
        if(System.getProperty("os.name").startsWith("Windows"))Files.setAttribute(copia,"dos:readonly",true);
        Util.copiarManifiesto(original,copia);
        assert Files.readString(copia).equals("version=1\n");
        if(System.getProperty("os.name").startsWith("Windows"))Files.setAttribute(original,"dos:readonly",false);
        Files.delete(original);Files.delete(copia);
        if(System.getProperty("os.name").startsWith("Windows")){
            Util.privado(dir,true);
            var acl=Files.getFileAttributeView(dir,java.nio.file.attribute.AclFileAttributeView.class);
            assert acl.getOwner().equals(Util.usuarioWindows());
            assert acl.getAcl().size()==1&&acl.getAcl().get(0).principal().equals(Util.usuarioWindows());
        }
        var app=new Instalacion(dir,new Equipo(new Paquete(dir)));
        var segunda=new Instalacion(dir,new Equipo(new Paquete(dir)));
        app.estado.setProperty("id",UUID.randomUUID().toString());
        try{app.mantener("reparar",dir.resolve("respaldo"));throw new AssertionError("No debe saltarse el alta después de una interrupción");}
        catch(java.io.IOException esperada){assert esperada.getMessage().contains("creación de cuentas");}
        app.modificar(()->{
            try{segunda.modificar(()->{throw new AssertionError("No debe entrar en una instalación bloqueada");});throw new AssertionError("Debió bloquear al segundo asistente");}
            catch(java.io.IOException esperada){assert esperada.getMessage().contains("Otra ejecución");}
        });
        app.cerrar();segunda.cerrar();Files.delete(dir.resolve(".instalador.lock"));
        try(var s=new Asistente(new Paquete(dir))){s.start();var c=HttpClient.newHttpClient();String base=s.origen();
            assert c.send(HttpRequest.newBuilder(URI.create(base+"/")).build(),HttpResponse.BodyHandlers.ofString()).statusCode()==200;
            assert c.send(HttpRequest.newBuilder(URI.create(base+"/api/estado")).build(),HttpResponse.BodyHandlers.ofString()).statusCode()==401;
            assert c.send(HttpRequest.newBuilder(URI.create(base+"/api/estado")).header("Authorization","Bearer "+s.token()).header("Origin","https://ajeno.invalid").build(),HttpResponse.BodyHandlers.ofString()).statusCode()==403;
            assert c.send(HttpRequest.newBuilder(URI.create(base+"/api/estado")).header("Authorization","Bearer "+s.token()).build(),HttpResponse.BodyHandlers.ofString()).statusCode()==200;
            assert c.send(HttpRequest.newBuilder(URI.create(base+"/api/cerrar")).header("Authorization","Bearer "+s.token()).POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString()).statusCode()==403;
        }finally{Files.delete(dir);}
        System.out.println("OK: versiones, formularios y límites de acceso HTTP.");
    }
    static void falla(Runnable f){try{f.run();throw new AssertionError("Debió rechazar la operación");}catch(IllegalArgumentException esperado){}}
}
