//#region ENCABEZADO · PaginaWebService.java
/*
 * ========================================================================
 * ARCHIVO: PaginaWebService.java
 * ========================================================================
 * FUNCIÓN
 * Mantiene separado el borrador privado de la publicación web. Valida estructura e imágenes,
 * controla versiones y reintentos y publica únicamente el contenido habilitado.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] PaginaWebService(JdbcTemplate jdbc, AlmacenImagenWeb almacen, CatalogoService catalogo)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] Estado estado(String correo)
 * - [private] Estado leerEstado(Editor actor)
 * - [public] TarifasVidriera.Opciones opciones(String correo)
 * - [paquete] Borrador borrador()
 * - [private] Publicacion publicacionActual()
 * - [public] Estado guardar(Guardar input, String correo)
 * - [public] Revision revision(String correo)
 * - [private] Revision revisar(Borrador b)
 * - [public] Publicacion publicar(Publicar input, String correo)
 * - [public] Publico publico()
 * - [public] Editor editor(String correo)
 * - [public] long gestorOrigen(String correo)
 * - [paquete] void bloquear()
 *   Toma el bloqueo transaccional de PostgreSQL.
 * - [paquete] void version(Borrador b, long version)
 * - [paquete, static] void validarCarpeta(String carpeta)
 * - [private] void validarEstructura(Contenido c)
 * - [paquete, static] Contenido visibles(Contenido c)
 * - [paquete, static] Set<UUID> imagenes(Contenido c)
 * - [paquete] String huella(Object value)
 *   Calcula o prepara la huella SHA-256 del contenido.
 * - [paquete] <T> T reintento(UUID op, String tipo, long actor, String huella, Class<T> clase)
 * - [paquete] void registrar(UUID op, String tipo, long actor, String huella, Object respuesta)
 * - [paquete, static] ResponseStatusException error(HttpStatus status, String message)
 *   Construye un error HTTP controlado.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - PaginaWebService (clase).
 * - PaginaWebService.Borrador (record).
 * - PaginaWebService.Publicacion (record).
 * - PaginaWebService.Estado (record).
 * - PaginaWebService.Revision (record).
 * - PaginaWebService.Publico (record).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.web;

import static ar.com.lamontana.web.PaginaWebController.*;
import ar.com.lamontana.catalogo.CatalogoService;
import ar.com.lamontana.catalogo.TarifasVidriera;
import ar.com.lamontana.catalogo.TarifasVidriera.Precio;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PaginaWebService {
    private final JdbcTemplate jdbc;
    private final AlmacenImagenWeb almacen;
    private final CatalogoService catalogo;
    private final JsonMapper json=JsonMapper.builder().build();
    public PaginaWebService(JdbcTemplate jdbc,AlmacenImagenWeb almacen,CatalogoService catalogo){this.jdbc=jdbc;this.almacen=almacen;this.catalogo=catalogo;}
    public record Borrador(long version,Contenido contenido,String carpeta,Instant actualizadaEn){}
    public record Publicacion(UUID codigo,long numero,long versionBorrador,String autor,Instant publicadaEn){}
    public record Editor(long id, boolean puedePublicar, boolean puedeGestionarOrigen) {}
    public record Permisos(boolean publicar, boolean carpeta) {}
    public record Estado(Borrador borrador,Publicacion publicada,Map<UUID,Precio> precios,Permisos permisos){}
    public record Revision(long version,boolean publicable,List<String> pendientes,int fichasVisibles,int imagenes){}
    /** Deliberately excludes local folder, actor identity, draft and hidden cards. */
    public record Publico(boolean configurada,Long version,Instant publicadaEn,Contenido contenido,Map<UUID,Precio> precios){}

    @Transactional
    public Estado estado(String correo){return leerEstado(editor(correo));}
    private Estado leerEstado(Editor actor){
        // En READ COMMITTED, esta única lectura conserva el par borrador/publicación frente a un guardado concurrente.
        record Guardado(Borrador borrador, Publicacion publicacion) {}
        var guardado = jdbc.queryForObject("""
                SELECT b.version,b.contenido::text,b.carpeta,b.actualizada_en,p.codigo,p.numero,p.version_borrador,p.autor,p.publicada_en
                FROM lamontana.web_borrador b LEFT JOIN lamontana.web_publicacion p ON p.codigo=b.publicacion WHERE b.unica
                """, (r,n) -> new Guardado(leerBorrador(r), r.getObject("codigo")==null ? null : leerPublicacion(r)));
        var real = guardado.borrador();
        var visible = actor.puedeGestionarOrigen() ? real : new Borrador(real.version(), real.contenido(), "", real.actualizadaEn());
        return new Estado(visible, guardado.publicacion(), precios(real.contenido()), new Permisos(actor.puedePublicar(), actor.puedeGestionarOrigen()));
    }
    @Transactional
    public TarifasVidriera.Opciones opciones(String correo){editor(correo);return catalogo.opcionesVidriera();}
    private Map<UUID,Precio> precios(Contenido contenido){
        if(contenido.fichas().stream().noneMatch(f -> f.visible() && f.referenciaPrecio()!=null && !f.referenciaPrecio().isEmpty())) return Map.of();
        var opciones = new HashMap<String,TarifasVidriera.Opcion>();
        catalogo.opcionesVidriera().tarifas().forEach(o -> opciones.put(o.referencia(), o));
        var resultado = new LinkedHashMap<UUID,Precio>();
        for (var ficha : contenido.fichas()) {
            var opcion = opciones.get(ficha.referenciaPrecio());
            if (ficha.visible() && opcion != null) resultado.put(ficha.codigo(), opcion.porCantidad(ficha.cantidadReferencia()));
        }
        return resultado;
    }
    private Borrador leerBorrador(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Borrador(r.getLong("version"),json.readValue(r.getString("contenido"),Contenido.class),r.getString("carpeta"),r.getTimestamp("actualizada_en").toInstant());
    }
    private Publicacion leerPublicacion(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Publicacion(r.getObject("codigo",UUID.class),r.getLong("numero"),r.getLong("version_borrador"),r.getString("autor"),r.getTimestamp("publicada_en").toInstant());
    }
    Borrador borrador(){return jdbc.queryForObject("SELECT version,contenido::text,carpeta,actualizada_en FROM lamontana.web_borrador WHERE unica",(r,n)->leerBorrador(r));}
    private Publicacion publicacionActual(){var rows=jdbc.query("SELECT p.* FROM lamontana.web_publicacion p JOIN lamontana.web_borrador b ON p.codigo=b.publicacion WHERE b.unica",(r,n)->leerPublicacion(r));return rows.isEmpty()?null:rows.get(0);}
    @Transactional
    public Estado guardar(Guardar input,String correo){
        var actor = editor(correo);
        if (!actor.puedeGestionarOrigen() && input.carpeta()!=null && !input.carpeta().isEmpty())
            throw error(HttpStatus.FORBIDDEN,"Sólo el propietario o soporte habilitado pueden configurar la carpeta de origen.");
        bloquear();
        String huella = huella(input);
        if (reintento(input.operacion(),"GUARDAR",actor.id(),huella,Estado.class)!=null) return leerEstado(actor);
        var actual = borrador();
        version(actual,input.version());
        var contenido = completar(input.contenido(),actual.contenido());
        validarEstructura(contenido);
        if (contenido.logo()!=null && !contenido.logo().equals(actual.contenido().logo())) {
            var dimensiones=jdbc.queryForList("SELECT ancho::bigint*alto FROM lamontana.web_imagen WHERE codigo=?",Long.class,contenido.logo());
            if (dimensiones.isEmpty()) throw error(HttpStatus.BAD_REQUEST,"Elegí un logotipo de la biblioteca.");
            AlmacenImagenWeb.validarLogo(dimensiones.get(0));
        }
        String carpeta = actor.puedeGestionarOrigen() && input.carpeta()!=null ? input.carpeta() : actual.carpeta();
        validarCarpeta(carpeta);
        jdbc.update("UPDATE lamontana.web_borrador SET version=version+1,contenido=?::jsonb,carpeta=?,id_actor=?,actualizada_en=clock_timestamp() WHERE unica",json.writeValueAsString(contenido),carpeta,actor.id());
        var result = leerEstado(actor);
        registrar(input.operacion(),"GUARDAR",actor.id(),huella,new Estado(result.borrador(),result.publicada(),Map.of(),result.permisos()));
        return result;
    }
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Revision revision(String correo){editor(correo);return revisar(borrador());}
    private Revision revisar(Borrador b){
        var c=b.contenido();var problemas=new ArrayList<String>();
        if(c.nombre().isBlank())problemas.add("Completá el nombre público de la imprenta en Identidad.");
        if(c.titulo().isBlank())problemas.add("Completá el título de portada en Identidad.");
        if(c.logo()!=null&&c.logoAlt().isBlank())problemas.add("Describí el logotipo con un texto alternativo.");
        if(c.portada()!=null&&c.portadaAlt().isBlank())problemas.add("Describí la imagen de portada con un texto alternativo.");
        for(var f:c.fichas())if(f.visible()){
            if(f.nombre().isBlank())problemas.add("Una ficha visible necesita nombre. Completalo en Productos y servicios.");
            if(f.descripcion().isBlank())problemas.add("Completá la descripción de la ficha "+(f.nombre().isBlank()?"sin nombre":f.nombre())+".");
            if(f.imagenes().stream().anyMatch(i->i.alternativo().isBlank()))problemas.add("Completá los textos alternativos de las imágenes de "+f.nombre()+".");
        }
        return new Revision(b.version(),problemas.isEmpty(),List.copyOf(problemas),(int)c.fichas().stream().filter(Ficha::visible).count(),imagenes(visibles(c)).size());
    }
    @Transactional
    public Publicacion publicar(Publicar input,String correo){
        var editor = editor(correo);
        if (!editor.puedePublicar()) throw error(HttpStatus.FORBIDDEN,"Sólo el propietario activo puede publicar la página.");
        long actor=editor.id();bloquear();String huella=huella(input);
        var replay=reintento(input.operacion(),"PUBLICAR",actor,huella,Publicacion.class);if(replay!=null)return replay;
        if(!input.confirmado())throw error(HttpStatus.BAD_REQUEST,"Confirmá expresamente que revisaste el contenido público.");
        var b=borrador();version(b,input.version());validarEstructura(b.contenido());var revision=revisar(b);
        if(!revision.publicable())throw error(HttpStatus.CONFLICT,String.join(" ",revision.pendientes()));
        for(UUID imagen:imagenes(visibles(b.contenido())))jdbc.query("SELECT sha256_publico,sha256_miniatura FROM lamontana.web_imagen WHERE codigo=?",(org.springframework.jdbc.core.RowCallbackHandler)r->almacen.comprobar(imagen,r.getString(1),r.getString(2)),imagen);
        var anterior=publicacionActual();if(anterior!=null&&anterior.versionBorrador()==b.version()){
            registrar(input.operacion(),"PUBLICAR",actor,huella,anterior);return anterior;
        }
        UUID codigo=UUID.randomUUID();long numero=jdbc.queryForObject("SELECT coalesce(max(numero),0)+1 FROM lamontana.web_publicacion",Long.class);
        String autor=jdbc.queryForObject("SELECT nombre||' '||apellido FROM lamontana.usuario WHERE id_usuario=?",String.class,actor);
        Contenido contenido=visibles(b.contenido());
        jdbc.update("INSERT INTO lamontana.web_publicacion(codigo,numero,version_borrador,contenido,id_actor,autor) VALUES(?,?,?,?::jsonb,?,?)",codigo,numero,b.version(),json.writeValueAsString(contenido),actor,autor);
        for(UUID imagen:imagenes(contenido))jdbc.update("INSERT INTO lamontana.web_publicacion_imagen(publicacion,imagen) VALUES(?,?)",codigo,imagen);
        jdbc.update("UPDATE lamontana.web_borrador SET publicacion=? WHERE unica",codigo);
        var result=publicacionActual();registrar(input.operacion(),"PUBLICAR",actor,huella,result);return result;
    }
    @Transactional
    public Publico publico(){
        var rows=jdbc.query("SELECT p.numero,p.publicada_en,p.contenido::text FROM lamontana.web_publicacion p JOIN lamontana.web_borrador b ON p.codigo=b.publicacion WHERE b.unica",
                (r,n)->new Publico(true,r.getLong(1),r.getTimestamp(2).toInstant(),visibles(json.readValue(r.getString(3),Contenido.class)),Map.of()));
        if(rows.isEmpty()) return new Publico(false,null,null,null,Map.of());
        var page = rows.get(0);
        return new Publico(true,page.version(),page.publicadaEn(),page.contenido(),precios(page.contenido()));
    }
    public Editor editor(String correo){
        var rows=jdbc.query("""
                SELECT u.id_usuario, r.codigo='ADMIN_ADMIN' AND u.es_administrador_propietario AND NOT u.es_soporte AS propietario,
                    r.codigo='ADMIN_ADMIN' AS origen
                FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol)
                WHERE u.correo=? AND u.estado='ACTIVO' AND r.activo AND
                   ((r.codigo='EMPLEADO' AND NOT u.es_soporte) OR
                    (r.codigo='ADMIN_ADMIN' AND ((u.es_administrador_propietario AND NOT u.es_soporte) OR
                     (u.es_soporte AND lamontana.soporte_habilitado(u.id_usuario)))))
                """,(r,n)->new Editor(r.getLong(1),r.getBoolean("propietario"),r.getBoolean("origen")),correo);
        if(rows.isEmpty()) throw error(HttpStatus.FORBIDDEN,"Necesitás una cuenta activa con permiso de edición de la página.");
        return rows.get(0);
    }
    public long gestorOrigen(String correo){
        var actor=editor(correo);
        if(!actor.puedeGestionarOrigen()) throw error(HttpStatus.FORBIDDEN,"No tenés permiso para consultar la carpeta de origen.");
        return actor.id();
    }
    void bloquear(){jdbc.execute("SELECT pg_advisory_xact_lock(764020)");}
    void version(Borrador b,long version){if(b.version()!=version)throw error(HttpStatus.CONFLICT,"El borrador web cambió en otra pestaña. Consultá la versión guardada antes de volver a guardar o publicar; tus datos locales se conservan.");}
    static void validarCarpeta(String carpeta){if(carpeta==null||carpeta.length()>500||carpeta.startsWith("/")||carpeta.contains("\\")||carpeta.contains("\u0000")||Arrays.stream(carpeta.split("/",-1)).anyMatch(s->s.equals("..")||s.equals(".")))throw error(HttpStatus.BAD_REQUEST,"Elegí una subcarpeta dentro de la carpeta de imágenes autorizada.");}
    private void validarEstructura(Contenido c){
        if(new HashSet<>(c.secciones()).size()!=c.secciones().size()||!c.secciones().contains(Seccion.PORTADA))throw error(HttpStatus.BAD_REQUEST,"Las secciones no se repiten y deben incluir Portada.");
        var ids=new HashSet<UUID>();for(var f:c.fichas()){
            if(!ids.add(f.codigo()))throw error(HttpStatus.BAD_REQUEST,"Cada ficha debe tener su identificador propio.");
            if(f.servicio()!=null&&(f.tipo()!=TipoFicha.SERVICIO||!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.servicio WHERE codigo_publico=?)",Boolean.class,f.servicio()))))throw error(HttpStatus.BAD_REQUEST,"La referencia de servicio debe corresponder a un servicio operativo existente.");
            if(f.imagenes().stream().map(Imagen::codigo).distinct().count()!=f.imagenes().size())throw error(HttpStatus.BAD_REQUEST,"Una ficha no puede repetir la misma imagen.");
        }
        for(UUID imagen:imagenes(c))if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.web_imagen WHERE codigo=?)",Boolean.class,imagen)))throw error(HttpStatus.BAD_REQUEST,"Una imagen ya no está en la biblioteca. Importala antes de asignarla.");
    }
    private Contenido completar(Contenido entrada, Contenido anterior) {
        var previas = new HashMap<UUID,Ficha>();
        anterior.fichas().forEach(f -> previas.put(f.codigo(), f));
        Map<String,TarifasVidriera.Opcion> opciones = null;
        var fichas = new ArrayList<Ficha>();
        for (var f : entrada.fichas()) {
            var previa = previas.get(f.codigo());
            String anteriorRef = previa == null ? null : previa.referenciaPrecio();
            String ref = f.referenciaPrecio() == null ? anteriorRef : f.referenciaPrecio().strip();
            if (ref != null && ref.isEmpty()) ref = null;
            if (ref != null && (!ref.equals(anteriorRef) || !Objects.equals(f.servicio(), previa == null ? null : previa.servicio()))) {
                if (opciones == null) {
                    opciones = new HashMap<>();
                    for (var o : catalogo.opcionesVidriera().tarifas()) opciones.put(o.referencia(),o);
                }
                var opcion = opciones.get(ref);
                if (opcion == null) throw error(HttpStatus.BAD_REQUEST,"Elegí una variante de la revisión comercial vigente.");
                if (f.servicio()!=null && !f.servicio().equals(opcion.servicio())) throw error(HttpStatus.BAD_REQUEST,"La variante de precio debe corresponder al servicio vinculado a la ficha.");
            }
            Integer cantidad = f.cantidadReferencia();
            if (ref == null) cantidad = null;
            else if (cantidad == null && ref.equals(anteriorRef)) cantidad = previa.cantidadReferencia();
            fichas.add(new Ficha(f.codigo(),f.tipo(),f.nombre(),f.descripcion(),f.servicio(),f.imagenes(),f.orden(),f.visible(),ref,cantidad));
        }
        String whatsapp = entrada.whatsapp()==null ? anterior.whatsapp() : entrada.whatsapp();
        if (whatsapp!=null) {
            boolean vacio=whatsapp.isBlank();
            whatsapp=whatsapp.strip().replaceAll("[\\s().-]","");
            if(!vacio && !whatsapp.matches("\\+?[1-9][0-9]{6,14}")) throw error(HttpStatus.BAD_REQUEST,"Ingresá un WhatsApp válido con código de país o dejá el campo vacío.");
            if(vacio) whatsapp=null;
            else if(whatsapp.startsWith("+")) whatsapp=whatsapp.substring(1);
        }
        return new Contenido(entrada.nombre(),entrada.titulo(),entrada.descripcion(),entrada.logo(),entrada.logoAlt(),entrada.portada(),entrada.portadaAlt(),entrada.correo(),entrada.telefono(),entrada.direccion(),entrada.secciones(),List.copyOf(fichas),whatsapp);
    }
    static Contenido visibles(Contenido c){
        boolean contacto=c.secciones().contains(Seccion.CONTACTO);
        var visibles=c.fichas().stream().filter(f->f.visible()&&c.secciones().contains(Seccion.CATALOGO))
                .sorted(Comparator.comparingInt(Ficha::orden).thenComparing(f->f.codigo().toString())).toList();
        return new Contenido(c.nombre(),c.titulo(),c.descripcion(),c.logo(),c.logoAlt(),c.portada(),c.portadaAlt(),
                contacto?c.correo():"",contacto?c.telefono():"",contacto?c.direccion():"",c.secciones(),visibles,contacto?c.whatsapp():null);
    }
    static Set<UUID> imagenes(Contenido c){var ids=new HashSet<UUID>();if(c.logo()!=null)ids.add(c.logo());if(c.portada()!=null)ids.add(c.portada());c.fichas().forEach(f->f.imagenes().forEach(i->ids.add(i.codigo())));return ids;}
    String huella(Object value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsString(value).getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    <T>T reintento(UUID op,String tipo,long actor,String huella,Class<T> clase){var rows=jdbc.query("SELECT tipo,id_actor,huella,respuesta::text FROM lamontana.web_operacion WHERE codigo=?",(r,n)->{if(!tipo.equals(r.getString(1))||actor!=r.getLong(2)||!huella.equals(r.getString(3)))throw error(HttpStatus.CONFLICT,"Esa operación ya se utilizó con otros datos.");return json.readValue(r.getString(4),clase);},op);return rows.isEmpty()?null:rows.get(0);}
    void registrar(UUID op,String tipo,long actor,String huella,Object respuesta){jdbc.update("INSERT INTO lamontana.web_operacion(codigo,tipo,id_actor,huella,respuesta) VALUES(?,?,?,?,?::jsonb)",op,tipo,actor,huella,json.writeValueAsString(respuesta));}
    static ResponseStatusException error(HttpStatus status,String message){return new ResponseStatusException(status,message);}
}
