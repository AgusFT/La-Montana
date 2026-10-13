package ar.com.lamontana.instalador;

import java.nio.file.*;
import java.util.*;

/** Prueba optativa contra Compose real; requiere la imagen incluida, nunca descarga. */
public class InstaladorDockerTest {
    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("lamontana-env-test-");
        try {
            Files.writeString(dir.resolve("compose.yaml"),"services:\n  comprobacion:\n    image: postgres:18.6-alpine\n    network_mode: none\n    environment:\n      PRUEBA: ${PRUEBA}\n");
            for(String value:List.of("barra\\texto'quote$HOME espacio","barra final\\","  ñ # ${NO_INTERPOLAR} \\\"'  ")){
                Files.writeString(dir.resolve(".env"),"PRUEBA="+Instalacion.dotenv(value)+"\n");
                var result=Util.ejecutar(List.of("docker","compose","--progress","quiet","--project-name","lamontana-prueba-env","--project-directory",dir.toString(),"run","--rm","--no-deps","--pull","never","--entrypoint","printenv","comprobacion","PRUEBA"));
                if(!result.ok()||!result.salida().equals(value+"\n"))throw new AssertionError("Compose alteró una credencial sintética.");
            }
            System.out.println("OK: Compose conserva literalmente contraseñas y rutas con caracteres especiales.");
        }finally{try(var files=Files.walk(dir)){for(Path path:files.sorted(Comparator.reverseOrder()).toList())Files.delete(path);}}
    }
}
