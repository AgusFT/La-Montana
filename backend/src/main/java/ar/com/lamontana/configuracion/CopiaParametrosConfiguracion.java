//#region ENCABEZADO · CopiaParametrosConfiguracion.java
/*
 * ========================================================================
 * ARCHIVO: CopiaParametrosConfiguracion.java
 * ========================================================================
 * FUNCIÓN
 * Copia entre versiones los parámetros financieros, recursos, horarios y condiciones de entrega,
 * preservando las identidades de los recursos referidos.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] CopiaParametrosConfiguracion(JdbcTemplate jdbc)
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] void copiar(long origen, long destino)
 * - [private] void copiar(String tabla, String columnas, long origen, long destino)
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - CopiaParametrosConfiguracion (clase).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.configuracion;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
/** Copia solamente definiciones versionadas; requiere transacción y exclusión del configurador. */
@Component
public class CopiaParametrosConfiguracion {
 private final JdbcTemplate jdbc;
 public CopiaParametrosConfiguracion(JdbcTemplate jdbc){this.jdbc=jdbc;}
 public void copiar(long origen,long destino){
  copiar("configuracion_financiera","vigencia_cotizacion_minutos,instrucciones_transferencia,exigir_sena,condicion_sena,umbral_sena,tipo_sena,valor_sena,umbral_aprobacion,politica_pago_archivos",origen,destino);
  copiar("configuracion_medio_pago","medio_pago",origen,destino);
  copiar("configuracion_recursos","metodo_asignacion",origen,destino);
  copiarImpresoras(origen,destino);
  jdbc.update("INSERT INTO lamontana.configuracion_entrega(id_configuracion_version,preparacion_horas,traslado_horas,id_sucursal_matriz) SELECT ?,e.preparacion_horas,e.traslado_horas,s.id_sucursal FROM lamontana.configuracion_entrega e LEFT JOIN lamontana.sucursal s ON s.id_sucursal=e.id_sucursal_matriz AND s.eliminada_en IS NULL WHERE e.id_configuracion_version=?",destino,origen);
  // La ubicación se hereda, pero cada borrador exige la confirmación explícita de Fase 5.
  copiar("configuracion_modalidad_entrega","modalidad",origen,destino);
  copiarDeSucursales("configuracion_horario_sucursal","id_sucursal,zona_horaria",origen,destino);
  copiarDeSucursales("horario_sucursal","id_sucursal,dia_semana,habilitado,hora_desde,hora_hasta",origen,destino);
  jdbc.update("INSERT INTO lamontana.franja_entrega(id_configuracion_retiro,id_sucursal_retiro,dia_semana,hora_desde,hora_hasta,capacidad_pedidos,habilitada) SELECT ?,id_sucursal_retiro,dia_semana,hora_desde,hora_hasta,capacidad_pedidos,habilitada FROM lamontana.franja_entrega WHERE id_configuracion_retiro=? AND id_sucursal_retiro IN (SELECT id_sucursal FROM lamontana.sucursal WHERE eliminada_en IS NULL)",destino,origen);
  copiar("configuracion_definicion_punto","id_punto_entrega,nombre,calle,numero,localidad,provincia,codigo_postal,referencias,zona_horaria",origen,destino);
  copiarDeSucursales("configuracion_punto_entrega","id_punto_entrega,id_sucursal,prioridad,costo,habilitado",origen,destino);
  jdbc.update("""
   INSERT INTO lamontana.franja_entrega(id_configuracion_punto_entrega,dia_semana,hora_desde,hora_hasta,capacidad_pedidos,habilitada)
   SELECT d.id_configuracion_punto_entrega,f.dia_semana,f.hora_desde,f.hora_hasta,f.capacidad_pedidos,f.habilitada
   FROM lamontana.franja_entrega f JOIN lamontana.configuracion_punto_entrega o USING(id_configuracion_punto_entrega)
   JOIN lamontana.configuracion_punto_entrega d ON d.id_configuracion_version=? AND d.id_punto_entrega=o.id_punto_entrega AND d.id_sucursal=o.id_sucursal
   WHERE o.id_configuracion_version=?
   """,destino,origen);
  copiar("configuracion_zona_entrega","id_zona_entrega,nombre,descripcion,zona_horaria,costo,habilitada",origen,destino);
  jdbc.update("""
   INSERT INTO lamontana.zona_entrega_codigo_postal(id_configuracion_zona_entrega,id_configuracion_version,habilitada,codigo_postal,localidad,provincia)
   SELECT d.id_configuracion_zona_entrega,d.id_configuracion_version,d.habilitada,t.codigo_postal,t.localidad,t.provincia
   FROM lamontana.zona_entrega_codigo_postal t JOIN lamontana.configuracion_zona_entrega o USING(id_configuracion_zona_entrega)
   JOIN lamontana.configuracion_zona_entrega d ON d.id_configuracion_version=? AND d.id_zona_entrega=o.id_zona_entrega WHERE o.id_configuracion_version=?
   """,destino,origen);
  jdbc.update("""
   INSERT INTO lamontana.franja_entrega(id_configuracion_zona_entrega,dia_semana,hora_desde,hora_hasta,capacidad_pedidos,habilitada)
   SELECT d.id_configuracion_zona_entrega,f.dia_semana,f.hora_desde,f.hora_hasta,f.capacidad_pedidos,f.habilitada
   FROM lamontana.franja_entrega f JOIN lamontana.configuracion_zona_entrega o USING(id_configuracion_zona_entrega)
   JOIN lamontana.configuracion_zona_entrega d ON d.id_configuracion_version=? AND d.id_zona_entrega=o.id_zona_entrega WHERE o.id_configuracion_version=?
   """,destino,origen);
 }
 public void copiarImpresoras(long origen,long destino){
  copiarUbicacionesImpresora(origen,destino,null);
  copiar("configuracion_impresora_formato","id_impresora,id_formato",origen,destino);
 }
 public int completarImpresoras(long origen,long destino){
  var ids=jdbc.queryForList("SELECT o.id_impresora FROM lamontana.configuracion_impresora o WHERE o.id_configuracion_version=? AND o.estado<>'RETIRADA' AND NOT EXISTS(SELECT 1 FROM lamontana.configuracion_impresora d WHERE d.id_configuracion_version=? AND d.id_impresora=o.id_impresora)",Long.class,origen,destino);
  for(long id:ids){
   copiarUbicacionesImpresora(origen,destino,id);
   jdbc.update("INSERT INTO lamontana.configuracion_impresora_formato(id_configuracion_version,id_impresora,id_formato) SELECT ?,id_impresora,id_formato FROM lamontana.configuracion_impresora_formato WHERE id_configuracion_version=? AND id_impresora=? ON CONFLICT DO NOTHING",destino,origen,id);
  }
  return ids.size();
 }
 private void copiarUbicacionesImpresora(long origen,long destino,Long impresora) {
  jdbc.update("""
    INSERT INTO lamontana.configuracion_impresora(id_configuracion_version,id_impresora,nombre,admite_color,admite_doble_faz,capacidad_maxima_hojas,estado,retirada_en,motivo_retiro,id_sucursal_ubicacion)
    SELECT ?,c.id_impresora,c.nombre,c.admite_color,c.admite_doble_faz,c.capacidad_maxima_hojas,c.estado,c.retirada_en,c.motivo_retiro,s.id_sucursal
    FROM lamontana.configuracion_impresora c LEFT JOIN lamontana.sucursal s ON s.id_sucursal=c.id_sucursal_ubicacion AND s.eliminada_en IS NULL
    WHERE c.id_configuracion_version=? AND (?::bigint IS NULL OR c.id_impresora=?)
    """,destino,origen,impresora,impresora);
 }
 private void copiarDeSucursales(String tabla,String columnas,long origen,long destino) {
  jdbc.update("INSERT INTO lamontana."+tabla+"(id_configuracion_version,"+columnas+") SELECT ?,"+columnas+" FROM lamontana."+tabla+" WHERE id_configuracion_version=? AND id_sucursal IN (SELECT id_sucursal FROM lamontana.sucursal WHERE eliminada_en IS NULL)",destino,origen);
 }
 private void copiar(String tabla,String columnas,long origen,long destino){jdbc.update("INSERT INTO lamontana."+tabla+"(id_configuracion_version,"+columnas+") SELECT ?,"+columnas+" FROM lamontana."+tabla+" WHERE id_configuracion_version=?",destino,origen);}
}
