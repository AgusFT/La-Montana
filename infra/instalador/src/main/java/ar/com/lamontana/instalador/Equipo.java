package ar.com.lamontana.instalador;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

/** Operaciones de plataforma acotadas; no recibe comandos del navegador. */
final class Equipo {
    static final String DISTRO="LaMontana-Ubuntu";
    final boolean windows=System.getProperty("os.name").startsWith("Windows");
    final Paquete paquete;
    Equipo(Paquete paquete){this.paquete=paquete;}
    List<String> docker(String...args){var cmd=new ArrayList<String>();if(windows)cmd.addAll(List.of("wsl.exe","--distribution",DISTRO,"--user","root","--exec"));cmd.add("docker");cmd.addAll(List.of(args));return cmd;}
    Util.Resultado run(List<String> cmd){try{return Util.ejecutar(cmd);}catch(Exception e){return new Util.Resultado(127,"No se pudo ejecutar "+cmd.get(0)+". Verificá su instalación y permisos.");}}
    String rutaLinux(Path path) throws Exception {if(!windows)return path.toAbsolutePath().toString();var r=run(List.of("wsl.exe","-d",DISTRO,"-u","root","--exec","wslpath","-u",path.toAbsolutePath().toString()));if(!r.ok())throw new IOException("No se pudo traducir la ruta para WSL2.");return r.salida().strip();}
    List<Map<String,String>> diagnostico(){
        var rows=new ArrayList<Map<String,String>>();
        boolean supported;
        if(windows){var win=run(List.of("powershell.exe","-NoProfile","-NonInteractive","-Command","[Environment]::OSVersion.Version.Build"));supported=win.ok()&&win.salida().strip().matches("[0-9]+")&&Integer.parseInt(win.salida().strip())>=22000;var wsl=run(List.of("wsl.exe","--list","--verbose"));rows.add(row("wsl",wsl.ok()?"DETECTADO":"PENDIENTE",wsl.salida().replace("\0","")));}
        else{Properties os=new Properties();try{for(String line:Files.readAllLines(Path.of("/etc/os-release"))){String[] p=line.split("=",2);if(p.length==2)os.setProperty(p[0],p[1].replace("\"",""));}}catch(IOException ignored){}supported=os.getProperty("ID","").equals("ubuntu")&&os.getProperty("VERSION_ID","").equals("26.04");}
        supported&=Set.of("amd64","x86_64").contains(System.getProperty("os.arch"));
        rows.add(row("sistema",supported?"COMPATIBLE":"NO_VALIDADO",System.getProperty("os.name")+" / "+System.getProperty("os.arch")));
        var cli=run(docker("--version"));var daemon=run(docker("info","--format","{{.ServerVersion}}"));
        String state=daemon.ok()?"DISPONIBLE":!cli.ok()?"NO_ACCESIBLE":daemon.salida().toLowerCase(Locale.ROOT).contains("permission denied")?"SIN_PERMISOS":"DETENIDO_O_INACCESIBLE";
        rows.add(row("docker",state,daemon.ok()?"Docker Engine "+daemon.salida().strip():daemon.salida().strip()));
        var compose=run(docker("compose","version","--short"));rows.add(row("compose",compose.ok()?"DISPONIBLE":"PENDIENTE",compose.salida().strip()));
        try{paquete.verificar();rows.add(row("paquete",Boolean.parseBoolean(paquete.manifiesto.getProperty("offline.complete","false"))?"VERIFICADO":"SOLO_APP","Versión "+paquete.version()+"; integridad comprobada. "+(Boolean.parseBoolean(paquete.manifiesto.getProperty("offline.complete","false"))?"Dependencias incluidas.":"Paquete para pruebas con dependencias previamente instaladas; todavía no es un instalador offline completo.")));}catch(Exception e){rows.add(row("paquete","INCOMPLETO",e.getMessage()));}
        return rows;
    }
    static Map<String,String> row(String id,String estado,String detalle){return Map.of("id",id,"estado",estado,"detalle",detalle);}
    void dependencia(String accion,String via) throws Exception {
        if(!Set.of("docker","iniciar","wsl","ubuntu","navegador").contains(accion)||!Set.of("incluida","internet").contains(via))throw new IllegalArgumentException("Acción de dependencia no válida.");
        if(!windows&&Set.of("wsl","ubuntu").contains(accion))throw new IllegalArgumentException("Esta operación corresponde a Windows.");
        Path payload=null;
        if(!accion.equals("iniciar")){
            String key="dep."+(windows?"windows.":"ubuntu.")+accion;
            String relative=paquete.manifiesto.getProperty(key+".file","");String hash=paquete.manifiesto.getProperty(key+".sha256","");
            if(relative.isBlank()||!hash.matches("[a-f0-9]{64}"))throw new IOException("Este paquete no contiene la dependencia solicitada. Usá la instalación manual y verificá de nuevo.");
            if(via.equals("incluida"))payload=paquete.archivo(relative);
            else{
                URI uri=URI.create(paquete.manifiesto.getProperty(key+".url",""));if(!uri.getScheme().equals("https"))throw new IOException("No hay una descarga oficial HTTPS definida para esta dependencia.");
                payload=Files.createTempFile("lamontana-dependencia-",relative.substring(relative.lastIndexOf('.')));Util.privado(payload,false);
                var c=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).followRedirects(HttpClient.Redirect.NORMAL).build();var response=c.send(HttpRequest.newBuilder(uri).timeout(Duration.ofMinutes(30)).build(),HttpResponse.BodyHandlers.ofFile(payload));if(response.statusCode()!=200)throw new IOException("Falló la descarga oficial (HTTP "+response.statusCode()+").");
            }
            if(!Util.sha256(payload).equals(hash))throw new IOException("La dependencia no coincide con su SHA-256; no se ejecutó.");
        }
        Path script=script(windows?"dependencias.ps1":"dependencias.sh");
        var args=new ArrayList<String>();args.add(accion);args.add(payload==null?"":payload.toAbsolutePath().toString());
        elevar(script,args);
    }
    Path script(String name) throws IOException {Path dir=Files.createTempDirectory("lamontana-sistema-");Util.privado(dir,true);Path p=dir.resolve(name);try(var in=getClass().getResourceAsStream("/sistema/"+name)){Files.copy(Objects.requireNonNull(in),p);}Util.privado(p,false);return p;}
    void elevar(Path script,List<String> args) throws Exception {
        List<String> cmd;
        if(windows){
            // Solo literales PowerShell; comillas simples duplicadas y límites de argv preservados.
            var words=new ArrayList<String>();words.addAll(List.of("-NoProfile","-ExecutionPolicy","Bypass","-File",script.toString()));words.addAll(args);
            String argumentLine=String.join(" ",words.stream().map(Equipo::windowsArgument).toList());
            String command="$p=Start-Process -FilePath powershell.exe -Verb RunAs -Wait -PassThru -ArgumentList '"+argumentLine.replace("'","''")+"'; exit $p.ExitCode";
            cmd=List.of("powershell.exe","-NoProfile","-NonInteractive","-Command",command);
        }else{var list=new ArrayList<String>(List.of("pkexec","/bin/bash",script.toString()));list.addAll(args);cmd=list;}
        var result=Util.ejecutar(cmd,null,Duration.ofMinutes(40),null);
        if(result.codigo()==3010)throw new IOException("La dependencia requiere reiniciar Windows. Reiniciá y abrí el instalador desde el comienzo.");
        if(!result.ok())throw new IOException("La operación del sistema no terminó (código "+result.codigo()+"). Revisá el diálogo de permisos y volvé a verificar dependencias.");
    }
    static String windowsArgument(String s){if(s.indexOf('\n')>=0||s.indexOf('\r')>=0||s.indexOf('\0')>=0)throw new IllegalArgumentException("Argumento no válido.");return "\""+s.replaceAll("(\\\\*)\"","$1$1\\\\\"").replaceAll("(\\\\+)$","$1$1")+"\"";}
}
