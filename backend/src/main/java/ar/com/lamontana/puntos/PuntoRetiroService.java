package ar.com.lamontana.puntos;
import static ar.com.lamontana.puntos.PuntoRetiroController.*;
import ar.com.lamontana.entregas.*;
import ar.com.lamontana.entregas.EntregaController.*;
import ar.com.lamontana.pedidos.PedidoService;
import ar.com.lamontana.configuracion.ConfiguracionController.MedioPago;
import ar.com.lamontana.pagos.PagoService.DestinoCobro;
import ar.com.lamontana.pagos.*;
import ar.com.lamontana.identidad.CredencialService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PuntoRetiroService {
 private final JdbcTemplate jdbc;private final PasswordEncoder encoder;private final CredencialService credenciales;private final EntregaService entregas;private final PedidoService pedidos;private final PagoService pagos;private final CodigoRetiroService codigos;private final JsonMapper json=JsonMapper.builder().build();
 public PuntoRetiroService(JdbcTemplate jdbc,PasswordEncoder encoder,CredencialService credenciales,EntregaService entregas,PedidoService pedidos,PagoService pagos,CodigoRetiroService codigos){this.jdbc=jdbc;this.encoder=encoder;this.credenciales=credenciales;this.entregas=entregas;this.pedidos=pedidos;this.pagos=pagos;this.codigos=codigos;}
 public record Cuenta(String usuario,String correo,String responsable,boolean activa,boolean cobros,long version,Instant creadaEn){}
 public record Punto(UUID punto,String codigo,String nombre,Cuenta cuenta){}
 public record Contexto(UUID punto,String nombre,String responsable,boolean cobros,long porLlegar,long disponibles,long entregados,long entregadosHoy){}
 public record Fila(UUID pedido,long numero,long version,String cliente,String correo,String estado,String recorrido,String saldo,String medio,Instant movimiento,String franja,boolean puedeRecibir,boolean entregaDocumentada){}
 public record Bandeja(List<Fila> pedidos,long total,int pagina){}
 public record Trabajo(String nombre,int paginas,int copias){}
 public record PagoRegistrado(String medio,String importe,String referencia,PagoService.CobroEnPunto destinoCobro){}
 public record Ficha(Fila pedido,List<Trabajo> trabajos,EntregaService.Vista entrega,List<MedioPago> medios,
  List<MedioPago> mediosSaldo,String sucursalOrigen,List<PagoRegistrado> pagos,List<FinanzasPunto.Cuenta> cuentas,boolean transferenciaPendiente,UUID avisoPendiente,boolean comprobanteValido){}
 public record Movimiento(long pedido,String tipo,String importe,String medio,String referencia,String responsable,Instant fecha,boolean enPunto,String destinoCobro,String estado,UUID codigo,UUID cotizacion,String verificador,boolean puedeVerificar,boolean entregaDocumentada){}
 public record Finanzas(String pendiente,String efectivo,String transferencia,long total,List<Movimiento> movimientos,int pagina,String desde,String hasta,String directa,String recibido,String gestionado){}
 record Acceso(long punto,long usuario,UUID publico,String nombre,String responsable,boolean cobros){}
 private void locks(){for(long l:new long[]{764003,764001,764002,764004})jdbc.execute("SELECT pg_advisory_xact_lock("+l+")");}
 long admin(String correo){var ids=jdbc.query("SELECT u.id_usuario FROM lamontana.usuario u JOIN lamontana.rol r USING(id_rol) WHERE u.correo=? AND u.estado='ACTIVO' AND r.codigo='ADMIN_ADMIN' AND r.activo",(r,n)->r.getLong(1),correo);if(ids.isEmpty())throw error(HttpStatus.FORBIDDEN,"Sólo administración puede gestionar estas cuentas.");return ids.get(0);}
 static final String NOMBRE="coalesce((SELECT v.definicion->>'nombre' FROM lamontana.red_punto_actual a JOIN lamontana.version_red_punto v USING(id_version_red_punto) WHERE a.id_punto_entrega=pt.id_punto_entrega),(SELECT d.nombre FROM lamontana.configuracion_definicion_punto d JOIN lamontana.configuracion_version v USING(id_configuracion_version) WHERE d.id_punto_entrega=pt.id_punto_entrega AND v.estado IN ('ACTIVA','HISTORICA') ORDER BY (v.estado='ACTIVA') DESC,v.numero_version DESC LIMIT 1),pt.codigo)";
 @Transactional(readOnly=true) public List<Punto> cuentas(String correo){admin(correo);return jdbc.query("SELECT pt.codigo_publico,pt.codigo,"+NOMBRE+" AS nombre,u.alias_acceso,u.correo,cp.* FROM lamontana.punto_entrega pt LEFT JOIN lamontana.cuenta_punto cp USING(id_punto_entrega) LEFT JOIN lamontana.usuario u USING(id_usuario) ORDER BY pt.codigo",(r,n)->new Punto(r.getObject("codigo_publico",UUID.class),r.getString("codigo"),r.getString("nombre"),r.getString("alias_acceso")==null?null:new Cuenta(r.getString("alias_acceso"),r.getString("correo"),r.getString("responsable"),r.getBoolean("activa"),r.getBoolean("cobros"),r.getLong("version"),r.getTimestamp("creada_en").toInstant())));}
 private Punto punto(UUID id,String correo){return cuentas(correo).stream().filter(p->p.punto().equals(id)).findFirst().orElseThrow(()->error(HttpStatus.NOT_FOUND,"Punto inexistente."));}
 @Transactional public Punto crear(UUID id,Alta in,String correo){locks();long actor=admin(correo);String hash=hash(List.of(id,in.usuario(),in.correo().strip().toLowerCase(Locale.ROOT),in.responsable().strip(),in.cobros()));
  if(replay(in.operacion(),id,actor,hash)){var pass=jdbc.queryForObject("SELECT u.hash_contrasena FROM lamontana.cuenta_punto cp JOIN lamontana.punto_entrega pt USING(id_punto_entrega) JOIN lamontana.usuario u USING(id_usuario) WHERE pt.codigo_publico=?",String.class,id);if(!encoder.matches(in.contrasena(),pass))throw error(HttpStatus.CONFLICT,"La cuenta ya fue creada con otras credenciales.");return punto(id,correo);}
  var p=punto(id,correo);if(p.cuenta()!=null)throw error(HttpStatus.CONFLICT,"Este punto ya tiene su única cuenta.");
  if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.usuario WHERE correo=? OR alias_acceso=?)",Boolean.class,in.correo().strip().toLowerCase(Locale.ROOT),in.usuario())))throw error(HttpStatus.CONFLICT,"El usuario o correo ya está utilizado.");
  long user=jdbc.queryForObject("INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,alias_acceso,hash_contrasena,nombre,apellido,estado,debe_cambiar_contrasena) SELECT ?,id_rol,?,?,?,?,?,'ACTIVO',true FROM lamontana.rol WHERE codigo='EMPLEADO' RETURNING id_usuario",Long.class,UUID.randomUUID(),in.correo().strip().toLowerCase(Locale.ROOT),in.usuario(),encoder.encode(in.contrasena()),p.nombre().substring(0,Math.min(100,p.nombre().length())),in.responsable().strip());
  jdbc.update("INSERT INTO lamontana.cuenta_punto(id_punto_entrega,id_usuario,responsable,cobros) SELECT id_punto_entrega,?,?,? FROM lamontana.punto_entrega WHERE codigo_publico=?",user,in.responsable().strip(),in.cobros(),id);evento(in.operacion(),id,actor,"CREAR",hash);return punto(id,correo);
 }
 @Transactional public Punto cambiar(UUID id,Cambio in,String correo){locks();long actor=admin(correo);String hash=hash(List.of(id,in));if(replay(in.operacion(),id,actor,hash))return punto(id,correo);var p=punto(id,correo);if(p.cuenta()==null||p.cuenta().version()!=in.version())throw error(HttpStatus.CONFLICT,"La cuenta cambió. Actualizá antes de continuar.");
  long user=jdbc.queryForObject("SELECT cp.id_usuario FROM lamontana.cuenta_punto cp JOIN lamontana.punto_entrega pt USING(id_punto_entrega) WHERE pt.codigo_publico=?",Long.class,id);
  jdbc.update("UPDATE lamontana.cuenta_punto SET responsable=?,activa=?,cobros=?,version=version+1 WHERE id_usuario=?",in.responsable().strip(),in.activa(),in.cobros(),user);jdbc.update("UPDATE lamontana.usuario SET apellido=?,estado=?,version=version+1,fecha_desactivacion=CASE WHEN ? THEN NULL ELSE clock_timestamp() END WHERE id_usuario=?",in.responsable().strip(),in.activa()?"ACTIVO":"DESACTIVADO",in.activa(),user);credenciales.revocar(user);evento(in.operacion(),id,actor,"ACTUALIZAR",hash);return punto(id,correo);
 }
 private boolean replay(UUID op,UUID point,long actor,String hash){var rows=jdbc.query("SELECT pt.codigo_publico,e.id_actor,e.huella FROM lamontana.evento_cuenta_punto e JOIN lamontana.punto_entrega pt USING(id_punto_entrega) WHERE e.id_operacion=?",(r,n)->new Object[]{r.getObject(1,UUID.class),r.getLong(2),r.getString(3)},op);if(rows.isEmpty())return false;var row=rows.get(0);if(!row[0].equals(point)||(long)row[1]!=actor||!row[2].equals(hash))throw error(HttpStatus.CONFLICT,"La operación ya se utilizó con otros datos.");return true;}
 private void evento(UUID op,UUID point,long actor,String action,String hash){jdbc.update("INSERT INTO lamontana.evento_cuenta_punto(id_operacion,id_punto_entrega,id_actor,accion,huella) SELECT ?,id_punto_entrega,?,?,? FROM lamontana.punto_entrega WHERE codigo_publico=?",op,actor,action,hash,point);}
 Acceso acceso(String correo){var rows=jdbc.query("SELECT cp.*,pt.codigo_publico,"+NOMBRE+" AS nombre FROM lamontana.cuenta_punto cp JOIN lamontana.usuario u USING(id_usuario) JOIN lamontana.punto_entrega pt USING(id_punto_entrega) WHERE u.correo=? AND u.estado='ACTIVO' AND cp.activa",(r,n)->new Acceso(r.getLong("id_punto_entrega"),r.getLong("id_usuario"),r.getObject("codigo_publico",UUID.class),r.getString("nombre"),r.getString("responsable"),r.getBoolean("cobros")),correo);if(rows.isEmpty())throw error(HttpStatus.FORBIDDEN,"No hay un punto activo asignado a esta cuenta.");return rows.get(0);}
 private static final String FROM=" FROM lamontana.pedido_actual p JOIN lamontana.destinatario_cotizacion u USING(id_cotizacion) JOIN lamontana.cotizacion c USING(id_cotizacion) JOIN lamontana.reserva_entrega r USING(id_pedido) JOIN lamontana.punto_entrega pt ON pt.codigo_publico=r.destino_publico WHERE pt.id_punto_entrega=? AND r.modalidad='RETIRO_PUNTO_ENTREGA' AND r.estado IN ('ACTIVA','CUMPLIDA') ";
 private static final String TRANSIT="p.estado='LISTO_PARA_ENTREGA' AND lamontana.estado_logistico(p.id_pedido)='EN_VIAJE'",READY="p.estado='LISTO_PARA_ENTREGA' AND lamontana.estado_logistico(p.id_pedido)='DISPONIBLE_PUNTO'",DONE="p.estado IN ('ENTREGADO','CERRADO')";
 private static final String SIN_PRESENTAR="EXISTS(SELECT 1 FROM lamontana.recorrido_reparto_pedido rp WHERE rp.id_pedido=p.id_pedido AND rp.presentado_en IS NULL)";
 private static final String SELECT="SELECT p.codigo_publico,p.id_pedido,p.version,u.nombre AS cliente,u.correo,p.estado,lamontana.estado_logistico(p.id_pedido) AS recorrido,greatest(p.total-coalesce((SELECT sum(n.neto) FROM lamontana.aplicacion_pago_neta n WHERE n.id_cotizacion=p.id_cotizacion),0),0) AS saldo,c.oferta->>'medioPago' AS medio,coalesce((SELECT max(h.fecha) FROM lamontana.historial_estado_pedido h WHERE h.id_pedido=p.id_pedido),p.confirmada_en) AS movimiento,r.fecha_local||' · '||r.apertura||'–'||r.cierre AS franja,("+TRANSIT+" AND NOT "+SIN_PRESENTAR+") AS puede_recibir,EXISTS(SELECT 1 FROM lamontana.entrega_aviso_punto ep WHERE ep.id_pedido=p.id_pedido) AS entrega_documentada";
 private Fila fila(java.sql.ResultSet r,int n)throws java.sql.SQLException{return new Fila(r.getObject("codigo_publico",UUID.class),r.getLong("id_pedido"),r.getLong("version"),r.getString("cliente"),r.getString("correo"),r.getString("estado"),r.getString("recorrido"),r.getBigDecimal("saldo").toPlainString(),r.getString("medio"),r.getTimestamp("movimiento").toInstant(),r.getString("franja"),r.getBoolean("puede_recibir"),r.getBoolean("entrega_documentada"));}
 @Transactional(readOnly=true) public Contexto contexto(String correo){
  var a=acceso(correo);var zona=ZoneId.of("America/Argentina/Buenos_Aires");var hoy=LocalDate.now(zona);
  long entregadosHoy=jdbc.queryForObject("SELECT count(*)"+FROM+" AND ("+DONE+") AND EXISTS(SELECT 1 FROM lamontana.entrega e WHERE e.id_pedido=p.id_pedido AND e.fecha_entrega>=? AND e.fecha_entrega<?)",Long.class,a.punto(),Timestamp.from(hoy.atStartOfDay(zona).toInstant()),Timestamp.from(hoy.plusDays(1).atStartOfDay(zona).toInstant()));
  return new Contexto(a.publico(),a.nombre(),a.responsable(),a.cobros(),contar(a,TRANSIT),contar(a,READY),contar(a,DONE),entregadosHoy);
 }
 private long contar(Acceso a,String condition){return jdbc.queryForObject("SELECT count(*)"+FROM+" AND ("+condition+")",Long.class,a.punto());}
 @Transactional public Bandeja buscar(Buscar in,String correo){locks();var a=acceso(correo);String state=switch(in.estado()){case "POR_LLEGAR"->TRANSIT;case "DISPONIBLES"->READY;case "ENTREGADOS"->DONE;default->throw error(HttpStatus.BAD_REQUEST,"Estado inválido.");};if(in.pagina()>100000)throw error(HttpStatus.BAD_REQUEST,"Página inválida.");String text=in.texto()==null?"":in.texto().strip();var args=new ArrayList<Object>();args.add(a.punto());String filter=" AND ("+state+")";
  if("ENTREGADOS".equals(in.estado())&&in.periodo()!=null){
   var hoy=LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));
   var inicio=switch(in.periodo()){case "HOY"->hoy;case "AYER"->hoy.minusDays(1);case "SEMANA"->hoy.minusDays(6);default->throw error(HttpStatus.BAD_REQUEST,"Período inválido.");};
   var fin="AYER".equals(in.periodo())?inicio.plusDays(1):hoy.plusDays(1);
   filter+=" AND EXISTS(SELECT 1 FROM lamontana.entrega e WHERE e.id_pedido=p.id_pedido AND e.fecha_entrega>=? AND e.fecha_entrega<?)";
   var zona=ZoneId.of("America/Argentina/Buenos_Aires");
   args.add(Timestamp.from(inicio.atStartOfDay(zona).toInstant()));args.add(Timestamp.from(fin.atStartOfDay(zona).toInstant()));
  }
  if(text.toUpperCase(Locale.ROOT).matches("[A-HJ-NP-Z2-9]{8}")){
   var found=jdbc.query("SELECT p.codigo_publico"+FROM+" AND ("+TRANSIT+" OR "+READY+") AND EXISTS(SELECT 1 FROM lamontana.codigo_entrega ce WHERE ce.id_pedido=p.id_pedido AND ce.revocado_en IS NULL AND ce.utilizado_en IS NULL)", (r,n)->r.getObject(1,UUID.class),a.punto());
   UUID match=null;for(UUID id:found){long number=jdbc.queryForObject("SELECT id_pedido FROM lamontana.pedido WHERE codigo_publico=?",Long.class,id);codigos.asegurar(number);var secrets=jdbc.query("SELECT codigo_publico,codigo_cifrado FROM lamontana.codigo_entrega WHERE id_pedido=? AND revocado_en IS NULL AND utilizado_en IS NULL",(r,n)->new Object[]{r.getObject(1,UUID.class),r.getString(2)},number);for(var secret:secrets)if(secret[1]!=null&&MessageDigest.isEqual(codigos.texto((UUID)secret[0],(String)secret[1]).getBytes(StandardCharsets.UTF_8),text.toUpperCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)))match=id;}
   if(match!=null){filter+=" AND p.codigo_publico=?";args.add(match);}else{filter+=" AND lower(u.nombre) LIKE ?";args.add("%"+text.toLowerCase(Locale.ROOT)+"%");}
  }else if(!text.isBlank()){filter+=" AND (lower(u.nombre) LIKE ? OR lower(u.correo) LIKE ? OR ('PED-'||p.id_pedido) ILIKE ? OR p.id_pedido::text=?)";String query="%"+text.toLowerCase(Locale.ROOT)+"%";args.addAll(List.of(query,query,query,text));}
  long count=jdbc.queryForObject("SELECT count(*)"+FROM+filter,Long.class,args.toArray());args.add(in.pagina()*25);var rows=jdbc.query(SELECT+FROM+filter+" ORDER BY puede_recibir DESC,"+("ENTREGADOS".equals(in.estado())?"(SELECT max(e.fecha_entrega) FROM lamontana.entrega e WHERE e.id_pedido=p.id_pedido)":"movimiento")+" DESC,p.id_pedido DESC LIMIT 25 OFFSET ?",this::fila,args.toArray());return new Bandeja(rows,count,in.pagina());
 }
 @Transactional public Ficha ficha(UUID id,String correo){
  locks();var a=acceso(correo);CuentaPuntoAcceso.pedido(jdbc,correo,id);
  var p=pedidos.detalle(id,correo,true);
  var row=jdbc.queryForObject(SELECT+FROM+" AND p.codigo_publico=?",this::fila,a.punto(),id);
  var d=entregas.consultar(id,correo,true);
  var pago=a.cobros()?pagos.vista(p.cotizacion(),correo,true):null;
  var medios=pago==null?List.<MedioPago>of():pago.mediosRecepcion();
  var cuentas=FinanzasPunto.cuentas(jdbc,a.punto(),p.oferta().sucursal().codigoPublico(),false);
  if(cuentas.isEmpty())medios=medios.stream().filter(m->m!=MedioPago.TRANSFERENCIA).toList();
  List<MedioPago> mediosSaldo;
  if(!"DISPONIBLE_PUNTO".equals(row.recorrido())||new BigDecimal(d.saldo()).signum()<=0)mediosSaldo=List.of();
  else mediosSaldo=medios.stream().filter(m->entregas.bloqueoCobroPunto(p,m,correo)==null).toList();
  var registrados=pago==null?List.<PagoRegistrado>of():pago.pagos().stream()
    .filter(x->x.destinoCobro()!=null)
    .map(x->new PagoRegistrado(x.medio(),x.importe(),x.referencia(),x.destinoCobro())).toList();
  var aviso=jdbc.query("""
    SELECT i.codigo_publico,EXISTS(SELECT 1 FROM lamontana.comprobante_pago cp
     JOIN lamontana.archivo_almacenado ar USING(id_archivo_almacenado)
     WHERE cp.id_intento_pago=i.id_intento_pago AND ar.estado='VALIDO')
    FROM lamontana.aviso_punto ap JOIN lamontana.intento_pago i USING(id_intento_pago)
    JOIN lamontana.cotizacion c USING(id_cotizacion)
    JOIN lamontana.instruccion_punto ins ON ins.operacion=ap.instruccion
    LEFT JOIN lamontana.resolucion_intento_pago r USING(id_intento_pago)
    WHERE c.codigo_publico=? AND ins.id_punto_entrega=? AND r.id_intento_pago IS NULL
    ORDER BY ap.fecha DESC LIMIT 1
    """,(r,n)->new Object[]{r.getObject(1,UUID.class),r.getBoolean(2)},p.cotizacion(),a.punto());
  return new Ficha(row,p.oferta().items().stream().map(i->new Trabajo(i.documento().nombre(),i.trabajo().paginas(),i.trabajo().copias())).toList(),
    d,medios,mediosSaldo,p.oferta().sucursal().nombre(),registrados,cuentas,
    Boolean.TRUE.equals(jdbc.queryForObject("""
      SELECT EXISTS(SELECT 1 FROM lamontana.intento_pago i
       LEFT JOIN lamontana.resolucion_intento_pago r USING(id_intento_pago)
       WHERE i.id_cotizacion=(SELECT id_cotizacion FROM lamontana.pedido_actual WHERE codigo_publico=?)
        AND r.id_intento_pago IS NULL)
      """,Boolean.class,id)),aviso.isEmpty()?null:(UUID)aviso.get(0)[0],!aviso.isEmpty()&&(boolean)aviso.get(0)[1]);
 }
 @Transactional public Bandeja recibir(Recepcion in,String correo){locks();var a=acceso(correo);if(in.pedidos().stream().map(PedidoLote::pedido).distinct().count()!=in.pedidos().size())throw error(HttpStatus.BAD_REQUEST,"No repitas pedidos.");String hash=hash(in.pedidos().stream().sorted(Comparator.comparing(PedidoLote::pedido)).toList());var old=jdbc.query("SELECT id_usuario,huella FROM lamontana.recepcion_lote_punto WHERE id_operacion=?",(r,n)->new Object[]{r.getLong(1),r.getString(2)},in.operacion());if(!old.isEmpty()){if((long)old.get(0)[0]!=a.usuario()||!old.get(0)[1].equals(hash))throw error(HttpStatus.CONFLICT,"La operación ya tiene otros datos.");return buscar(new Buscar("POR_LLEGAR","",0),correo);}
  for(var p:in.pedidos()){
   CuentaPuntoAcceso.pedido(jdbc,correo,p.pedido());
   if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT "+SIN_PRESENTAR+" FROM lamontana.pedido p WHERE p.codigo_publico=?",Boolean.class,p.pedido())))
    throw error(HttpStatus.CONFLICT,"El rider todavía no presentó este pedido en el punto.");
  }
  for(var p:in.pedidos())entregas.mover(p.pedido(),new ar.com.lamontana.entregas.EntregaController.Movimiento(UUID.nameUUIDFromBytes((in.operacion()+":"+p.pedido()).getBytes(StandardCharsets.UTF_8)),p.version(),Accion.LLEGAR_PUNTO,null,true),correo);
  jdbc.update("INSERT INTO lamontana.recepcion_lote_punto VALUES (?,?,?,?,?,?)",in.operacion(),a.punto(),a.usuario(),hash,in.pedidos().size(),Timestamp.from(Instant.now()));return buscar(new Buscar("POR_LLEGAR","",0),correo);
 }
 @Transactional public EntregaService.Validacion entregar(UUID id,Recibir in,String correo){locks();acceso(correo);CuentaPuntoAcceso.pedido(jdbc,correo,id);var v=entregas.recibir(id,in,correo);if(v.aceptado()&&v.vista().cierre()==null&&v.vista().bloqueosCierre().isEmpty()){var closed=entregas.cerrar(id,new Cerrar(UUID.nameUUIDFromBytes((in.operacion()+":cerrar").getBytes(StandardCharsets.UTF_8)),v.vista().version(),null,true),correo);return new EntregaService.Validacion(closed,true,"Pedido entregado y cerrado.");}return v;}
 @Transactional public EntregaService.Validacion efectivo(UUID id,CobrarEntregar in,String correo){locks();acceso(correo);CuentaPuntoAcceso.pedido(jdbc,correo,id);return entregas.cobrarEntregar(id,in,correo);}
 @Transactional public EntregaService.Validacion cobrarEntrega(UUID id,CobrarEntrega in,String correo){
  locks();var a=acceso(correo);
  if(!a.cobros())throw error(HttpStatus.FORBIDDEN,"Esta cuenta no tiene habilitados los cobros.");
  CuentaPuntoAcceso.pedido(jdbc,correo,id);
  return entregas.cobrarEntregaPunto(id,in,correo);
 }
 @Transactional public EntregaService.Validacion entregaConAviso(UUID id,EntregarConAviso in,String correo){
  locks();var a=acceso(correo);if(!a.cobros())throw error(HttpStatus.FORBIDDEN,"Cobros deshabilitados.");
  CuentaPuntoAcceso.pedido(jdbc,correo,id);return entregas.entregarConAviso(id,in,correo);
 }
 @Transactional public EntregaService.Validacion validarCodigo(UUID id,ar.com.lamontana.entregas.EntregaController.Validar in,String correo){
  locks();acceso(correo);CuentaPuntoAcceso.pedido(jdbc,correo,id);
  return entregas.validar(id,in,correo);
 }
 @Transactional public Ficha cobrar(UUID id,Cobro in,String correo){locks();var a=acceso(correo);if(!a.cobros())throw error(HttpStatus.FORBIDDEN,"Esta cuenta no tiene habilitados los cobros.");CuentaPuntoAcceso.pedido(jdbc,correo,id);var p=pedidos.detalle(id,correo,true);if(!in.confirmado())throw error(HttpStatus.BAD_REQUEST,"Confirmá el dinero recibido.");UUID operation=UUID.nameUUIDFromBytes((id+":"+in.operacion()).getBytes(StandardCharsets.UTF_8));
  boolean replay=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.evento_financiero WHERE id_operacion=?)",Boolean.class,operation));
  if(!replay){if(p.version()!=in.version()||!p.estadoLogistico().equals("DISPONIBLE_PUNTO"))throw error(HttpStatus.CONFLICT,"El pedido cambió o todavía no llegó al punto.");BigDecimal amount=new BigDecimal(in.importe()),pending=new BigDecimal(pagos.vista(p.cotizacion(),correo,true).pendiente());if(amount.signum()<=0||amount.compareTo(pending)>0)throw error(HttpStatus.CONFLICT,"El importe supera el saldo pendiente. Actualizá el pedido.");}
  String motivo=in.destino()==null?"Cobro recibido en "+a.nombre()+" para PED-"+p.numero()+".":"Cobro registrado desde "+a.nombre()+" para PED-"+p.numero()+".";
  var cobro=new PagoController.Recibir(operation,null,in.medio(),in.importe(),in.referencia(),null,true,motivo,true);
  if(in.destino()==null && replay && Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.pago p JOIN lamontana.evento_financiero e USING(id_evento) WHERE e.id_operacion=? AND p.destino_cobro_punto IS NULL)",Boolean.class,operation)))pagos.recibir(p.cotizacion(),cobro,correo);
  else pagos.recibirEnPunto(p.cotizacion(),cobro,correo,in.destino(),a.nombre());
  return ficha(id,correo);
 }
 @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
 public Finanzas finanzas(String desde,String hasta,int pagina,String correo){
  var a=acceso(correo);
  if(pagina<0||pagina>100000)throw error(HttpStatus.BAD_REQUEST,"Página inválida.");
  var zone=ZoneId.of("America/Argentina/Buenos_Aires");
  var hoy=LocalDate.now(zone);
  LocalDate start,end;
  try{start=desde.isBlank()?hoy:LocalDate.parse(desde);end=hasta.isBlank()?hoy:LocalDate.parse(hasta);}
  catch(java.time.format.DateTimeParseException e){throw error(HttpStatus.BAD_REQUEST,"Fechas inválidas.");}
  if(start.isAfter(end)||start.isBefore(hoy.minusDays(6))||end.isAfter(hoy))throw error(HttpStatus.BAD_REQUEST,"Elegí hasta siete días recientes.");
  var inicio=Timestamp.from(start.atStartOfDay(zone).toInstant());var fin=Timestamp.from(end.plusDays(1).atStartOfDay(zone).toInstant());
  String filtro=" FROM lamontana.movimiento_punto m WHERE id_punto_entrega=? AND fecha>=? AND fecha<?";
  var totales=jdbc.queryForObject("""
   SELECT coalesce(sum(importe) FILTER(WHERE tipo='COBRO' AND destino='PUNTO_ENTREGA' AND medio='EFECTIVO'),0),
    coalesce(sum(importe) FILTER(WHERE tipo='COBRO' AND destino='PUNTO_ENTREGA' AND medio='TRANSFERENCIA'),0),
    coalesce(sum(importe) FILTER(WHERE tipo='COBRO' AND destino='SUCURSAL_ORIGEN'),0),count(*)
   """+filtro,(r,n)->new BigDecimal[]{r.getBigDecimal(1),r.getBigDecimal(2),r.getBigDecimal(3),r.getBigDecimal(4)},a.punto(),inicio,fin);
  var movimientos=jdbc.query("""
    SELECT m.*,c.codigo_publico cotizacion,EXISTS(SELECT 1 FROM lamontana.intento_pago i JOIN lamontana.aviso_punto av USING(id_intento_pago)
      JOIN lamontana.instruccion_punto orig ON orig.operacion=av.instruccion JOIN lamontana.instruccion_punto_actual vigente ON vigente.id_punto_entrega=orig.id_punto_entrega
      AND vigente.uso=orig.uso AND vigente.instrucciones=orig.instrucciones WHERE i.codigo_publico=m.codigo AND vigente.verifica_punto AND vigente.habilitada AND m.estado='PENDIENTE') autorizado,EXISTS(SELECT 1 FROM lamontana.entrega_aviso_punto ep JOIN lamontana.intento_pago i USING(id_intento_pago) WHERE i.codigo_publico=m.codigo) entrega_documentada,(SELECT p.id_pedido FROM lamontana.pedido_actual p
      WHERE lamontana.cotizacion_descendiente(p.id_cotizacion,c.id_cotizacion) LIMIT 1) pedido
    FROM lamontana.movimiento_punto m JOIN lamontana.cotizacion c USING(id_cotizacion)
    WHERE id_punto_entrega=? AND fecha>=? AND fecha<? ORDER BY fecha DESC,id_evento DESC LIMIT 25 OFFSET ?
    """,(r,n)->new Movimiento(r.getLong("pedido"),r.getString("tipo"),r.getBigDecimal("importe").toPlainString(),r.getString("medio"),
     r.getString("referencia"),r.getString("responsable"),r.getTimestamp("fecha").toInstant(),"PUNTO_ENTREGA".equals(r.getString("destino")),
     r.getString("destinatario"),r.getString("estado"),r.getObject("codigo",UUID.class),r.getObject("cotizacion",UUID.class),r.getString("verificador"),a.cobros()&&r.getBoolean("autorizado")&&!r.getBoolean("entrega_documentada"),r.getBoolean("entrega_documentada")),
     a.punto(),inicio,fin,pagina*25);
  String pendiente=jdbc.queryForObject("SELECT coalesce(sum(greatest(p.total-coalesce((SELECT sum(n.neto) FROM lamontana.aplicacion_pago_neta n WHERE n.id_cotizacion=p.id_cotizacion),0),0)),0)"+FROM+" AND ("+READY+")",BigDecimal.class,a.punto()).toPlainString();
  var recibido=totales[0].add(totales[1]);
  return new Finanzas(pendiente,totales[0].toPlainString(),totales[1].toPlainString(),totales[3].longValueExact(),movimientos,pagina,start.toString(),end.toString(),totales[2].toPlainString(),recibido.toPlainString(),recibido.add(totales[2]).toPlainString());
 }
 private String hash(Object value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsString(value).getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 private ResponseStatusException error(HttpStatus s,String m){return new ResponseStatusException(s,m);}
}

