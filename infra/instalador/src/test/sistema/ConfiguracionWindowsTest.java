import java.nio.file.*;
import java.util.*;

/** Ejecutable con Java 17 junto con las clases del supervisor; no inicia servicios. */
public class ConfiguracionWindowsTest {
    static Path root;
    static void check(boolean v,String message){if(!v)throw new AssertionError(message);}
    static void write(Path file,Properties p)throws Exception{try(var w=Files.newBufferedWriter(file)){p.store(w,null);}}
    static Object supervisor(Path data)throws Exception{
        var c=SupervisorWindows.class.getDeclaredConstructor(Path.class,Path.class);c.setAccessible(true);return c.newInstance(root.resolve("Programa con eñe"),data);
    }
    static void invoke(Object target,String name)throws Exception{var m=SupervisorWindows.class.getDeclaredMethod(name);m.setAccessible(true);m.invoke(target);}
    public static void main(String[] args)throws Exception{
        root=Files.createTempDirectory("config-windows-");
        try{
            Properties cfg=new Properties();cfg.putAll(Map.of("modo","STANDARD","bind","127.0.0.1","webPuerto","18080","controlPuerto","18081","pgPuerto","18082","clamPuerto","18083","smtpPruebaPuerto","1025","buzonPuerto","8025","puertoInternoWeb","18086"));
            cfg.putAll(Map.of("token","t".repeat(32),"dbPassword","p".repeat(32),"smtpHost","smtp.example.test","smtpUser","usuario","smtpPassword","privado","smtpFrom","correo@example.test","smtpPuerto","587","smtpTls","true"));
            Path file=root.resolve("instalacion.properties");write(file,cfg);
            check(SupervisorWindows.Config.leer(file).smtpConfigurado(),"Conservar SMTP anterior");
            cfg.setProperty("correoModo","LOCAL");write(file,cfg);var local=SupervisorWindows.Config.leer(file);
            check(local.correoLocal()&&local.smtpHost().equals("127.0.0.1")&&local.smtpPuerto()==1025&&!local.smtpTls()&&local.smtpUser().isEmpty()&&local.smtpPassword().isEmpty(),"Modo local aislado de credenciales reales");
            cfg.setProperty("correoModo","NINGUNO");write(file,cfg);check(!SupervisorWindows.Config.leer(file).smtpConfigurado(),"Desactivar correo explícitamente");
            cfg.setProperty("correoModo","REAL");write(file,cfg);check(SupervisorWindows.Config.leer(file).smtpPassword().equals("privado"),"Conservar credenciales al volver a real");
            cfg.setProperty("correoModo","INVALIDO");write(file,cfg);try{SupervisorWindows.Config.leer(file);throw new AssertionError("Modo inválido aceptado");}catch(java.io.IOException expected){}
            for(String phase:List.of("RECUPERANDO","INTENTANDO","PREPARADA","SALUDABLE","RECUPERADA")){
                Path data=Files.createDirectory(root.resolve(phase));String id=UUID.randomUUID().toString();
                Files.writeString(data.resolve("instalacion.properties"),"candidata");Files.writeString(data.resolve("configuracion-anterior.properties"),"anterior");Files.writeString(data.resolve("configuracion-pausa"),id);
                Properties journal=new Properties();journal.putAll(Map.of("id",id,"fase",phase));write(data.resolve("configuracion-pendiente.properties"),journal);
                Object sup=supervisor(data);invoke(sup,"recuperarConfiguracion");
                boolean rollback=List.of("RECUPERANDO","INTENTANDO").contains(phase);
                check(Files.readString(data.resolve("instalacion.properties")).equals(rollback?"anterior":"candidata"),"Recuperar corte en "+phase);
                invoke(sup,"confirmarConfiguracion");
                check(!Files.exists(data.resolve("configuracion-pausa"))&&!Files.exists(data.resolve("configuracion-pendiente.properties")),"Liberar pausa tras salud");
                String result=Files.readString(data.resolve("configuracion-resultado.properties"));check(result.contains(id)&&result.contains(rollback||phase.equals("RECUPERADA")?"RECUPERADA":"COMPLETADA"),"Resultado durable");
            }
            System.out.println("Modos de correo y cinco puntos de recuperación verificados");
        }finally{try(var paths=Files.walk(root)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
    }
}
