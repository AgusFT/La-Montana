package ar.com.lamontana.instalador;

import java.awt.Desktop;
import java.net.URI;
import java.nio.file.Path;
import java.util.*;

public final class Main {
    public static void main(String[] args) throws Exception {
        Path location=Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toAbsolutePath();
        Path bundle=location.getParent().resolve("paquete");boolean abrir=true;
        for(int i=0;i<args.length;i++){if(args[i].equals("--paquete"))bundle=Path.of(args[++i]);else if(args[i].equals("--sin-navegador"))abrir=false;else throw new IllegalArgumentException("Opción desconocida.");}
        var server=new Asistente(new Paquete(bundle));Runtime.getRuntime().addShutdownHook(new Thread(server::close));server.start();
        // El fragmento nunca viaja al servidor ni a sus registros HTTP.
        URI uri=URI.create(server.origen()+"/#"+server.token());
        if(abrir){try{if(Desktop.isDesktopSupported()&&Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))Desktop.getDesktop().browse(uri);else new ProcessBuilder(System.getProperty("os.name").startsWith("Windows")?List.of("rundll32","url.dll,FileProtocolHandler",uri.toString()):List.of("xdg-open",uri.toString())).start();}catch(Exception e){javax.swing.JOptionPane.showMessageDialog(null,"Abrí Firefox o Chrome e ingresá esta dirección local:\n"+uri,"La Montaña",javax.swing.JOptionPane.INFORMATION_MESSAGE);}}
        else System.out.println(uri);
    }
}
