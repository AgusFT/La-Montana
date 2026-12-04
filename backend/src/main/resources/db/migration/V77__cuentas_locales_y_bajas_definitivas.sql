ALTER TABLE lamontana.usuario
    ADD COLUMN correo_local boolean NOT NULL DEFAULT false,
    ADD COLUMN eliminado_en timestamptz,
    ADD CHECK (eliminado_en IS NULL OR (estado='DESACTIVADO' AND NOT es_administrador_propietario AND NOT es_soporte)),
    ADD CHECK (NOT correo_local OR (correo_verificado_en IS NULL AND NOT debe_cambiar_contrasena));
ALTER TABLE lamontana.sucursal
    ADD COLUMN eliminada_en timestamptz,
    ADD CHECK (eliminada_en IS NULL OR estado='DESACTIVADA');

-- Vínculos que requieren revisión antes de retirar una sucursal de la operación.
CREATE VIEW lamontana.vinculo_baja_sucursal AS
SELECT us.id_sucursal, 'Personal' AS grupo, u.nombre||' '||u.apellido AS nombre,
       '/administracion/empleados#cuenta-'||u.codigo_publico AS destino,
       u.estado='ACTIVO' AND NOT EXISTS (
           SELECT 1 FROM lamontana.usuario_sucursal otra JOIN lamontana.sucursal s USING(id_sucursal)
           WHERE otra.id_usuario=u.id_usuario AND otra.activa AND s.estado='ACTIVA' AND otra.id_sucursal<>us.id_sucursal
       ) AS bloquea, us.id_usuario_sucursal::text||':'||u.version AS revision
FROM lamontana.usuario_sucursal us JOIN lamontana.usuario u USING(id_usuario)
WHERE us.activa
UNION ALL
SELECT sr.id_sucursal,'Encargado',u.nombre||' '||u.apellido,'/administracion/empleados#cuenta-'||u.codigo_publico,false,u.codigo_publico::text
FROM lamontana.sucursal_responsable sr JOIN lamontana.usuario u USING(id_usuario)
UNION ALL
SELECT s.id_sucursal,'Pedidos en curso','PED-'||p.id_pedido,'/operacion/pedidos/'||p.codigo_publico,true,p.codigo_publico||':'||p.version
FROM lamontana.pedido_actual p JOIN lamontana.sucursal s ON p.id_sucursal=s.id_sucursal OR EXISTS (
    SELECT 1 FROM lamontana.reserva_entrega r WHERE r.id_pedido=p.id_pedido AND r.estado='ACTIVA'
        AND r.modalidad='RETIRO_SUCURSAL' AND r.destino_publico=s.codigo_publico)
WHERE p.estado NOT IN ('CERRADO','CANCELADO','RECHAZADO')
UNION ALL
SELECT e.id_sucursal_matriz,'Casa matriz',v.estado||' · versión '||v.numero_version,
       '/administracion/configuracion',v.estado IN ('ACTIVA','PROGRAMADA'),v.codigo_publico||':'||v.version
FROM lamontana.configuracion_entrega e JOIN lamontana.configuracion_version v USING(id_configuracion_version)
WHERE v.estado IN ('ACTIVA','PROGRAMADA','EN_PREPARACION') AND e.id_sucursal_matriz IS NOT NULL
UNION ALL
SELECT i.id_sucursal_ubicacion,'Impresoras',i.nombre,'/administracion/impresoras',false,i.id_impresora||':'||v.id_configuracion_version
FROM lamontana.configuracion_impresora i JOIN lamontana.configuracion_version v USING(id_configuracion_version)
WHERE i.id_sucursal_ubicacion IS NOT NULL AND v.estado IN ('ACTIVA','PROGRAMADA','EN_PREPARACION')
UNION ALL
SELECT h.id_sucursal,'Horario de atención','Horario de la ficha','/administracion/sucursales',false,
       string_agg(h.dia_semana||':'||h.habilitado||':'||coalesce(h.hora_desde::text,'')||':'||coalesce(h.hora_hasta::text,''),',' ORDER BY h.dia_semana)
FROM lamontana.sucursal_horario_atencion h GROUP BY h.id_sucursal
UNION ALL
SELECT h.id_sucursal,'Horarios de retiro','Versión '||v.numero_version,'/administracion/configuracion',false,v.codigo_publico||':'||v.version
FROM lamontana.configuracion_horario_sucursal h JOIN lamontana.configuracion_version v USING(id_configuracion_version)
WHERE v.estado IN ('ACTIVA','PROGRAMADA','EN_PREPARACION')
UNION ALL
SELECT ss.id_sucursal,'Servicios',s.nombre,'/administracion/configuracion',false,ss.id_servicio||':'||v.id_configuracion_version
FROM lamontana.sucursal_servicio ss JOIN lamontana.servicio s USING(id_servicio) JOIN lamontana.configuracion_version v USING(id_configuracion_version)
WHERE v.estado IN ('ACTIVA','PROGRAMADA','EN_PREPARACION')
UNION ALL
SELECT s.id_sucursal,'Red de puntos de retiro',v.definicion->>'nombre','/administracion/puntos-entrega',false,v.codigo_publico::text
FROM lamontana.red_punto_actual a JOIN lamontana.version_red_punto v USING(id_version_red_punto)
CROSS JOIN LATERAL jsonb_array_elements(v.definicion->'sucursales') ruta
JOIN lamontana.sucursal s ON s.codigo_publico=(ruta->>'sucursal')::uuid
UNION ALL
SELECT p.id_sucursal,'Puntos en configuración',pt.codigo,'/administracion/configuracion',false,p.id_configuracion_punto_entrega::text
FROM lamontana.configuracion_punto_entrega p JOIN lamontana.punto_entrega pt USING(id_punto_entrega)
JOIN lamontana.configuracion_version v USING(id_configuracion_version)
WHERE v.estado IN ('ACTIVA','PROGRAMADA','EN_PREPARACION');
