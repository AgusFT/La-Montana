//#region ENCABEZADO · ProduccionService.java
/*
 * ========================================================================
 * ARCHIVO: ProduccionService.java
 * ========================================================================
 * FUNCIÓN
 * Gestiona producción manual por ítem, selección de impresoras, cobertura de pagos, estados de
 * trabajo, reimpresiones y calidad. Revalida condiciones y registra cada transición del pedido.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] ProduccionService(JdbcTemplate jdbc, PedidoService pedidos, OrganizacionService
 *   organizacion, ArchivosPrivados archivos, CoberturaPagos cobertura, RecursosRepositorio
 *   recursos)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] Vista consultar(UUID pedido, String correo)
 * - [private] Vista vista(PedidoService.Detalle p, String correo)
 * - [public] Vista iniciar(UUID pedido, Inicio in, String correo)
 * - [public] Vista cambiar(UUID pedido, UUID trabajo, Cambio in, String correo)
 * - [public] Vista calidad(UUID pedido, UUID trabajo, Inspeccion in, String correo)
 * - [private] List<Cobertura> cobertura(PedidoService.Detalle p)
 * - [private] Cobertura cobertura(String nombre, String previo, String sena, BigDecimal aplicado)
 * - [private] List<String> bloqueos(PedidoService.Detalle p, boolean permiso)
 * - [private] String bloqueoItem(Trabajo t)
 * - [private] List<RecursosRepositorio.Impresora> impresoras(PedidoService.Detalle p)
 * - [private] boolean compatible(RecursosRepositorio.Impresora i, CotizacionService.ItemCotizado
 *   item)
 * - [private] List<Registro> trabajos(long pedido, UUID item)
 * - [private] Registro trabajo(PedidoService.Detalle p, UUID id)
 * - [private] void evento(PedidoService.Detalle p, Actor a, UUID op, String hash, long trabajo,
 *   String accion, String origenTrabajo, String destinoTrabajo, String estado, String motivo,
 *   String publico, Instant fecha)
 * - [private] boolean recuperar(UUID op, String hash, PedidoService.Detalle p, Actor a)
 * - [private] Actor actor(String correo)
 * - [private] void bloquear()
 *   Toma el bloqueo transaccional de PostgreSQL.
 * - [private] void version(PedidoService.Detalle p, long v)
 * - [private] void texto(String v)
 * - [private] void confirmar(boolean v)
 * - [private] String huella(Object v)
 *   Calcula o prepara la huella SHA-256 del contenido.
 * - [private] ResponseStatusException conflicto(String m)
 * - [private] ResponseStatusException error(HttpStatus status, String m)
 *   Construye un error HTTP controlado.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - ProduccionService (clase).
 * - ProduccionService.Cobertura (record).
 * - ProduccionService.Impresora (record).
 * - ProduccionService.Calidad (record).
 * - ProduccionService.Evento (record).
 * - ProduccionService.Trabajo (record).
 * - ProduccionService.Item (record).
 * - ProduccionService.Vista (record).
 * - ProduccionService.Actor (record).
 * - ProduccionService.Registro (record).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.produccion;

import static ar.com.lamontana.produccion.ProduccionController.*;
import ar.com.lamontana.archivos.ArchivosPrivados;
import ar.com.lamontana.configuracion.RecursosRepositorio;
import ar.com.lamontana.cotizaciones.CotizacionService;
import ar.com.lamontana.organizacion.OrganizacionService;
import ar.com.lamontana.pagos.CoberturaPagos;
import ar.com.lamontana.pedidos.PedidoService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ProduccionService {
 private final JdbcTemplate jdbc;private final PedidoService pedidos;private final OrganizacionService organizacion;
 private final ArchivosPrivados archivos;private final CoberturaPagos cobertura;private final RecursosRepositorio recursos;private final OperacionImpresoraService operacionImpresoras;private final ar.com.lamontana.entregas.CodigoRetiroService codigos;
 private final JsonMapper json=JsonMapper.builder().build();
 private ImpresionLocalService impresionLocal;
 @org.springframework.beans.factory.annotation.Autowired public void impresionLocal(ImpresionLocalService service){this.impresionLocal=service;}
 public ProduccionService(JdbcTemplate jdbc,PedidoService pedidos,OrganizacionService organizacion,ArchivosPrivados archivos,CoberturaPagos cobertura,RecursosRepositorio recursos,OperacionImpresoraService operacionImpresoras,ar.com.lamontana.entregas.CodigoRetiroService codigos){this.jdbc=jdbc;this.pedidos=pedidos;this.organizacion=organizacion;this.archivos=archivos;this.cobertura=cobertura;this.recursos=recursos;this.operacionImpresoras=operacionImpresoras;this.codigos=codigos;}
 public record Cobertura(String condiciones,String requerido,String aplicado,String pendiente){}
 public record Impresora(UUID codigoPublico,String nombre,List<OperacionImpresoraService.Formato> formatos,boolean color,boolean dobleFaz,int capacidadHojas,String estadoConfigurado,OperacionImpresoraService.Estado operacion,boolean compatible,boolean recomendada,List<String> motivos){}
 public record Adicional(UUID servicio,String nombre,String base,long unidades){}
 public record Requisitos(String archivo,String formato,String papel,int paginas,int copias,int hojasPorCopia,int hojasTotales,String impresion,String caras,List<Adicional> adicionales){}
 public record Calidad(Resultado resultado,Checklist checklist,String observaciones,String inspector,Instant fecha,String modalidadConfirmacion,Requisitos requisitos){}
 public record Evento(String accion,String estadoOrigen,String estadoDestino,String actor,String motivo,Instant fecha){}
 public record Trabajo(UUID codigoPublico,long numero,UUID origen,String tipo,String estado,UUID archivo,String impresora,String motivoExcepcion,String operador,Instant inicio,Instant fin,Calidad calidad,List<Evento> historial,String modo,ImpresionLocalService.Estado envio){}
 public record Item(UUID codigoPublico,UUID archivo,String nombre,List<Impresora> impresoras,boolean puedeIniciar,String bloqueo,List<Trabajo> trabajos){}
 public record SucursalProductiva(UUID codigoPublico,String nombre){}
 public record Vista(long version,String estado,boolean puedeProducir,boolean puedeControlarCalidad,boolean puedeReasignar,SucursalProductiva sucursalProductiva,List<SucursalProductiva> destinosProductivos,List<Cobertura> cobertura,List<String> bloqueos,List<Item> items){}
 private record Actor(long id,String nombre,String rol){}
 private record Registro(long id,Trabajo vista){}

 @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
 public Vista consultar(UUID pedido,String correo){return vista(pedidos.detalle(pedido,correo,true),correo);}
 private Vista vista(PedidoService.Detalle p,String correo){
  var permisos=organizacion.contexto(correo).permisos();boolean producir=permisos.contains("GESTIONAR_PRODUCCION"),calidad=permisos.contains("CONTROLAR_CALIDAD");
  var bloqueos=bloqueos(p,producir);var declaradas=impresoras(p);var items=new ArrayList<Item>();
  for(var item:p.oferta().items()){
   var trabajos=trabajos(p.numero(),item.codigoPublico()).stream().map(Registro::vista).toList();var ultimo=trabajos.isEmpty()?null:trabajos.get(trabajos.size()-1);
   String bloqueo=!bloqueos.isEmpty()?String.join(" ",bloqueos):bloqueoItem(ultimo);
   var file=p.archivos().stream().filter(f->f.item().equals(item.codigoPublico())).findFirst().orElseThrow();
   var estados=new HashMap<UUID,OperacionImpresoraService.Estado>();for(var printer:declaradas)estados.put(printer.codigoPublico(),operacionImpresoras.estado(printer.codigoPublico()));
   var recommended=declaradas.stream().filter(i->motivos(i,item,estados.get(i.codigoPublico())).isEmpty()).sorted(Comparator.comparing((RecursosRepositorio.Impresora i)->estados.get(i.codigoPublico()).hojas()==null).thenComparingInt(RecursosRepositorio.Impresora::capacidadHojas).thenComparing(RecursosRepositorio.Impresora::nombre).thenComparing(RecursosRepositorio.Impresora::codigoPublico)).findFirst().map(RecursosRepositorio.Impresora::codigoPublico).orElse(null);
   var opciones=declaradas.stream().map(i->{var state=estados.get(i.codigoPublico());var reasons=motivos(i,item,state);return new Impresora(i.codigoPublico(),i.nombre(),operacionImpresoras.formatosPorCodigo(i.formatos()),i.admiteColor(),i.admiteDobleFaz(),i.capacidadHojas(),i.estado(),state,reasons.isEmpty(),i.codigoPublico().equals(recommended),reasons);}).toList();
   items.add(new Item(item.codigoPublico(),file.archivo(),file.nombre(),opciones,bloqueo==null,bloqueo,trabajos));
  }
  var asignada=sucursalProductiva(p.numero());boolean admin=esAdministrador(correo);
  boolean derivable=admin&&Set.of("APROBADO","EN_PRODUCCION").contains(p.estado())&&Boolean.TRUE.equals(jdbc.queryForObject("SELECT lamontana.pedido_admite_reasignacion(?)",Boolean.class,p.numero()));
  return new Vista(p.version(),p.estado(),producir,calidad,derivable,asignada,admin?destinosProductivos(p):List.of(),cobertura(p),bloqueos,List.copyOf(items));
 }
 @Transactional public Vista reasignar(UUID pedido,ProduccionController.Reasignacion in,String correo){
  bloquear();if(!esAdministrador(correo))throw error(HttpStatus.FORBIDDEN,"Sólo el administrador general puede derivar trabajos entre sucursales.");
  var p=pedidos.detalle(pedido,correo,true);var actor=actor(correo);
  var previa=jdbc.query("SELECT e.id_pedido,e.id_actor,s.codigo_publico,e.motivo FROM lamontana.evento_asignacion_produccion e JOIN lamontana.sucursal s ON s.id_sucursal=e.id_sucursal_nueva WHERE e.id_operacion=?",(r,n)->new Object[]{r.getLong(1),r.getLong(2),r.getObject(3,UUID.class),r.getString(4)},in.operacion());
  if(!previa.isEmpty()){var e=previa.get(0);if((long)e[0]!=p.numero()||(long)e[1]!=actor.id()||!in.sucursal().equals(e[2])||!in.motivo().strip().equals(e[3]))throw conflicto("La operación ya se utilizó con otra derivación.");return vista(p,correo);}
  version(p,in.version());
  if(!Set.of("APROBADO","EN_PRODUCCION").contains(p.estado()))throw conflicto("El pedido debe estar aprobado para derivar su producción.");
  if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT lamontana.pedido_admite_reasignacion(?)",Boolean.class,p.numero())))throw conflicto("Hay una impresión en curso, terminada pendiente de calidad o ya aprobada. Registrá el error, la cancelación o la reimpresión antes de derivar.");
  var anterior=sucursalProductiva(p.numero());var nueva=jdbc.query("SELECT codigo_publico,nombre FROM lamontana.sucursal WHERE codigo_publico=? AND estado='ACTIVA' FOR SHARE",(r,n)->new SucursalProductiva(r.getObject(1,UUID.class),r.getString(2)),in.sucursal()).stream().findFirst().orElseThrow(()->conflicto("La sucursal elegida no está activa."));
  if(anterior.codigoPublico().equals(nueva.codigoPublico()))throw conflicto("El pedido ya está asignado a esa sucursal.");
  var disponibles=impresoras(p,nueva.codigoPublico());
  for(var item:p.oferta().items())if(disponibles.stream().noneMatch(i->motivos(i,item,operacionImpresoras.estado(i.codigoPublico())).isEmpty()))throw conflicto("La sucursal elegida no tiene una impresora disponible y compatible para todos los trabajos del pedido.");
  String motivo=in.motivo().strip();
  jdbc.update("INSERT INTO lamontana.evento_asignacion_produccion(id_operacion,id_pedido,id_sucursal_anterior,id_sucursal_nueva,id_actor,motivo) SELECT ?,?,a.id_sucursal,n.id_sucursal,?,? FROM lamontana.sucursal a,lamontana.sucursal n WHERE a.codigo_publico=? AND n.codigo_publico=?",in.operacion(),p.numero(),actor.id(),motivo,anterior.codigoPublico(),nueva.codigoPublico());
  jdbc.update("UPDATE lamontana.pedido SET id_sucursal=(SELECT id_sucursal FROM lamontana.sucursal WHERE codigo_publico=?),version=version+1 WHERE id_pedido=?",nueva.codigoPublico(),p.numero());
  jdbc.update("UPDATE lamontana.reserva_entrega SET origen_publico=? WHERE id_pedido=? AND estado='ACTIVA'",nueva.codigoPublico(),p.numero());
  return vista(pedidos.detalle(pedido,correo,true),correo);
 }
 private enum OperacionInicio { INICIAR, ENVIAR_LOCAL, REGISTRAR_MANUAL }
 @Transactional public Vista iniciar(UUID pedido,Inicio in,String correo){return iniciar(pedido,in,correo,OperacionInicio.INICIAR);}
 @Transactional public Vista registrarManual(UUID pedido,Inicio in,String correo){
  if(in.impresora()!=null)throw error(HttpStatus.BAD_REQUEST,"La impresión externa se registra sin impresora del catálogo.");
  return iniciar(pedido,in,correo,OperacionInicio.REGISTRAR_MANUAL);
 }
 @Transactional public Vista enviar(UUID pedido,Envio in,String correo){
  if(!in.confirmacionEnvio())throw error(HttpStatus.BAD_REQUEST,"Confirmá el envío a la impresora seleccionada.");
  return iniciar(pedido,new Inicio(in.operacion(),in.version(),in.item(),in.impresora(),in.motivo(),true),correo,OperacionInicio.ENVIAR_LOCAL);
 }
 private Vista iniciar(UUID pedido,Inicio in,String correo,OperacionInicio operacion){
  boolean local=operacion==OperacionInicio.ENVIAR_LOCAL;
  bloquear();var p=pedidos.detalle(pedido,correo,true);organizacion.exigirPermiso(correo,"GESTIONAR_PRODUCCION");var actor=actor(correo);var hash=huella(List.of(pedido,operacion.name(),in));
  if(recuperar(in.operacion(),hash,p,actor))return vista(p,correo);
  String motivo=motivo(in.motivo(),local?"Envío local autorizado por el operador; pendiente de aceptación de la cola.":"Inicio manual de producción confirmado por el operador.",in.impresora()==null&&operacion!=OperacionInicio.REGISTRAR_MANUAL);
  if(local&&in.impresora()==null)throw conflicto("Seleccioná una impresora vinculada a una cola local.");
  version(p,in.version());confirmar(in.confirmacionManual());var bloqueos=bloqueos(p,true);if(!bloqueos.isEmpty())throw conflicto(String.join(" ",bloqueos));
  var item=p.oferta().items().stream().filter(i->i.codigoPublico().equals(in.item())).findFirst().orElseThrow(()->error(HttpStatus.NOT_FOUND,"El ítem no pertenece al trabajo efectivo de este pedido."));
  var anteriores=trabajos(p.numero(),in.item());var anterior=anteriores.isEmpty()?null:anteriores.get(anteriores.size()-1);String bloqueo=bloqueoItem(anterior==null?null:anterior.vista());if(bloqueo!=null)throw conflicto(bloqueo);
  var pdf=p.archivos().stream().filter(f->f.item().equals(in.item())).findFirst().orElseThrow();
  try{archivos.original(pdf.archivo(),pdf.sha256(),pdf.bytes());}catch(java.io.IOException ex){throw conflicto("No se pudo verificar el PDF confirmado. Recuperá su original privado antes de producir.");}
  RecursosRepositorio.Impresora impresora=null;
  if(in.impresora()!=null)impresora=impresoras(p).stream().filter(i->i.codigoPublico().equals(in.impresora())&&motivos(i,item,operacionImpresoras.estado(i.codigoPublico())).isEmpty()).findFirst().orElseThrow(()->conflicto("La impresora no admite este trabajo o cambió su disponibilidad o papel. Actualizá la selección."));
  Instant ahora=Instant.now();UUID codigo=UUID.randomUUID();String tipo=anterior!=null&&anterior.vista().calidad()!=null?"REIMPRESION_CALIDAD":"NORMAL";
  long id=jdbc.queryForObject("""
   INSERT INTO lamontana.trabajo_impresion(codigo_publico,id_pedido,id_cotizacion_item,id_archivo_almacenado,id_aceptacion_vista_previa,id_trabajo_origen,id_impresora,id_configuracion_version,impresora_nombre,id_operador,operador_nombre,tipo,estado,motivo_excepcion,fecha_inicio,modo)
   SELECT ?,i.id_pedido,i.id_cotizacion_item,i.id_archivo_almacenado,i.id_aceptacion_vista_previa,?,(SELECT id_impresora FROM lamontana.impresora WHERE codigo_publico=?),p.id_configuracion_version,?,?,?,?,'IMPRIMIENDO',?,?,?
   FROM lamontana.pedido_archivo_actual i JOIN lamontana.pedido_actual p USING(id_pedido) JOIN lamontana.cotizacion_item ci USING(id_cotizacion_item)
   WHERE i.id_pedido=? AND ci.codigo_publico=? RETURNING id_trabajo_impresion
   """,Long.class,codigo,anterior==null?null:anterior.id(),in.impresora(),impresora==null?null:impresora.nombre(),actor.id(),actor.nombre(),tipo,impresora==null?motivo:null,Timestamp.from(ahora),local?"LOCAL":"MANUAL",p.numero(),in.item());
  if(local)impresionLocal.encolar(id,in.impresora(),item,correo);
  if(in.impresora()!=null)operacionImpresoras.asignar(in.impresora(),item.precio().hojas(),id,in.operacion(),correo);
  evento(p,actor,in.operacion(),hash,id,"INICIAR_TRABAJO",null,"IMPRIMIENDO","EN_PRODUCCION",motivo,(local?"La imprenta autorizó el envío local de ":"La imprenta inició manualmente ")+(tipo.equals("NORMAL")?"un trabajo de impresión.":"una reimpresión para completar el control de calidad."),ahora);
  if(operacion==OperacionInicio.REGISTRAR_MANUAL){
   // Validar el evento de inicio mientras el trabajo aún está IMPRIMIENDO, sin separar las transacciones.
   jdbc.execute("SET CONSTRAINTS lamontana.evento_trabajo_completo IMMEDIATE");
   jdbc.execute("SET CONSTRAINTS lamontana.evento_trabajo_completo DEFERRED");
   UUID fin=UUID.nameUUIDFromBytes((in.operacion()+":fin-externo").getBytes(StandardCharsets.UTF_8));
   return cambiar(pedido,codigo,new Cambio(fin,Math.addExact(in.version(),1),Accion.COMPLETAR,
     "El operador confirmó que la impresión externa ya terminó.",true),correo);
  }
  return vista(pedidos.detalle(pedido,correo,true),correo);
 }
 @Transactional public Vista cambiar(UUID pedido,UUID trabajo,Cambio in,String correo){return cambiar(pedido,trabajo,in,correo,false);}
 @Transactional public Vista confirmarResultadoLocal(UUID pedido,UUID trabajo,Cambio in,String correo){return cambiar(pedido,trabajo,in,correo,true);}
 private Vista cambiar(UUID pedido,UUID trabajo,Cambio in,String correo,boolean verificado){
  bloquear();var p=pedidos.detalle(pedido,correo,true);organizacion.exigirPermiso(correo,"GESTIONAR_PRODUCCION");var actor=actor(correo);var hash=huella(List.of(pedido,trabajo,verificado?"RESULTADO_LOCAL":"ESTADO",in));
  if(recuperar(in.operacion(),hash,p,actor))return vista(p,correo);
  if(impresionLocal!=null&&impresionLocal.recuperarCancelacion(in.operacion(),trabajo,hash,correo))return vista(p,correo);
  String motivo=motivo(in.motivo(),switch(in.accion()){case COMPLETAR->"Trabajo terminado por el operador.";case ERROR->"Error de impresión registrado por el operador.";case CANCELAR->"Trabajo de impresión cancelado por el operador.";},false);
  version(p,in.version());confirmar(in.confirmacionManual());var t=trabajo(p,trabajo);
  if(!p.estado().equals("EN_PRODUCCION")||!t.vista().estado().equals("IMPRIMIENDO"))throw conflicto("Sólo un trabajo en curso admite completar, registrar un error o cancelar.");
  if("LOCAL".equals(t.vista().modo())){
   if(verificado){texto(in.motivo());impresionLocal.verificarManual(t.id(),correo);}
   else if(in.accion()==Accion.CANCELAR){impresionLocal.cancelar(t.id(),in.operacion(),hash,correo);return vista(pedidos.detalle(pedido,correo,true),correo);}
   else throw conflicto("Este trabajo se sigue automáticamente. Usá la verificación de resultado cuando el estado no pueda confirmarse.");
  }else if(verificado)throw conflicto("La verificación local sólo corresponde a un envío automático.");
  String estado=switch(in.accion()){case COMPLETAR->"COMPLETADO";case ERROR->"ERROR";case CANCELAR->"CANCELADO";};Instant ahora=Instant.now();
  jdbc.update("UPDATE lamontana.trabajo_impresion SET estado=?,fecha_fin=? WHERE id_trabajo_impresion=?",estado,Timestamp.from(ahora),t.id());
  String publico=in.accion()==Accion.COMPLETAR?"La imprenta registró un trabajo terminado; falta controlar su calidad.":"La imprenta registró una incidencia de producción. El pedido sigue pendiente de completar el trabajo.";
  evento(p,actor,in.operacion(),hash,t.id(),in.accion().name()+"_TRABAJO","IMPRIMIENDO",estado,"EN_PRODUCCION",motivo,publico,ahora);
  return vista(pedidos.detalle(pedido,correo,true),correo);
 }
 /** One operator gesture, two audited facts in one transaction. Existing separate endpoints remain available. */
 @Transactional public Vista finalizarCalidad(UUID pedido,UUID trabajo,Inspeccion in,String correo){
  bloquear();var p=pedidos.detalle(pedido,correo,true);
  organizacion.exigirPermiso(correo,"GESTIONAR_PRODUCCION");organizacion.exigirPermiso(correo,"CONTROLAR_CALIDAD");
  var inspector=new Inspeccion(in.operacion(),Math.addExact(in.version(),1),in.resultado(),in.checklist(),in.observaciones(),in.confirmacionManual());
  // The main operation is the quality event. Replay is checked before versions/states change.
  if(recuperar(in.operacion(),huella(List.of(pedido,trabajo,"CALIDAD",inspector)),p,actor(correo)))return vista(p,correo);
  version(p,in.version());confirmar(in.confirmacionManual());
  motivo(in.observaciones(),"Control de calidad registrado por el inspector.",false);
  if(in.resultado()==Resultado.APROBADO&&!in.checklist().completo())throw error(HttpStatus.BAD_REQUEST,"Marcá todos los controles para aprobar; si existe un problema elegí reimpresión o incidencia.");
  var fin=UUID.nameUUIDFromBytes((in.operacion()+":fin-impresion").getBytes(StandardCharsets.UTF_8));
  cambiar(pedido,trabajo,new Cambio(fin,in.version(),Accion.COMPLETAR,"Impresión terminada; inspección registrada en la misma operación.",true),correo);
  return calidad(pedido,trabajo,inspector,correo);
 }
 @Transactional public Vista calidad(UUID pedido,UUID trabajo,Inspeccion in,String correo){
  bloquear();var p=pedidos.detalle(pedido,correo,true);organizacion.exigirPermiso(correo,"CONTROLAR_CALIDAD");var actor=actor(correo);var hash=huella(List.of(pedido,trabajo,"CALIDAD",in));
  if(recuperar(in.operacion(),hash,p,actor))return vista(p,correo);
  return guardarCalidad(pedido,p,trabajo,in,correo,actor,hash,"CHECKLIST",null);
 }
 /** A single explicit confirmation covers the complete accepted work, never preselected per-control results. */
 @Transactional public Vista verificar(UUID pedido,UUID trabajo,Verificacion in,String correo){
  bloquear();var p=pedidos.detalle(pedido,correo,true);organizacion.exigirPermiso(correo,"CONTROLAR_CALIDAD");var a=actor(correo);var hash=huella(List.of(pedido,trabajo,"VERIFICAR",in));
  if(recuperar(in.operacion(),hash,p,a))return vista(p,correo);
  version(p,in.version());confirmar(in.confirmacionManual());var t=trabajo(p,trabajo);
  var req=requisitos(p,t.vista());boolean ok=in.resultado()==Resultado.APROBADO;
  // Validate optional text before changing either fact. Defaults describe the action, not an operator-written note.
  motivo(in.observaciones(),ok?"Conformidad global del trabajo solicitado.":"Trabajo observado en el control de calidad.",false);
  if(t.vista().estado().equals("IMPRIMIENDO")){
   organizacion.exigirPermiso(correo,"GESTIONAR_PRODUCCION");
   var fin=UUID.nameUUIDFromBytes((in.operacion()+":fin-impresion").getBytes(StandardCharsets.UTF_8));
   cambiar(pedido,trabajo,new Cambio(fin,p.version(),Accion.COMPLETAR,"Impresión terminada; verificación del trabajo registrada en la misma operación.",true),correo);
   p=pedidos.detalle(pedido,correo,true);
  }
  var global=new Inspeccion(in.operacion(),p.version(),in.resultado(),new Checklist(ok,ok,ok,ok,ok),in.observaciones(),true);
  return guardarCalidad(pedido,p,trabajo,global,correo,a,hash,"CONFORMIDAD_GLOBAL",req);
 }
 private Requisitos requisitos(PedidoService.Detalle p,Trabajo job){
  var pdf=p.archivos().stream().filter(f->f.archivo().equals(job.archivo())).findFirst().orElseThrow(()->conflicto("El archivo del trabajo no coincide con el pedido vigente."));
  var item=p.oferta().items().stream().filter(i->i.codigoPublico().equals(pdf.item())).findFirst().orElseThrow();var t=item.trabajo();
  var adicionales=t.terminaciones().stream().map(id->{var line=item.precio().lineas().stream().filter(l->l.servicio().equals(id)).findFirst().orElseThrow(()->conflicto("No se pudo identificar un adicional solicitado. Actualizá los datos del pedido."));return new Adicional(id,line.nombre(),line.base(),line.unidades());}).toList();
  return new Requisitos(pdf.nombre(),item.formato(),item.papel(),t.paginas(),t.copias(),(t.paginas()+(t.dobleFaz()?1:0))/(t.dobleFaz()?2:1),item.precio().hojas(),t.color().name().equals("COLOR")?"Color":"Blanco y negro",t.dobleFaz()?"Doble faz":"Simple faz",adicionales);
 }
 private Vista guardarCalidad(UUID pedido,PedidoService.Detalle p,UUID trabajo,Inspeccion in,String correo,Actor actor,String hash,String modalidad,Requisitos requisitos){
  String motivo=motivo(in.observaciones(),modalidad.equals("CONFORMIDAD_GLOBAL")?in.resultado()==Resultado.APROBADO?"Conformidad global: el trabajo coincide con las cantidades, impresión y adicionales solicitados; calidad física aprobada.":"Trabajo observado; vuelve a producción para corregirlo.":in.resultado()==Resultado.APROBADO?"Control de calidad aprobado por el inspector.":"Trabajo observado en el control de calidad.",false);
  version(p,in.version());confirmar(in.confirmacionManual());var t=trabajo(p,trabajo);
  if(!p.estado().equals("EN_PRODUCCION")||!t.vista().estado().equals("COMPLETADO")||t.vista().calidad()!=null)throw conflicto("La inspección requiere un trabajo terminado y todavía sin control de calidad.");
  if(in.resultado()==Resultado.APROBADO&&!in.checklist().completo())throw error(HttpStatus.BAD_REQUEST,"Marcá todos los controles para aprobar; si existe un problema elegí reimpresión o incidencia.");
  var c=in.checklist();Instant ahora=Instant.now();
  jdbc.update("INSERT INTO lamontana.control_calidad(id_trabajo_impresion,id_inspector,inspector_nombre,resultado,impresion_completa,calidad_correcta,alineacion_correcta,orden_correcto,terminaciones_correctas,observaciones,fecha,modalidad_confirmacion,requisitos) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb)",t.id(),actor.id(),actor.nombre(),in.resultado().name(),c.impresionCompleta(),c.calidadCorrecta(),c.alineacionCorrecta(),c.ordenCorrecto(),c.terminacionesCorrectas(),motivo,Timestamp.from(ahora),modalidad,requisitos==null?null:json.writeValueAsString(requisitos));
  boolean lista=jdbc.queryForObject("SELECT lamontana.calidad_pedido_aprobada(?)",Boolean.class,p.numero());
  String publico=lista?(p.reserva().modalidad().name().equals("RETIRO_SUCURSAL")&&!p.retiroConTraslado()?"Todos los trabajos superaron calidad. El pedido está listo para entregar en la sucursal; resta verificar el saldo y registrar la entrega.":"Todos los trabajos superaron calidad. El pedido está listo para preparar su despacho; todavía no salió hacia el destino."):in.resultado()==Resultado.APROBADO?"Un trabajo superó el control de calidad. Faltan otros ítems para completar el pedido.":"La imprenta detectó una incidencia de calidad y debe repetir el trabajo antes de continuar.";
  evento(p,actor,in.operacion(),hash,t.id(),"CONTROLAR_CALIDAD","COMPLETADO","COMPLETADO",lista?"LISTO_PARA_ENTREGA":"EN_PRODUCCION",motivo,publico,ahora);
  if(lista)codigos.asegurar(p.numero());
  return vista(pedidos.detalle(pedido,correo,true),correo);
 }
 private List<Cobertura> cobertura(PedidoService.Detalle p){
  long q=jdbc.queryForObject("SELECT id_cotizacion FROM lamontana.pedido_actual WHERE id_pedido=?",Long.class,p.numero());var cot=p.condiciones().cotizadas();var fin=p.condiciones().actuales();
  return List.of(cobertura("Cotización aceptada",cot.pagoPrevioRequerido(),cot.senaRequerida(),cobertura.acreditado(q,cot.mediosAcreditacion())),cobertura("Confirmación del trabajo",fin.pagoPrevioRequerido(),fin.senaRequerida(),cobertura.acreditado(q,fin.mediosAcreditacion())));
 }
 public record DocumentoLocal(java.nio.file.Path archivo,String sha256){}
 @Transactional public DocumentoLocal validarEnvioLocal(long trabajo,ColaLocal.Capacidades capacidades,ColaLocal.Opciones opciones)throws java.io.IOException{
  bloquear();
  var rows=jdbc.query("""
   SELECT p.codigo_publico AS pedido,u.correo,ci.codigo_publico AS item,i.codigo_publico AS impresora,a.codigo_publico AS archivo
   FROM lamontana.trabajo_impresion t JOIN lamontana.pedido p USING(id_pedido)
   JOIN lamontana.usuario u ON u.id_usuario=t.id_operador JOIN lamontana.cotizacion_item ci USING(id_cotizacion_item)
   JOIN lamontana.impresora i USING(id_impresora) JOIN lamontana.archivo_almacenado a ON a.id_archivo_almacenado=t.id_archivo_almacenado
   WHERE t.id_trabajo_impresion=? AND t.modo='LOCAL' AND t.estado='IMPRIMIENDO'
   """,(r,n)->new Object[]{r.getObject("pedido",UUID.class),r.getString("correo"),r.getObject("item",UUID.class),r.getObject("impresora",UUID.class),r.getObject("archivo",UUID.class)},trabajo);
  if(rows.isEmpty())throw conflicto("El trabajo ya no admite despacho.");
  var row=rows.get(0);String correo=(String)row[1];
  organizacion.exigirPermiso(correo,"GESTIONAR_PRODUCCION");
  var p=pedidos.detalle((UUID)row[0],correo,true);var blocks=bloqueos(p,true);
  if(!blocks.isEmpty())throw conflicto(String.join(" ",blocks));
  var item=p.oferta().items().stream().filter(i->i.codigoPublico().equals(row[2])).findFirst().orElseThrow(()->conflicto("Cambió el ítem efectivo."));
  var printer=impresoras(p).stream().filter(i->i.codigoPublico().equals(row[3])).findFirst().orElseThrow(()->conflicto("Cambió la sucursal o la impresora asignada."));
  // Las hojas de este intento ya fueron imputadas al encolar; no se exigen ni descuentan otra vez.
  var reasons=motivos(printer,item,operacionImpresoras.estado(printer.codigoPublico()),false);
  if(!reasons.isEmpty())throw conflicto(String.join(" ",reasons));
  if(!opciones.equals(impresionLocal.opciones(capacidades,item)))throw conflicto("Cambiaron las capacidades o las opciones de la cola.");
  var pdf=p.archivos().stream().filter(f->f.item().equals(row[2])&&f.archivo().equals(row[4])).findFirst().orElseThrow(()->conflicto("Cambió el PDF confirmado del trabajo."));
  return new DocumentoLocal(archivos.original(pdf.archivo(),pdf.sha256(),pdf.bytes()),pdf.sha256());
 }
 @Transactional public void finalizarEnvioLocal(long trabajo,String fase,Integer nativo,String detalle){
  if(!Set.of("FINALIZADO_COLA","FINALIZADO_IMPRESORA","CANCELADO","ERROR").contains(fase))throw new IllegalArgumentException("Resultado no terminal.");
  bloquear();
  var rows=jdbc.queryForList("""
   SELECT t.id_pedido,t.id_operador,p.estado,p.version,h.actor_tipo,e.estado AS envio_estado
   FROM lamontana.trabajo_impresion t JOIN lamontana.pedido p USING(id_pedido)
   JOIN lamontana.envio_impresion_local e USING(id_trabajo_impresion)
   JOIN lamontana.historial_trabajo_impresion th ON th.id_trabajo_impresion=t.id_trabajo_impresion AND th.accion='INICIAR_TRABAJO'
   JOIN lamontana.historial_estado_pedido h ON h.id_evento=th.id_evento_pedido
   WHERE t.id_trabajo_impresion=? AND t.modo='LOCAL' AND t.estado='IMPRIMIENDO' FOR UPDATE OF t,p,e
   """,trabajo);
  if(rows.isEmpty())return;var row=rows.get(0);
  if(ImpresionLocalService.TERMINALES.contains(row.get("envio_estado")))return;
  String estado=fase.startsWith("FINALIZADO_")?"COMPLETADO":fase;
  String accion=estado.equals("COMPLETADO")?"COMPLETAR_TRABAJO":estado.equals("ERROR")?"ERROR_TRABAJO":"CANCELAR_TRABAJO";
  String evidencia=fase.equals("FINALIZADO_COLA")?"COLA":fase.equals("FINALIZADO_IMPRESORA")?"IMPRESORA":null;
  Instant ahora=Instant.now();Timestamp fecha=Timestamp.from(ahora);UUID op=UUID.randomUUID();
  jdbc.update("UPDATE lamontana.envio_impresion_local SET estado=?,id_nativo=COALESCE(?,id_nativo),evidencia=?,detalle=?,version=version+1,origen_registro='SISTEMA_IMPRESION',id_actor=NULL,actualizada_en=? WHERE id_trabajo_impresion=?",fase,nativo,evidencia,detalle,fecha,trabajo);
  jdbc.update("UPDATE lamontana.trabajo_impresion SET estado=?,fecha_fin=? WHERE id_trabajo_impresion=?",estado,fecha,trabajo);
  jdbc.update("UPDATE lamontana.pedido SET version=version+1 WHERE id_pedido=?",row.get("id_pedido"));
  String mensaje=estado.equals("COMPLETADO")?"La cola local informó el fin del trabajo. Falta controlar su calidad.":"La imprenta debe revisar una incidencia de impresión; el pedido sigue en producción.";
  long event=jdbc.queryForObject("""
   INSERT INTO lamontana.historial_estado_pedido(id_pedido,id_actor,id_operacion,huella,estado_destino,motivo,fecha,estado_origen,version_pedido,accion,mensaje_cliente,actor_nombre,actor_tipo,origen_registro)
   VALUES(?,?,?,?,?,?,?,?,?,?,?,'Sistema de impresión',?,'SISTEMA_IMPRESION') RETURNING id_evento
   """,Long.class,row.get("id_pedido"),row.get("id_operador"),op,huella(List.of(trabajo,fase,op)),row.get("estado"),detalle,fecha,row.get("estado"),((Number)row.get("version")).longValue()+1,accion,mensaje,row.get("actor_tipo"));
  jdbc.update("INSERT INTO lamontana.historial_trabajo_impresion(id_trabajo_impresion,id_evento_pedido,accion,estado_origen,estado_destino,id_actor,actor_nombre,motivo,fecha,origen_registro) VALUES(?,?,?,'IMPRIMIENDO',?,?,'Sistema de impresión',?,?,'SISTEMA_IMPRESION')",trabajo,event,accion,estado,row.get("id_operador"),detalle,fecha);
 }
 private Cobertura cobertura(String nombre,String previo,String sena,BigDecimal aplicado){var requerido=new BigDecimal(previo).add(new BigDecimal(sena));return new Cobertura(nombre,requerido.toPlainString(),aplicado.toPlainString(),requerido.subtract(aplicado).max(BigDecimal.ZERO).toPlainString());}
 private List<String> bloqueos(PedidoService.Detalle p,boolean permiso){
  var out=new ArrayList<String>();if(!permiso)out.add("Se requiere el permiso para gestionar producción.");
  if(!Set.of("APROBADO","EN_PRODUCCION").contains(p.estado()))out.add("Sólo se inicia producción después de la aprobación y antes de superar calidad.");
  if(!jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.sucursal WHERE codigo_publico=? AND estado='ACTIVA')",Boolean.class,p.oferta().sucursal().codigoPublico()))out.add("La sucursal está desactivada: no admite nuevos trabajos.");
  if(cobertura(p).stream().anyMatch(c->new BigDecimal(c.pendiente()).signum()>0))out.add("Falta anticipo acreditado y aplicado por los medios admitidos en las condiciones aceptadas. Un comprobante o dinero sin aplicar no habilita producción.");
  if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT lamontana.cobro_bloquea_produccion(?)",Boolean.class,p.numero())))out.add("El plazo económico o una intervención administrativa bloquea la producción. Los archivos no están autorizados.");
  return List.copyOf(out);
 }
 private String bloqueoItem(Trabajo t){if(t==null)return null;return switch(t.estado()){
  case "IMPRIMIENDO"->"Este ítem ya tiene un trabajo en curso.";
  case "COMPLETADO"->t.calidad()==null?"Controlá la calidad del trabajo terminado.":t.calidad().resultado()==Resultado.APROBADO?"Este ítem ya superó calidad.":null;
  default->null;
 };}
 private List<RecursosRepositorio.Impresora> impresoras(PedidoService.Detalle p){return impresoras(p,sucursalProductiva(p.numero()).codigoPublico());}
 private List<RecursosRepositorio.Impresora> impresoras(PedidoService.Detalle p,UUID sucursal){long version=jdbc.queryForObject("SELECT id_configuracion_version FROM lamontana.pedido_actual WHERE id_pedido=?",Long.class,p.numero());return recursos.leer(version).impresoras().stream().filter(i->sucursal.equals(i.sucursal())).toList();}
 private SucursalProductiva sucursalProductiva(long pedido){return jdbc.queryForObject("SELECT s.codigo_publico,s.nombre FROM lamontana.pedido_actual p JOIN lamontana.sucursal s USING(id_sucursal) WHERE p.id_pedido=?",(r,n)->new SucursalProductiva(r.getObject(1,UUID.class),r.getString(2)),pedido);}
 private List<SucursalProductiva> destinosProductivos(PedidoService.Detalle p){long version=jdbc.queryForObject("SELECT id_configuracion_version FROM lamontana.pedido_actual WHERE id_pedido=?",Long.class,p.numero());var ubicaciones=recursos.leer(version).impresoras().stream().filter(i->i.sucursal()!=null&&i.estado().equals("OPERATIVA")&&i.retiradaEn()==null).map(RecursosRepositorio.Impresora::sucursal).collect(java.util.stream.Collectors.toSet());return jdbc.query("SELECT codigo_publico,nombre FROM lamontana.sucursal WHERE estado='ACTIVA' ORDER BY nombre",(r,n)->new SucursalProductiva(r.getObject(1,UUID.class),r.getString(2))).stream().filter(s->ubicaciones.contains(s.codigoPublico())).toList();}
 private boolean esAdministrador(String correo){return "ADMIN_ADMIN".equals(jdbc.queryForObject("SELECT r.codigo FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol) WHERE u.correo=?",String.class,correo));}
 private List<String> motivos(RecursosRepositorio.Impresora i,CotizacionService.ItemCotizado item,OperacionImpresoraService.Estado estado){return motivos(i,item,estado,true);}
 private List<String> motivos(RecursosRepositorio.Impresora i,CotizacionService.ItemCotizado item,OperacionImpresoraService.Estado estado,boolean comprobarPapel){
  var razones=new ArrayList<String>();var t=item.trabajo();
  if(i.retiradaEn()!=null)razones.add("Equipo retirado en esta configuración.");else if(!i.estado().equals("OPERATIVA"))razones.add("El motor no lo declara operativo.");
  if(!estado.habilitada())razones.add("Deshabilitada para nuevos trabajos.");
  if(!i.formatos().contains(t.formato()))razones.add("No admite el formato "+item.formato()+".");
  if(t.color().name().equals("COLOR")&&!i.admiteColor())razones.add("Este trabajo requiere color.");
  if(t.dobleFaz()&&!i.admiteDobleFaz())razones.add("Este trabajo requiere doble faz.");
  if(item.precio().hojas()>i.capacidadHojas())razones.add("El trabajo supera la capacidad declarada.");
  if(comprobarPapel&&estado.hojas()!=null&&estado.hojas()<item.precio().hojas())razones.add("No alcanza el saldo de papel registrado: recargá o corregí el conteo.");
  return List.copyOf(razones);
 }
 private List<Registro> trabajos(long pedido,UUID item){return jdbc.query("""
  SELECT t.*,o.codigo_publico AS origen,a.codigo_publico AS archivo FROM lamontana.trabajo_impresion t
  JOIN lamontana.cotizacion_item ci USING(id_cotizacion_item) JOIN lamontana.archivo_almacenado a USING(id_archivo_almacenado)
  LEFT JOIN lamontana.trabajo_impresion o ON o.id_trabajo_impresion=t.id_trabajo_origen
  WHERE t.id_pedido=? AND ci.codigo_publico=? ORDER BY t.id_trabajo_impresion
  """,(r,n)->{long id=r.getLong("id_trabajo_impresion");var c=jdbc.query("SELECT * FROM lamontana.control_calidad WHERE id_trabajo_impresion=?",(s,x)->new Calidad(Resultado.valueOf(s.getString("resultado")),new Checklist(s.getBoolean("impresion_completa"),s.getBoolean("calidad_correcta"),s.getBoolean("alineacion_correcta"),s.getBoolean("orden_correcto"),s.getBoolean("terminaciones_correctas")),s.getString("observaciones"),s.getString("inspector_nombre"),s.getTimestamp("fecha").toInstant(),s.getString("modalidad_confirmacion"),s.getString("requisitos")==null?null:json.readValue(s.getString("requisitos"),Requisitos.class)),id);
   var history=jdbc.query("SELECT accion,estado_origen,estado_destino,actor_nombre,motivo,fecha FROM lamontana.historial_trabajo_impresion WHERE id_trabajo_impresion=? ORDER BY id_historial_trabajo",(s,x)->new Evento(s.getString(1),s.getString(2),s.getString(3),s.getString(4),s.getString(5),s.getTimestamp(6).toInstant()),id);
   return new Registro(id,new Trabajo(r.getObject("codigo_publico",UUID.class),id,r.getObject("origen",UUID.class),r.getString("tipo"),r.getString("estado"),r.getObject("archivo",UUID.class),r.getString("impresora_nombre"),r.getString("motivo_excepcion"),r.getString("operador_nombre"),r.getTimestamp("fecha_inicio").toInstant(),r.getTimestamp("fecha_fin")==null?null:r.getTimestamp("fecha_fin").toInstant(),c.isEmpty()?null:c.get(0),history,r.getString("modo"),impresionLocal==null?null:impresionLocal.estado(id)));
  },pedido,item);}
 private Registro trabajo(PedidoService.Detalle p,UUID id){return p.oferta().items().stream().flatMap(i->trabajos(p.numero(),i.codigoPublico()).stream()).filter(t->t.vista().codigoPublico().equals(id)).findFirst().orElseThrow(()->error(HttpStatus.NOT_FOUND,"El trabajo no pertenece a este pedido."));}
 private void evento(PedidoService.Detalle p,Actor a,UUID op,String hash,long trabajo,String accion,String origenTrabajo,String destinoTrabajo,String estado,String motivo,String publico,Instant fecha){
  jdbc.update("UPDATE lamontana.pedido SET estado=?,version=version+1 WHERE id_pedido=?",estado,p.numero());
  long evento=jdbc.queryForObject("INSERT INTO lamontana.historial_estado_pedido(id_pedido,id_actor,id_operacion,huella,estado_destino,motivo,fecha,estado_origen,version_pedido,accion,mensaje_cliente,actor_nombre,actor_tipo) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id_evento",Long.class,p.numero(),a.id(),op,hash,estado,motivo.strip(),Timestamp.from(fecha),p.estado(),p.version()+1,accion,publico,a.nombre(),a.rol());
  jdbc.update("INSERT INTO lamontana.historial_trabajo_impresion(id_trabajo_impresion,id_evento_pedido,accion,estado_origen,estado_destino,id_actor,actor_nombre,motivo,fecha) VALUES (?,?,?,?,?,?,?,?,?)",trabajo,evento,accion,origenTrabajo,destinoTrabajo,a.id(),a.nombre(),motivo.strip(),Timestamp.from(fecha));
 }
 private boolean recuperar(UUID op,String hash,PedidoService.Detalle p,Actor a){var old=jdbc.query("SELECT id_pedido,id_actor,huella FROM lamontana.historial_estado_pedido WHERE id_operacion=? UNION ALL SELECT id_pedido,id_autor,huella FROM lamontana.observacion_interna WHERE id_operacion=?",(r,n)->new Object[]{r.getLong(1),r.getLong(2),r.getString(3)},op,op);if(old.isEmpty())return false;var v=old.get(0);if(old.size()!=1||(long)v[0]!=p.numero()||(long)v[1]!=a.id()||!hash.equals(v[2]))throw conflicto("La operación ya se utilizó con otros datos.");return true;}
 private Actor actor(String correo){return jdbc.queryForObject("SELECT u.id_usuario,u.nombre||' '||u.apellido,r.codigo FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol) WHERE lower(u.correo)=lower(?) AND u.estado='ACTIVO' AND r.activo",(r,n)->new Actor(r.getLong(1),r.getString(2),r.getString(3)),correo);}
 private void bloquear(){for(long id:new long[]{764003,764001,764002,764004})jdbc.execute("SELECT pg_advisory_xact_lock("+id+")");}
 private void version(PedidoService.Detalle p,long v){if(p.version()!=v)throw conflicto("El pedido cambió. Actualizá su estado antes de registrar otro hecho.");}
 private void texto(String v){if(v==null||v.isBlank()||v.length()>500||v.codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\r'&&c!='\t'))throw error(HttpStatus.BAD_REQUEST,"Completá el motivo sin caracteres de control.");}
 private String motivo(String v,String predeterminado,boolean requerido){if(!requerido&&(v==null||v.isBlank()))return predeterminado;texto(v);return v.strip();}
 private void confirmar(boolean v){if(!v)throw error(HttpStatus.BAD_REQUEST,"Confirmá el hecho manual que estás registrando.");}
 private String huella(Object v){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsString(v).getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 private ResponseStatusException conflicto(String m){return error(HttpStatus.CONFLICT,m);}
 private ResponseStatusException error(HttpStatus status,String m){return new ResponseStatusException(status,m);}
}
