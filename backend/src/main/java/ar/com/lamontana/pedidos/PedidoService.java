//#region ENCABEZADO · PedidoService.java
/*
 * ========================================================================
 * ARCHIVO: PedidoService.java
 * ========================================================================
 * FUNCIÓN
 * Revalida cotización, PDF, dinero y entrega antes de confirmar un pedido y reservar su capacidad.
 * Conserva la versión efectiva del trabajo y controla acceso, consultas y reintentos.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] PedidoService(JdbcTemplate jdbc, CotizacionService cotizaciones,
 *   OfertaOperativaService operativa, CatalogoService catalogo, EvaluadorFinanciero financiero,
 *   CoberturaPagos cobertura, EvaluadorFranjas franjas, ArchivosPrivados privados,
 *   OrganizacionService organizacion)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] Revision revisar(UUID quote, String correo)
 * - [public] Revision revisarCorreccion(UUID quote, long pedido, String correo)
 * - [private] Revision evaluar(CotizacionService.Detalle q)
 * - [private] Revision evaluar(CotizacionService.Detalle q, Long excluirPedido)
 * - [private] Franja disponible(CotizacionService.Oferta o, EntregaRepositorio.Entrega e,
 *   EvaluadorCalendario.Simulacion estimacion, Instant ahora, OfertaOperativaService.Sucursal
 *   sucursalActual, Long excluirPedido)
 * - [private] int ocupadas(Modalidad modo, UUID dest, UUID branch, EvaluadorFranjas.Ventana v,
 *   Long excluirPedido)
 * - [public] Detalle confirmar(UUID quote, PedidoController.Confirmar in, String correo)
 * - [private] List<Pdf> archivos(long quote)
 * - [public] Detalle detalle(UUID codigo, String correo, boolean interno)
 * - [public] ResumenCliente resumenCliente(String correo)
 * - [public] Pagina listar(UUID branch, int pagina, String estado, String correo)
 * - [private] boolean esCorreccion(UUID quote)
 * - [private] UUID vinculado(UUID quote)
 * - [private] Actor actor(String correo, boolean interno)
 * - [private] void bloquear()
 *   Toma el bloqueo transaccional de PostgreSQL.
 * - [private] void texto(String texto)
 * - [private] String huella(Object v)
 *   Calcula o prepara la huella SHA-256 del contenido.
 * - [private] ResponseStatusException conflicto(String msg)
 * - [private] ResponseStatusException error(HttpStatus status, String msg)
 *   Construye un error HTTP controlado.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - PedidoService (clase).
 * - PedidoService.Pdf (record).
 * - PedidoService.Franja (record).
 * - PedidoService.Condiciones (record).
 * - PedidoService.Revision (record).
 * - PedidoService.Evento (record).
 * - PedidoService.Detalle (record).
 * - PedidoService.Resumen (record).
 * - PedidoService.Pagina (record).
 * - PedidoService.ResumenCliente (record).
 * - PedidoService.Actor (record).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.pedidos;

import ar.com.lamontana.archivos.ArchivosPrivados;
import ar.com.lamontana.catalogo.CatalogoService;
import ar.com.lamontana.configuracion.*;
import ar.com.lamontana.cotizaciones.CotizacionService;
import ar.com.lamontana.organizacion.OrganizacionService;
import ar.com.lamontana.pagos.CoberturaPagos;
import static ar.com.lamontana.configuracion.EntregaConfiguracionController.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PedidoService {
 private final JdbcTemplate jdbc;
 private final CotizacionService cotizaciones;
 private final OfertaOperativaService operativa;
 private final CatalogoService catalogo;
 private final EvaluadorFinanciero financiero;
 private final CoberturaPagos cobertura;
 private final EvaluadorFranjas franjas;
 private final ArchivosPrivados privados;
 private final OrganizacionService organizacion;
 private final ar.com.lamontana.pagos.CobroPedidoService cobro;
 private final Clock clock=Clock.systemUTC();
 private final JsonMapper json=JsonMapper.builder().build();
 public PedidoService(JdbcTemplate jdbc,CotizacionService cotizaciones,OfertaOperativaService operativa,CatalogoService catalogo,EvaluadorFinanciero financiero,CoberturaPagos cobertura,EvaluadorFranjas franjas,ArchivosPrivados privados,OrganizacionService organizacion,ar.com.lamontana.pagos.CobroPedidoService cobro){this.jdbc=jdbc;this.cotizaciones=cotizaciones;this.operativa=operativa;this.catalogo=catalogo;this.financiero=financiero;this.cobertura=cobertura;this.franjas=franjas;this.privados=privados;this.organizacion=organizacion;this.cobro=cobro;}
 public record Pdf(UUID item,UUID archivo,String nombre,String sha256,long bytes,int paginas,Instant aceptadaEn){}
 public record Franja(Modalidad modalidad,UUID destino,UUID origen,String nombre,String zonaHoraria,LocalDate fecha,String apertura,String cierre,Instant desde,Instant hasta,int cupoConfigurado,int plazasLibres,String costo){}
 public record Condiciones(CotizacionService.Condiciones cotizadas,EvaluadorFinanciero.Simulacion actuales,boolean revisionHumana){}
 public record Revision(UUID pedido,long version,UUID configuracion,long numeroConfiguracion,String huella,boolean habilitada,List<String> bloqueos,Condiciones condiciones,Franja franja,List<Pdf> archivos){}
 public record Evento(String estado,String motivo,Instant fecha,String accion,String actor){}
 public record Detalle(UUID codigoPublico,long numero,UUID cotizacion,String estado,Instant confirmadaEn,Instant aprobadaEn,UUID configuracion,long numeroConfiguracion,CotizacionService.Oferta oferta,Condiciones condiciones,Franja reserva,PedidoController.Contacto contacto,List<Pdf> archivos,List<Evento> historial,long version,String estadoReserva,Instant finalizadaEn,String estadoLogistico,boolean retiroConTraslado,ar.com.lamontana.pagos.CobroPedidoService.Vista cobro,String nombreInvitado,String nombreRepartidor){}
 public record MovimientoReciente(String accion,Instant fecha,String actor){}
 public record Resumen(UUID codigoPublico,long numero,String estado,Instant confirmadaEn,String sucursal,String total,Modalidad modalidad,String estadoLogistico,String destino,boolean retiroConTraslado,long version,String situacionOperativa,Instant situacionDesde,MovimientoReciente ultimoMovimiento,String accionEntrega,String nombreInvitado){}
 public record Pagina(List<Resumen> elementos,long total,int pagina,boolean puedeGestionarEntregas){}
 public record ResumenCliente(long total,Pagina activos,Detalle actual){}
 private record Actor(long id,String rol){}
 private static final String RUTA_DESPACHO_HABILITADA="""
  NOT EXISTS (
   SELECT 1 FROM lamontana.reserva_entrega r
   WHERE r.id_pedido=p.id_pedido AND r.estado='ACTIVA' AND r.modalidad='RETIRO_PUNTO_ENTREGA'
   AND NOT (
    (r.id_version_red_punto IS NOT NULL AND EXISTS (SELECT 1 FROM lamontana.version_red_punto v JOIN lamontana.punto_entrega pt USING(id_punto_entrega),jsonb_array_elements(v.definicion->'sucursales') origen_red WHERE v.id_version_red_punto=r.id_version_red_punto AND pt.codigo_publico=r.destino_publico AND (origen_red->>'sucursal')::uuid=r.origen_publico AND (origen_red->>'habilitado')::boolean))
    OR (r.id_version_red_punto IS NULL AND EXISTS (
    SELECT 1 FROM lamontana.configuracion_punto_entrega ruta
    JOIN lamontana.punto_entrega punto USING(id_punto_entrega)
    JOIN lamontana.sucursal origen ON origen.id_sucursal=ruta.id_sucursal
    WHERE ruta.id_configuracion_version=p.id_configuracion_version AND ruta.habilitado
      AND origen.id_sucursal=p.id_sucursal AND origen.codigo_publico=r.origen_publico
      AND punto.codigo_publico=r.destino_publico
   ))
   )
  )
  """;

 public boolean rutaDespachoHabilitada(long pedido){
  return Boolean.TRUE.equals(jdbc.queryForObject(
   "SELECT "+RUTA_DESPACHO_HABILITADA+" FROM lamontana.pedido_actual p WHERE p.id_pedido=?",Boolean.class,pedido));
 }

 @Transactional public Revision revisar(UUID quote,String correo){bloquear();actor(correo,false);return revisarPreparado(cotizaciones.detalle(quote,correo));}
 public Revision revisarPreparado(CotizacionService.Detalle q){var vinculo=vinculado(q.codigoPublico());return vinculo==null?evaluar(q):new Revision(vinculo,q.version(),null,0,null,false,List.of(),null,null,List.of());}
 @Transactional public Revision revisarCorreccion(UUID quote,long pedido,String correo){bloquear();actor(correo,false);return evaluar(cotizaciones.detalle(quote,correo),pedido);}
 private Revision evaluar(CotizacionService.Detalle q){return evaluar(q,null);}
 private Revision evaluar(CotizacionService.Detalle q,Long excluirPedido){
  if(q.estado().equals("CONFIRMADA"))return new Revision(vinculado(q.codigoPublico()),q.version(),null,0,null,false,List.of(),null,null,List.of());
  if(!q.estado().equals("VIGENTE")||!clock.instant().isBefore(q.vigenteHasta()))throw conflicto("La cotización ya no está vigente. Conservá los pagos y solicitá una nueva oferta para continuar.");
  catalogo.reconciliarProgramaciones();var c=operativa.leer();var b=c.configuracion();
  var o=q.oferta();if(!cotizaciones.puntoVigente(o))throw conflicto("Cambió la red del punto de entrega. Actualizá entrega y total antes de confirmar; los pagos registrados se conservan.");var branch=o.sucursal().codigoPublico();
  if(b==null||c.sucursales().stream().noneMatch(s->s.codigoPublico().equals(branch)))throw conflicto("La sucursal no está disponible para confirmar este trabajo.");
  if(o.origenGlobal()&&o.modalidad()==Modalidad.ENVIO_DOMICILIO&&!branch.equals(b.entrega().casaMatriz()))
   throw conflicto("Cambió la casa matriz. Actualizá entrega y condiciones antes de confirmar.");
  int minPreparacion=0;
  for(var item:o.items()){
   var t=item.trabajo();
   if(c.opciones().stream().noneMatch(x->x.sucursal().equals(branch)&&x.servicio().equals(t.servicio())&&x.formato().equals(t.formato())&&x.papel().equals(t.papel())&&x.color()==t.color()&&(!t.dobleFaz()||x.dobleFaz())&&x.terminaciones().containsAll(t.terminaciones())))throw conflicto("Un servicio, papel o capacidad ya no está disponible. Revisá el trabajo con la imprenta; el precio guardado no se modificó.");
   minPreparacion=Math.max(minPreparacion,item.precio().minimoPreparacionMinutos());
   for(var servicio:c.catalogo().actual().servicios())if(servicio.servicio().equals(t.servicio())||t.terminaciones().contains(servicio.servicio()))minPreparacion=Math.max(minPreparacion,servicio.preparacionMinutos());
  }
  Instant ahora=clock.instant();boolean mostrador=!o.origenGlobal()&&Boolean.TRUE.equals(jdbc.queryForObject("""
   SELECT EXISTS(SELECT 1 FROM lamontana.cotizacion ct JOIN lamontana.preparacion_cliente pc ON pc.id_preparacion=ct.id_preparacion_interna
   WHERE ct.id_cotizacion=? AND pc.nombre_invitado IS NOT NULL)
   """,Boolean.class,q.numero()));
  var estimacion=operativa.calcularEntrega(c,new SimularEntrega(b.version(),o.origenGlobal()&&o.modalidad()==Modalidad.RETIRO_SUCURSAL?o.entrega().destinoSucursal().sucursal():branch,o.modalidad(),ahora,o.punto(),o.direccion()==null?null:o.direccion().territorio()),minPreparacion,mostrador,branch);
  var franja=disponible(o,b.entrega(),estimacion,ahora,c.sucursales().stream().filter(s->s.codigoPublico().equals(o.origenGlobal()&&o.modalidad()==Modalidad.RETIRO_SUCURSAL?o.entrega().destinoSucursal().sucursal():branch)).findFirst().orElseThrow(),excluirPedido);
  var fin=financiero.evaluar(b.modelo(),b.criterio(),b.pagos(),b.version(),new BigDecimal(o.total()),o.items().stream().mapToInt(x->x.precio().carillas()).sum());
  var condiciones=new Condiciones(o.condiciones(),fin,o.condiciones().revisionHumana()||fin.revisionHumana());
  var bloqueos=new ArrayList<String>();if(q.aceptadaEn()==null)bloqueos.add("Aceptá primero los importes y condiciones de la cotización.");
  var files=archivos(q.numero());for(var i:o.items())if(files.stream().noneMatch(f->f.item().equals(i.codigoPublico())))bloqueos.add("Falta un PDF válido y analizado: "+i.documento().nombre()+".");
  // La disponibilidad numérica puede variar sin cambiar las condiciones aceptadas. El
  // instante de la consulta tampoco es parte del consentimiento: sí lo son fecha/franja y PDF.
  var terms=new Franja(franja.modalidad(),franja.destino(),franja.origen(),franja.nombre(),franja.zonaHoraria(),franja.fecha(),franja.apertura(),franja.cierre(),franja.desde(),franja.hasta(),franja.cupoConfigurado(),0,franja.costo());
  String hash=huella(List.of(q.codigoPublico(),q.version(),b.codigoPublico(),condiciones,terms,files));
  return new Revision(null,q.version(),b.codigoPublico(),b.numero(),hash,bloqueos.isEmpty(),List.copyOf(bloqueos),condiciones,franja,files);
 }
 private Franja disponible(CotizacionService.Oferta o,EntregaRepositorio.Entrega e,EvaluadorCalendario.Simulacion estimacion,Instant ahora,OfertaOperativaService.Sucursal sucursalActual,Long excluirPedido){
  UUID branch=o.sucursal().codigoPublico(),dest;String zona,nombre;List<PuntoEntregaController.Franja> slots;
  if(o.modalidad()==Modalidad.RETIRO_SUCURSAL){UUID retiro=o.origenGlobal()?o.entrega().destinoSucursal().sucursal():branch;var h=e.horariosPorSucursal().stream().filter(x->x.sucursal().equals(retiro)).findFirst().orElseThrow();dest=retiro;zona=h.zonaHoraria();slots=h.franjasRetiro();nombre=sucursalActual.nombre()+" · "+sucursalActual.direccion();}
  else if(o.modalidad()==Modalidad.RETIRO_PUNTO_ENTREGA){
   var p=e.puntos().stream().filter(x->x.codigoPublico().equals(o.punto())).findFirst()
    .orElseThrow(()->conflicto("El punto ya no pertenece a la configuración vigente."));
   var ruta=p.sucursales().stream().filter(x->x.habilitado()&&x.sucursal().equals(branch)).findFirst()
    .orElseThrow(()->conflicto("El punto ya no tiene una ruta habilitada desde la sucursal del pedido."));
   dest=p.codigoPublico();zona=p.zonaHoraria();slots=ruta.franjas();nombre=p.nombre()+" · "+p.calle()+" "+p.numero()+", "+p.localidad()+", "+p.provincia();
  }
  else{var d=estimacion.destinoZona();var z=e.zonas().stream().filter(x->x.codigoPublico().equals(d.zona())).findFirst().orElseThrow();dest=z.codigoPublico();zona=z.zonaHoraria();slots=z.franjas();nombre=o.destino();}
  var v=franjas.siguiente(estimacion.disponibleDesde(),zona,slots,EvaluadorCalendario.limite(ahora,zona),w->ocupadas(o.modalidad(),dest,branch,w,excluirPedido)<w.cupoConfigurado());
  return new Franja(o.modalidad(),dest,branch,nombre,zona,v.fecha(),v.apertura(),v.cierre(),v.desde(),v.hasta(),v.cupoConfigurado(),v.cupoConfigurado()-ocupadas(o.modalidad(),dest,branch,v,excluirPedido),o.costoEntrega());
 }
 private int ocupadas(Modalidad modo,UUID dest,UUID branch,EvaluadorFranjas.Ventana v,Long excluirPedido){return jdbc.queryForObject("SELECT lamontana.reservas_ocupadas(?,?,?,?::date,?::time,?::time,?,?,?)",Integer.class,modo.name(),dest,branch,v.fecha().toString(),v.apertura(),v.cierre(),Timestamp.from(v.desde()),Timestamp.from(v.hasta()),excluirPedido);}
 @Transactional public Detalle confirmar(UUID quote,PedidoController.Confirmar in,String correo){
  bloquear();var a=actor(correo,false);return confirmar(cotizaciones.detalle(quote,correo),in,correo,a.id(),a,false);
 }
 @Transactional public Detalle confirmarPreparado(CotizacionService.Detalle q,PedidoController.Confirmar in,
   ar.com.lamontana.cotizaciones.PreparacionClienteStore.Datos preparacion,String correo){
  bloquear();
  if(preparacion.operador()==null)return confirmar(q,in,correo,preparacion.usuario(),actor(correo,false),false);
  var autor=actor(correo,true);
  organizacion.exigirPermiso(correo,"CREAR_PEDIDOS");
  organizacion.sucursalAutorizada(correo,q.oferta().sucursal().codigoPublico());
  if(autor.id()!=preparacion.actor())throw error(HttpStatus.FORBIDDEN,"El trabajo no pertenece a tu cuenta.");
  return confirmar(q,in,correo,preparacion.usuario(),autor,true);
 }
 private Detalle confirmar(CotizacionService.Detalle q,PedidoController.Confirmar in,String correo,long propietario,Actor a,boolean interno){
  UUID quote=q.codigoPublico();if(esCorreccion(quote))throw conflicto("Esta oferta pertenece a una corrección. Respondé desde el pedido existente; no crea otro pedido.");String command=huella(List.of(quote,in));
  var old=jdbc.query("SELECT p.codigo_publico,h.id_actor,h.huella FROM lamontana.historial_estado_pedido h JOIN lamontana.pedido p USING(id_pedido) WHERE h.id_operacion=?",(r,n)->new Object[]{r.getObject(1,UUID.class),r.getLong(2),r.getString(3)},in.operacion());
  if(!old.isEmpty()){var r=old.get(0);if(a.id()!=(long)r[1]||!command.equals(r[2]))throw conflicto("La operación ya se utilizó con otros datos.");return detalle((UUID)r[0],correo,interno);}
  if(!in.condicionesAceptadas())throw error(HttpStatus.BAD_REQUEST,"Revisá y aceptá las condiciones finales.");
  var revision=evaluar(q);if(revision.pedido()!=null)throw conflicto("Esta cotización ya tiene un pedido. Consultá el resultado guardado.");
  if(!revision.habilitada())throw conflicto(String.join(" ",revision.bloqueos()));
  if(q.version()!=in.version()||!revision.huella().equals(in.huella()))throw conflicto("Cambiaron los PDF, las condiciones o la franja disponible. Actualizá la revisión final y aceptá sus datos antes de confirmar.");
  boolean domicilio=q.oferta().modalidad()==Modalidad.ENVIO_DOMICILIO;
  if(domicilio!=(in.contacto()!=null))throw error(HttpStatus.BAD_REQUEST,"Indicá receptor y teléfono sólo para envío a domicilio.");
  if(in.contacto()!=null){texto(in.contacto().receptor());texto(in.contacto().telefono());if((!in.contacto().telefono().matches("[+0-9 ()-]{6,40}")||in.contacto().telefono().chars().filter(Character::isDigit).count()<6))throw error(HttpStatus.BAD_REQUEST,"Ingresá un teléfono de contacto válido.");}
  for(var f:revision.archivos())try{privados.original(f.archivo(),f.sha256(),f.bytes());}catch(java.io.IOException ex){throw conflicto("No se pudo verificar la integridad de un PDF. Volvé a cargarlo antes de confirmar.");}
  Instant now=clock.instant();if(!now.isBefore(q.vigenteHasta()))throw conflicto("La cotización venció durante la revisión. Solicitá una nueva oferta; el dinero se conserva.");
  boolean anticipoCubierto=cobertura.cubre(q.numero(),revision.condiciones().cotizadas().pagoPrevioRequerido(),revision.condiciones().cotizadas().senaRequerida(),revision.condiciones().cotizadas().mediosAcreditacion())
   &&cobertura.cubre(q.numero(),revision.condiciones().actuales().pagoPrevioRequerido(),revision.condiciones().actuales().senaRequerida(),revision.condiciones().actuales().mediosAcreditacion());
  boolean aprobado=!revision.condiciones().revisionHumana()&&anticipoCubierto;
  UUID codigo=UUID.randomUUID();String estado=aprobado?"APROBADO":"PENDIENTE_REVISION";
  long id=jdbc.queryForObject("""
   INSERT INTO lamontana.pedido(codigo_publico,id_cotizacion,id_usuario_creador,id_sucursal,id_configuracion_version,estado,modo_aprobacion,confirmada_en,aprobada_en,total,condiciones_finales,receptor,telefono)
   SELECT ?,c.id_cotizacion,c.id_usuario_creador,c.id_sucursal,(SELECT id_configuracion_version FROM lamontana.configuracion_version WHERE codigo_publico=?),?,?,?,?,?,?::jsonb,?,?
   FROM lamontana.cotizacion c WHERE c.codigo_publico=? RETURNING id_pedido
   """,Long.class,codigo,revision.configuracion(),estado,revision.condiciones().revisionHumana()?"HUMANA":"AUTOMATICA",Timestamp.from(now),aprobado?Timestamp.from(now):null,new BigDecimal(q.oferta().total()),json.writeValueAsString(revision.condiciones()),in.contacto()==null?null:in.contacto().receptor().strip(),in.contacto()==null?null:in.contacto().telefono().strip(),quote);
  for(var f:revision.archivos()){
   ar.com.lamontana.archivos.RegistroEnvioPdf.registrar(jdbc,f.archivo(),propietario,in.operacion(),f.sha256());
   jdbc.update("INSERT INTO lamontana.pedido_item(id_pedido,id_cotizacion_item,id_archivo_almacenado,id_aceptacion_vista_previa) SELECT ?,ci.id_cotizacion_item,a.id_archivo_almacenado,v.id_aceptacion_vista_previa FROM lamontana.cotizacion_item ci,lamontana.archivo_almacenado a JOIN lamontana.aceptacion_vista_previa v USING(id_archivo_almacenado) WHERE ci.codigo_publico=? AND a.codigo_publico=?",id,f.item(),f.archivo());
  }
  var f=revision.franja();jdbc.update("INSERT INTO lamontana.reserva_entrega(id_pedido,modalidad,destino_publico,origen_publico,nombre_destino,zona_horaria,fecha_local,apertura,cierre,franja_desde,franja_hasta,cupo_confirmado,costo,id_version_red_punto) VALUES (?,?,?,?,?,?,?::date,?::time,?::time,?,?,?,?,?)",id,f.modalidad().name(),f.destino(),f.origen(),f.nombre(),f.zonaHoraria(),f.fecha().toString(),f.apertura(),f.cierre(),Timestamp.from(f.desde()),Timestamp.from(f.hasta()),f.cupoConfigurado(),new BigDecimal(f.costo()),f.modalidad()==Modalidad.RETIRO_PUNTO_ENTREGA?new RedPuntosRepositorio(jdbc).idRevision(f.destino()):null);
  jdbc.update("INSERT INTO lamontana.historial_estado_pedido(id_pedido,id_actor,id_operacion,huella,estado_destino,motivo,fecha) VALUES (?,?,?,?,?,?,?)",id,a.id(),in.operacion(),command,estado,!anticipoCubierto?"Pedido creado con PDF privado validado; pendiente de acreditar y aplicar la condición económica antes de aprobar y producir.":revision.condiciones().revisionHumana()?(a.id()==propietario?"Pedido confirmado por el cliente; pendiente de revisión humana.":"Pedido creado desde la imprenta para el cliente; pendiente de revisión humana."):"Pedido confirmado; aprobado condicionalmente tras controles técnicos y económicos. Producción todavía no iniciada.",Timestamp.from(now));
  jdbc.update("UPDATE lamontana.cotizacion SET estado='CONFIRMADA',confirmada_en=?,id_configuracion_confirmacion=(SELECT id_configuracion_version FROM lamontana.configuracion_version WHERE codigo_publico=?),version=version+1 WHERE codigo_publico=?",Timestamp.from(now),revision.configuracion(),quote);
  cobro.iniciar(id,revision.condiciones().actuales().politicaArchivos(),now);
  return detalle(codigo,correo,interno);
 }
 private List<Pdf> archivos(long quote){return jdbc.query("""
  SELECT ci.codigo_publico AS item,a.codigo_publico AS archivo,a.nombre_original,a.sha256,a.cantidad_bytes,a.cantidad_paginas,CASE WHEN v.tipo_registro='VISTA_PREVIA' THEN v.fecha END
  FROM lamontana.cotizacion_item ci JOIN lamontana.archivo_trabajo t USING(id_cotizacion_item)
  JOIN lamontana.archivo_almacenado a USING(id_archivo_almacenado) LEFT JOIN lamontana.aceptacion_vista_previa v USING(id_archivo_almacenado)
  WHERE ci.id_cotizacion=? AND t.activo AND a.estado='VALIDO' AND a.finalidad='TRABAJO'
  AND a.cantidad_paginas=ci.cantidad_paginas_declaradas AND (v.id_aceptacion_vista_previa IS NULL OR a.sha256=v.sha256)
  AND (SELECT count(*) FROM lamontana.validacion_archivo va WHERE va.id_archivo_almacenado=a.id_archivo_almacenado AND va.resultado='ACEPTADO')=2 ORDER BY ci.orden
  """,(r,n)->new Pdf(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3),r.getString(4),r.getLong(5),r.getInt(6),r.getTimestamp(7)==null?null:r.getTimestamp(7).toInstant()),quote);}
 @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ) public Detalle detalle(UUID codigo,String correo,boolean interno){
  return detalle(codigo,correo,interno,false,null);
 }
 public Detalle detalleRetiroSucursal(UUID codigo,UUID sucursal,String correo){
  organizacion.exigirPermiso(correo,"GESTIONAR_ENTREGAS");
  organizacion.sucursalAutorizada(correo,sucursal);
  return detalle(codigo,correo,true,false,sucursal);
 }
 public Detalle detalleReparto(UUID codigo,String correo){
  boolean asignado=Boolean.TRUE.equals(jdbc.queryForObject("""
   SELECT EXISTS(SELECT 1 FROM lamontana.recorrido_reparto rr
    JOIN lamontana.recorrido_reparto_pedido rp USING(id_recorrido)
    JOIN lamontana.pedido p USING(id_pedido)
    JOIN lamontana.usuario u ON u.id_usuario=rr.id_repartidor
    JOIN lamontana.cuenta_repartidor cr USING(id_usuario)
    WHERE u.correo=? AND u.estado='ACTIVO' AND cr.activa
      AND rr.estado='EN_REPARTO' AND p.codigo_publico=?)
   """,Boolean.class,correo,codigo));
  if(!asignado)throw error(HttpStatus.FORBIDDEN,"Este pedido no pertenece a tus recorridos activos.");
  return detalle(codigo,correo,true,true,null);
 }
 private Detalle detalle(UUID codigo,String correo,boolean interno,boolean reparto,UUID retiro){
  if(interno)ar.com.lamontana.puntos.CuentaPuntoAcceso.pedido(jdbc,correo,codigo);
  var a=actor(correo,interno);var rows=jdbc.query("SELECT p.*,c.codigo_publico AS cotizacion,c.oferta,pc.nombre_invitado,s.codigo_publico AS sucursal,v.codigo_publico AS config,v.numero_version FROM lamontana.pedido_actual p JOIN lamontana.cotizacion c USING(id_cotizacion) LEFT JOIN lamontana.preparacion_cliente pc ON pc.id_preparacion=c.id_preparacion_interna JOIN lamontana.sucursal s ON s.id_sucursal=p.id_sucursal JOIN lamontana.configuracion_version v ON v.id_configuracion_version=p.id_configuracion_version WHERE p.codigo_publico=? AND (? OR p.id_usuario_creador=?)",(r,n)->{
   if(interno&&!reparto&&retiro==null&&!a.rol().equals("ADMIN_ADMIN"))organizacion.sucursalAutorizada(correo,r.getObject("sucursal",UUID.class));long id=r.getLong("id_pedido");
   var reserva=jdbc.queryForObject("SELECT * FROM lamontana.reserva_entrega WHERE id_pedido=? ORDER BY id_reserva_entrega DESC LIMIT 1",(rs,nr)->new Franja(Modalidad.valueOf(rs.getString("modalidad")),rs.getObject("destino_publico",UUID.class),rs.getObject("origen_publico",UUID.class),rs.getString("nombre_destino"),rs.getString("zona_horaria"),rs.getDate("fecha_local").toLocalDate(),rs.getTime("apertura").toLocalTime().toString(),rs.getTime("cierre").toLocalTime().toString(),rs.getTimestamp("franja_desde").toInstant(),rs.getTimestamp("franja_hasta").toInstant(),rs.getInt("cupo_confirmado"),0,rs.getBigDecimal("costo").toPlainString()),id);
   if(retiro!=null&&(reserva.modalidad()!=Modalidad.RETIRO_SUCURSAL||!retiro.equals(reserva.destino())
     ||!Set.of("LISTO_PARA_ENTREGA","ENTREGADO","CERRADO").contains(r.getString("estado"))))
    throw error(HttpStatus.NOT_FOUND,"El pedido no corresponde a los retiros de esta sucursal.");
   var files=jdbc.query("SELECT ci.codigo_publico,a.codigo_publico,a.nombre_original,a.sha256,a.cantidad_bytes,a.cantidad_paginas,CASE WHEN v.tipo_registro='VISTA_PREVIA' THEN v.fecha END FROM lamontana.pedido_archivo_actual i JOIN lamontana.cotizacion_item ci USING(id_cotizacion_item) JOIN lamontana.archivo_almacenado a USING(id_archivo_almacenado) JOIN lamontana.aceptacion_vista_previa v USING(id_aceptacion_vista_previa) WHERE i.id_pedido=? ORDER BY ci.orden",(rs,nr)->new Pdf(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getLong(5),rs.getInt(6),rs.getTimestamp(7)==null?null:rs.getTimestamp(7).toInstant()),id);
   var history=jdbc.query("""
    SELECT h.estado_destino,CASE WHEN h.version_pedido IS NULL THEN h.motivo ELSE h.mensaje_cliente END,
           h.fecha,h.accion,CASE WHEN ? AND (h.version_pedido IS NOT NULL OR h.id_actor<>?) THEN
             coalesce(h.actor_nombre,u.nombre||' '||u.apellido) END AS actor
    FROM lamontana.historial_estado_pedido h LEFT JOIN lamontana.usuario u ON u.id_usuario=h.id_actor
    WHERE h.id_pedido=? ORDER BY h.id_evento
    """,(rs,nr)->new Evento(rs.getString(1),rs.getString(2),rs.getTimestamp(3).toInstant(),rs.getString(4),rs.getString(5)),
      interno,r.getLong("id_usuario_creador"),id);
   String estadoLogistico=jdbc.queryForObject("SELECT lamontana.estado_logistico(?)",String.class,id);
   String nombreRepartidor=null;
   if(!interno&&reserva.modalidad()==Modalidad.ENVIO_DOMICILIO&&"EN_VIAJE".equals(estadoLogistico)){
    nombreRepartidor=jdbc.queryForList("""
      SELECT u.nombre FROM lamontana.recorrido_reparto_pedido rp
      JOIN lamontana.recorrido_reparto rr USING(id_recorrido)
      JOIN lamontana.usuario u ON u.id_usuario=rr.id_repartidor
      JOIN lamontana.cuenta_repartidor cr ON cr.id_usuario=u.id_usuario
      WHERE rp.id_pedido=? AND rr.estado='EN_REPARTO' AND u.estado='ACTIVO' AND cr.activa
      """,String.class,id).stream().findFirst().orElse(null);
   }
   return new Detalle(codigo,id,r.getObject("cotizacion",UUID.class),r.getString("estado"),r.getTimestamp("confirmada_en").toInstant(),r.getTimestamp("aprobada_en")==null?null:r.getTimestamp("aprobada_en").toInstant(),r.getObject("config",UUID.class),r.getLong("numero_version"),json.readValue(r.getString("oferta"),CotizacionService.Oferta.class),json.readValue(r.getString("condiciones_finales"),Condiciones.class),reserva,r.getString("receptor")==null?null:new PedidoController.Contacto(r.getString("receptor"),r.getString("telefono")),files,history,r.getLong("version"),jdbc.queryForObject("SELECT estado FROM lamontana.reserva_entrega WHERE id_pedido=? ORDER BY id_reserva_entrega DESC LIMIT 1",String.class,id),r.getTimestamp("finalizada_en")==null?null:r.getTimestamp("finalizada_en").toInstant(),estadoLogistico,Boolean.TRUE.equals(jdbc.queryForObject("SELECT lamontana.retiro_con_traslado(?)",Boolean.class,id)),cobro.vista(id,a.rol().equals("ADMIN_ADMIN")),r.getString("nombre_invitado"),nombreRepartidor);
  },codigo,interno,a.id());if(rows.isEmpty())throw error(HttpStatus.NOT_FOUND,"El pedido no está disponible en tu cuenta.");return rows.get(0);
 }
 @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
 public ResumenCliente resumenCliente(String correo){
  var cliente=actor(correo,false);
  long total=jdbc.queryForObject("SELECT count(*) FROM lamontana.pedido_actual WHERE id_usuario_creador=?",Long.class,cliente.id());
  var activos=pagina("p.id_usuario_creador=?",List.of(cliente.id()),0,null,"CONFIRMADO_DESC","ACTIVOS",false,false,false);
  if(activos.elementos().isEmpty())return new ResumenCliente(total,activos,null);
  var enViaje=jdbc.queryForList("""
   SELECT p.codigo_publico
   FROM lamontana.pedido_actual p
   JOIN LATERAL (
    SELECT franja_desde,franja_hasta FROM lamontana.reserva_entrega
    WHERE id_pedido=p.id_pedido ORDER BY id_reserva_entrega DESC LIMIT 1
   ) r ON true
   WHERE p.id_usuario_creador=? AND p.estado='LISTO_PARA_ENTREGA'
     AND lamontana.estado_logistico(p.id_pedido)='EN_VIAJE'
   ORDER BY CASE WHEN r.franja_hasta>=CURRENT_TIMESTAMP THEN r.franja_desde END ASC NULLS LAST,
            CASE WHEN r.franja_hasta<CURRENT_TIMESTAMP THEN r.franja_hasta END DESC NULLS LAST,
            p.confirmada_en DESC,p.id_pedido DESC
   LIMIT 1
   """,UUID.class,cliente.id());
  UUID elegido=enViaje.isEmpty()?activos.elementos().get(0).codigoPublico():enViaje.get(0);
  return new ResumenCliente(total,activos,detalle(elegido,correo,false));
 }
 @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ) public Pagina listar(UUID branch,int pagina,String estado,String correo){
  return listar(branch,pagina,estado,"CONFIRMADO_DESC",correo);
 }
 @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ) public Pagina listar(UUID branch,int pagina,String estado,String orden,String correo){
  return listar(branch,pagina,estado,orden,null,correo);
 }
 @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ) public Pagina listar(UUID branch,int pagina,String estado,String orden,String despacho,String correo){
  var a=actor(correo,branch!=null);if(branch!=null&&!a.rol().equals("ADMIN_ADMIN"))organizacion.sucursalAutorizada(correo,branch);
  return pagina(branch==null?"p.id_usuario_creador=?":"s.codigo_publico=?",List.of(branch==null?a.id():branch),pagina,estado,orden,despacho,branch!=null,branch!=null&&organizacion.contexto(correo).permisos().contains("GESTIONAR_ENTREGAS"),!"ADMIN_ADMIN".equals(a.rol()));
 }
 /** Bandeja única del propietario. El destino del cliente no determina su visibilidad. */
 @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ) public Pagina listarGlobal(int pagina,String estado,String correo){
  return listarGlobal(pagina,estado,"CONFIRMADO_DESC",correo);
 }
 @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ) public Pagina listarGlobal(int pagina,String estado,String orden,String correo){
  return listarGlobal(pagina,estado,orden,null,correo);
 }
 @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ) public Pagina listarGlobal(int pagina,String estado,String orden,String despacho,String correo){
  var a=actor(correo,true);if(!a.rol().equals("ADMIN_ADMIN"))throw error(HttpStatus.FORBIDDEN,"Sólo el administrador puede consultar todos los pedidos de la imprenta.");
  return pagina("TRUE",List.of(),pagina,estado,orden,despacho,true,organizacion.contexto(correo).permisos().contains("GESTIONAR_ENTREGAS"),false);
 }
 private Pagina pagina(String alcance,List<Object> parametros,int pagina,String estado,String orden,String despacho,boolean interno,boolean gestiona,boolean limitarRutas){
  if(pagina<0||pagina>100000)throw error(HttpStatus.BAD_REQUEST,"Página inválida.");
  String ordenar=switch(orden){case "MOVIMIENTO_ASC"->"coalesce(h.fecha,p.confirmada_en) ASC,p.id_pedido ASC";case "MOVIMIENTO_DESC"->"coalesce(h.fecha,p.confirmada_en) DESC,p.id_pedido DESC";case "CONFIRMADO_ASC"->"p.confirmada_en ASC,p.id_pedido ASC";case "CONFIRMADO_DESC"->"p.confirmada_en DESC,p.id_pedido DESC";default->throw error(HttpStatus.BAD_REQUEST,"Orden de pedidos inválido.");};
  if(estado!=null&&!Set.of("PENDIENTE_REVISION","CORRECCION_SOLICITADA","APROBADO","EN_PRODUCCION","LISTO_PARA_ENTREGA","ENTREGADO","CERRADO","RECHAZADO","CANCELADO").contains(estado))throw error(HttpStatus.BAD_REQUEST,"Estado de pedido inválido.");
  String from=" FROM lamontana.pedido_actual p JOIN lamontana.sucursal s USING(id_sucursal) JOIN lamontana.cotizacion c USING(id_cotizacion) WHERE "+alcance+" AND (?::text IS NULL OR p.estado=?)";
  var args=new ArrayList<Object>(parametros);args.add(estado);args.add(estado);
  String alcanceDespacho=limitarRutas?" AND ("+RUTA_DESPACHO_HABILITADA+")":"";
  String accionEntrega=gestiona?"CASE WHEN p.estado='LISTO_PARA_ENTREGA' AND lamontana.calidad_pedido_aprobada(p.id_pedido)"+alcanceDespacho+"""

    THEN CASE lamontana.estado_logistico(p.id_pedido)
     WHEN 'PENDIENTE_PREPARACION' THEN 'PREPARAR_ENVIO'
     WHEN 'PREPARADO' THEN 'SALIR_REPARTO'
    END
   END
   """:"NULL::text";
  if(despacho!=null&&!interno){
   String logistica="lamontana.estado_logistico(p.id_pedido)";
   String finales="('ENTREGADO','CERRADO','CANCELADO','RECHAZADO')";
   from+=switch(despacho){
    case "RETIRO" -> " AND p.estado='LISTO_PARA_ENTREGA' AND "+logistica+" IN ('LISTO_RETIRO','DISPONIBLE_PUNTO')";
    case "VIAJE" -> " AND p.estado='LISTO_PARA_ENTREGA' AND "+logistica+" IN ('EN_VIAJE','CLIENTE_AUSENTE')";
    case "CURSO" -> " AND p.estado NOT IN "+finales+" AND (p.estado<>'LISTO_PARA_ENTREGA' OR "+logistica+" NOT IN ('LISTO_RETIRO','DISPONIBLE_PUNTO','EN_VIAJE','CLIENTE_AUSENTE'))";
    case "ACTIVOS" -> " AND p.estado NOT IN "+finales;
    case "HISTORIAL" -> " AND p.estado IN "+finales;
    default -> throw error(HttpStatus.BAD_REQUEST,"Vista de pedidos inválida.");
   };
  }
  if(despacho!=null&&interno){
   if(!"LISTO_PARA_ENTREGA".equals(estado))throw error(HttpStatus.BAD_REQUEST,"El filtro de despacho requiere Entregas pendientes.");
   switch(despacho){
    case "PREPARAR_ENVIO","SALIR_REPARTO" -> {from+=" AND ("+accionEntrega+")=?";args.add(despacho);}
    case "SEGUIMIENTO" -> from+=" AND lamontana.estado_logistico(p.id_pedido) IN ('EN_VIAJE','DISPONIBLE_PUNTO','CLIENTE_AUSENTE','LISTO_RETIRO')";
    default -> throw error(HttpStatus.BAD_REQUEST,"Filtro de despacho inválido.");
   }
  }
  long count=jdbc.queryForObject("SELECT count(*)"+from,Long.class,args.toArray());args.add((long)pagina*25);
  String joins="""
   LEFT JOIN lamontana.preparacion_cliente pc ON pc.id_preparacion=c.id_preparacion_interna
   LEFT JOIN LATERAL (SELECT h.accion,h.fecha,coalesce(h.actor_nombre,u.nombre||' '||u.apellido) AS actor_nombre,cc.resultado FROM lamontana.historial_estado_pedido h
    LEFT JOIN lamontana.usuario u ON u.id_usuario=h.id_actor
    LEFT JOIN lamontana.historial_trabajo_impresion ht ON ht.id_evento_pedido=h.id_evento
    LEFT JOIN lamontana.control_calidad cc ON cc.id_trabajo_impresion=ht.id_trabajo_impresion AND h.accion='CONTROLAR_CALIDAD'
    WHERE h.id_pedido=p.id_pedido ORDER BY h.fecha DESC,h.id_evento DESC LIMIT 1) h ON true
   LEFT JOIN LATERAL (SELECT max(fecha) AS fecha FROM lamontana.historial_estado_pedido
    WHERE id_pedido=p.id_pedido AND (estado_origen IS DISTINCT FROM estado_destino OR accion IN ('PREPARAR_ENVIO','SALIR_REPARTO','LLEGAR_PUNTO','CLIENTE_AUSENTE','REINTENTAR_ENTREGA'))) cambio ON true
   LEFT JOIN LATERAL (SELECT count(*) FILTER(WHERE cc.resultado='REIMPRESION_REQUERIDA') AS reimpresion,
    count(*) FILTER(WHERE cc.resultado='INCIDENCIA' OR t.estado IN ('ERROR','CANCELADO')) AS incidencia,
    count(*) FILTER(WHERE t.id_trabajo_impresion IS NULL) AS sin_iniciar,
    count(*) FILTER(WHERE cc.resultado IS NULL AND t.estado IN ('IMPRIMIENDO','COMPLETADO')) AS calidad,
    max(cc.fecha) FILTER(WHERE cc.resultado='REIMPRESION_REQUERIDA') AS reimpresion_desde,
    max(coalesce(cc.fecha,t.fecha_fin)) FILTER(WHERE cc.resultado='INCIDENCIA' OR t.estado IN ('ERROR','CANCELADO')) AS incidencia_desde,
    max(coalesce(t.fecha_fin,t.fecha_inicio)) FILTER(WHERE cc.resultado IS NULL AND t.estado IN ('IMPRIMIENDO','COMPLETADO')) AS calidad_desde
    FROM lamontana.pedido_archivo_actual i LEFT JOIN LATERAL (SELECT t.* FROM lamontana.trabajo_impresion t
     WHERE t.id_pedido=i.id_pedido AND t.id_cotizacion_item=i.id_cotizacion_item ORDER BY t.id_trabajo_impresion DESC LIMIT 1) t ON true
    LEFT JOIN lamontana.control_calidad cc USING(id_trabajo_impresion) WHERE i.id_pedido=p.id_pedido) produccion ON true
   """;
  String select="""
   SELECT p.codigo_publico,p.id_pedido,p.estado,p.confirmada_en,s.nombre,p.total,pc.nombre_invitado,c.oferta->>'modalidad' AS modalidad,
    lamontana.estado_logistico(p.id_pedido) AS logistica,
    (SELECT r.nombre_destino FROM lamontana.reserva_entrega r WHERE r.id_pedido=p.id_pedido ORDER BY r.id_reserva_entrega DESC LIMIT 1) AS destino,
    lamontana.retiro_con_traslado(p.id_pedido) AS traslado,p.version,h.accion,h.fecha,h.actor_nombre,h.resultado,
    coalesce(cambio.fecha,p.confirmada_en) AS estado_desde,produccion.*,
   """+accionEntrega+" AS accion_entrega";
  int where=from.indexOf(" WHERE ");
  String dataFrom=from.substring(0,where)+" "+joins+from.substring(where);
  var ids=jdbc.query(select+dataFrom+" ORDER BY "+ordenar+" LIMIT 25 OFFSET ?",(r,n)->{
   String state=r.getString("estado"),logistics=r.getString("logistica"),situation=state;Instant since=r.getTimestamp("estado_desde").toInstant();
   if(interno&&state.equals("EN_PRODUCCION")){
    if(r.getLong("reimpresion")>0){situation="REIMPRESION_REQUERIDA";since=r.getTimestamp("reimpresion_desde").toInstant();}
    else if(r.getLong("incidencia")>0){situation="INCIDENCIA_PRODUCCION";since=r.getTimestamp("incidencia_desde").toInstant();}
    else if(r.getLong("sin_iniciar")>0)situation="PREPARACION_PENDIENTE";
    else if(r.getLong("calidad")>0){situation="CALIDAD_PENDIENTE";since=r.getTimestamp("calidad_desde").toInstant();}
   }else if(state.equals("LISTO_PARA_ENTREGA"))situation=logistics;
   String movement=r.getString("accion");if(r.getString("resultado")!=null)movement+="_"+r.getString("resultado");
   var recent=new MovimientoReciente(movement,r.getTimestamp("fecha")==null?r.getTimestamp("confirmada_en").toInstant():r.getTimestamp("fecha").toInstant(),interno?r.getString("actor_nombre"):null);
   String action=r.getString("accion_entrega");
   return new Resumen(r.getObject("codigo_publico",UUID.class),r.getLong("id_pedido"),state,r.getTimestamp("confirmada_en").toInstant(),r.getString("nombre"),r.getBigDecimal("total").toPlainString(),Modalidad.valueOf(r.getString("modalidad")),logistics,r.getString("destino"),r.getBoolean("traslado"),r.getLong("version"),situation,since,recent,action,interno?r.getString("nombre_invitado"):null);
  },args.toArray());
  return new Pagina(ids,count,pagina,gestiona);
 }
 private boolean esCorreccion(UUID quote){return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.cotizacion_correccion cc JOIN lamontana.cotizacion c USING(id_cotizacion) WHERE c.codigo_publico=?)",Boolean.class,quote);}
 private UUID vinculado(UUID quote){var ids=jdbc.query("SELECT p.codigo_publico FROM lamontana.pedido p JOIN lamontana.cotizacion c USING(id_cotizacion) WHERE c.codigo_publico=? UNION SELECT p.codigo_publico FROM lamontana.cotizacion_correccion cc JOIN lamontana.cotizacion c USING(id_cotizacion) JOIN lamontana.solicitud_correccion s USING(id_solicitud_correccion) JOIN lamontana.pedido p USING(id_pedido) WHERE c.codigo_publico=?",(r,n)->r.getObject(1,UUID.class),quote,quote);return ids.isEmpty()?null:ids.get(0);}
 private Actor actor(String correo,boolean interno){var rows=jdbc.query("SELECT u.id_usuario,r.codigo FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol) WHERE lower(u.correo)=lower(?) AND u.estado='ACTIVO' AND r.activo",(r,n)->new Actor(r.getLong(1),r.getString(2)),correo);if(rows.isEmpty())throw error(HttpStatus.FORBIDDEN,"La cuenta no está activa.");var a=rows.get(0);if(interno?!List.of("ADMIN_ADMIN","EMPLEADO").contains(a.rol()):!a.rol().equals("CLIENTE"))throw error(HttpStatus.FORBIDDEN,"No tenés acceso a esta operación.");return a;}
 private void bloquear(){for(long id:new long[]{764003,764001,764002,764004})jdbc.execute("SELECT pg_advisory_xact_lock("+id+")");}
 private void texto(String texto){if(texto==null||texto.isBlank()||texto.codePoints().anyMatch(Character::isISOControl))throw error(HttpStatus.BAD_REQUEST,"Completá los datos de contacto sin caracteres de control.");}
 private String huella(Object v){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsString(v).getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 private ResponseStatusException conflicto(String msg){return error(HttpStatus.CONFLICT,msg);}
 private ResponseStatusException error(HttpStatus status,String msg){return new ResponseStatusException(status,msg);}
}
