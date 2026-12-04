ALTER TABLE lamontana.configuracion_medio_pago DROP CONSTRAINT configuracion_medio_pago_medio_pago_check,
 ADD CHECK(medio_pago IN ('EFECTIVO','TRANSFERENCIA','MERCADO_PAGO'));
ALTER TABLE lamontana.pago DROP CONSTRAINT pago_medio_check, ADD CHECK(medio IN ('EFECTIVO','TRANSFERENCIA','MERCADO_PAGO'));
ALTER TABLE lamontana.reembolso DROP CONSTRAINT reembolso_medio_check, ADD CHECK(medio IN ('EFECTIVO','TRANSFERENCIA','MERCADO_PAGO'));
ALTER TABLE lamontana.evento_financiero ALTER COLUMN id_actor DROP NOT NULL,
 ADD CHECK(id_actor IS NOT NULL OR actor_rol='PASARELA');

CREATE TABLE lamontana.mp_cuenta (
 id uuid PRIMARY KEY, vendedor text NOT NULL, produccion boolean NOT NULL, origen text NOT NULL,
 token bytea NOT NULL, firma bytea NOT NULL, actual boolean NOT NULL DEFAULT true,
 aviso timestamptz, activa boolean NOT NULL DEFAULT false, creada timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX mp_cuenta_actual ON lamontana.mp_cuenta(actual) WHERE actual;
CREATE TABLE lamontana.mp_orden (
 id uuid PRIMARY KEY, cuenta uuid NOT NULL REFERENCES lamontana.mp_cuenta,
 cotizacion uuid NOT NULL REFERENCES lamontana.cotizacion(codigo_publico), concepto text NOT NULL,
 importe numeric(19,2) NOT NULL CHECK(importe>0), correo text NOT NULL, retorno text NOT NULL,
 remota text UNIQUE, checkout text, transaccion text UNIQUE,pago_externo text, comision numeric(19,2), neto numeric(19,2), contracargo text, pago uuid UNIQUE REFERENCES lamontana.pago(codigo_publico),
 estado text NOT NULL DEFAULT 'CREANDO', revision text, creada timestamptz NOT NULL DEFAULT now(), consultada timestamptz
);
CREATE UNIQUE INDEX mp_checkout_pendiente ON lamontana.mp_orden(cotizacion,cuenta) WHERE estado IN ('CREANDO','PENDIENTE');
CREATE TABLE lamontana.mp_devolucion (
 id uuid PRIMARY KEY, orden uuid NOT NULL REFERENCES lamontana.mp_orden, actor text, id_actor bigint REFERENCES lamontana.usuario, conciliador bigint REFERENCES lamontana.usuario, motivo varchar(300) NOT NULL,
 importe numeric(19,2) NOT NULL CHECK(importe>0), estado text NOT NULL DEFAULT 'RESERVADA',
 remota text UNIQUE, ultimo_envio timestamptz, creada timestamptz NOT NULL DEFAULT now()
);

-- La aprobación automática conserva el actor de sistema también para la pasarela.
ALTER TABLE lamontana.historial_estado_pedido DROP CONSTRAINT gestion_pedido_evento_check;
ALTER TABLE lamontana.historial_estado_pedido ADD CONSTRAINT gestion_pedido_evento_check CHECK(
 (version_pedido IS NULL AND accion IS NULL AND estado_origen IS NULL AND mensaje_cliente IS NULL AND actor_nombre IS NULL AND actor_tipo IS NULL AND id_actor IS NOT NULL)
 OR (version_pedido>1 AND accion IS NOT NULL AND estado_origen IS NOT NULL AND mensaje_cliente IS NOT NULL AND length(trim(mensaje_cliente))>0 AND actor_nombre IS NOT NULL
 AND ((actor_tipo IN ('CLIENTE','ADMIN_ADMIN','EMPLEADO') AND id_actor IS NOT NULL
 AND accion IN ('REVISAR','APROBAR','RECHAZAR','CANCELAR','PEDIR_CORRECCION','RESPONDER_CORRECCION','INICIAR_TRABAJO','COMPLETAR_TRABAJO','ERROR_TRABAJO','CANCELAR_TRABAJO','CONTROLAR_CALIDAD','PREPARAR_ENVIO','SALIR_REPARTO','LLEGAR_PUNTO','CLIENTE_AUSENTE','REINTENTAR_ENTREGA','ENTREGAR','CERRAR'))
 OR (accion='REPROGRAMAR' AND version_pedido IS NOT NULL AND actor_tipo IS NOT NULL AND actor_tipo='CLIENTE' AND id_actor IS NOT NULL)
 OR (actor_tipo='SISTEMA' AND id_actor IS NULL AND accion IN ('CANCELAR','APROBAR')))));

CREATE OR REPLACE FUNCTION lamontana.controlar_transicion_pedido() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP='UPDATE' AND NEW.version=OLD.version+1
 AND (to_jsonb(NEW)-ARRAY['id_sucursal','version'])=(to_jsonb(OLD)-ARRAY['id_sucursal','version'])
 AND NEW.id_sucursal<>OLD.id_sucursal
 AND EXISTS(SELECT 1 FROM lamontana.evento_asignacion_produccion e WHERE e.id_pedido=NEW.id_pedido AND e.id_sucursal_anterior=OLD.id_sucursal AND e.id_sucursal_nueva=NEW.id_sucursal AND e.id_evento=(SELECT max(ultima.id_evento) FROM lamontana.evento_asignacion_produccion ultima WHERE ultima.id_pedido=NEW.id_pedido))
 AND lamontana.pedido_admite_reasignacion(NEW.id_pedido)
 THEN RETURN NEW; END IF;
 IF TG_OP='UPDATE' AND OLD.estado='PENDIENTE_REVISION' AND NEW.estado='APROBADO' AND OLD.modo_aprobacion='AUTOMATICA'
 AND EXISTS(SELECT 1 FROM lamontana.cobro_pedido WHERE id_pedido=NEW.id_pedido) THEN
  IF (to_jsonb(NEW)-ARRAY['estado','version','aprobada_en','id_aprobador']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['estado','version','aprobada_en','id_aprobador'])
   OR NEW.version<>OLD.version+1 OR NEW.aprobada_en IS NULL
   OR (NEW.id_aprobador IS NULL AND NOT EXISTS(SELECT 1 FROM lamontana.aplicacion_pago_neta a
       JOIN lamontana.pago p USING(id_pago) JOIN lamontana.evento_financiero e ON e.id_evento=a.id_evento
       WHERE a.id_cotizacion=NEW.id_cotizacion AND a.neto>0 AND p.medio='MERCADO_PAGO' AND e.actor_rol='PASARELA'))
   OR NOT lamontana.produccion_cubierta(NEW.id_pedido) OR lamontana.cobro_bloquea_produccion(NEW.id_pedido)
  THEN RAISE EXCEPTION 'Aprobación condicional requiere cobertura y condiciones inmutables' USING ERRCODE='23514'; END IF;
  RETURN NEW;
 END IF;
 IF TG_OP='UPDATE' AND OLD.estado IN ('PENDIENTE_REVISION','APROBADO','EN_PRODUCCION','LISTO_PARA_ENTREGA')
 AND NEW.version=OLD.version+1 AND (to_jsonb(NEW)-'version')=(to_jsonb(OLD)-'version')
 AND EXISTS(SELECT 1 FROM lamontana.propuesta_reprogramacion WHERE id_pedido=NEW.id_pedido AND estado='PENDIENTE')
 THEN RETURN NEW; END IF;
 IF TG_OP='UPDATE' AND ((OLD.estado='LISTO_PARA_ENTREGA' AND NEW.estado IN ('LISTO_PARA_ENTREGA','ENTREGADO')) OR (OLD.estado='ENTREGADO' AND NEW.estado='CERRADO')) THEN
  IF (to_jsonb(NEW)-ARRAY['estado','version','finalizada_en']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['estado','version','finalizada_en']) OR NEW.version<>OLD.version+1
  OR (NEW.estado<>'CERRADO' AND NEW.finalizada_en IS NOT NULL) OR (NEW.estado='CERRADO' AND NEW.finalizada_en IS NULL)
  THEN RAISE EXCEPTION 'Entrega y cierre conservan el pedido' USING ERRCODE='23514'; END IF;
  RETURN NEW;
 END IF;
 IF TG_OP='UPDATE' AND (OLD.estado IN ('APROBADO','EN_PRODUCCION')) AND NEW.estado IN ('EN_PRODUCCION','LISTO_PARA_ENTREGA') THEN
  IF (to_jsonb(NEW)-ARRAY['estado','version']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['estado','version']) OR NEW.version<>OLD.version+1
   OR OLD.aprobada_en IS NULL OR (NEW.estado='LISTO_PARA_ENTREGA' AND (OLD.estado<>'EN_PRODUCCION' OR NOT lamontana.calidad_pedido_aprobada(NEW.id_pedido)))
  THEN RAISE EXCEPTION 'Producción conserva el pedido aprobado y requiere calidad completa' USING ERRCODE='23514'; END IF;
  RETURN NEW;
 END IF;
 IF TG_OP='DELETE' THEN RAISE EXCEPTION 'No se elimina la historia del pedido' USING ERRCODE='23514'; END IF;
 IF (to_jsonb(NEW)-ARRAY['estado','version','revisada_en','id_revisor','aprobada_en','id_aprobador','finalizada_en']) IS DISTINCT FROM
    (to_jsonb(OLD)-ARRAY['estado','version','revisada_en','id_revisor','aprobada_en','id_aprobador','finalizada_en'])
 OR NEW.version<>OLD.version+1 OR OLD.estado NOT IN ('PENDIENTE_REVISION','CORRECCION_SOLICITADA','APROBADO')
 THEN RAISE EXCEPTION 'La transición conserva la confirmación original' USING ERRCODE='23514'; END IF;
 IF (OLD.estado='PENDIENTE_REVISION' AND NEW.estado='CORRECCION_SOLICITADA') OR (OLD.estado='CORRECCION_SOLICITADA' AND NEW.estado='PENDIENTE_REVISION') THEN
  IF NEW.revisada_en IS NOT NULL OR NEW.id_revisor IS NOT NULL OR NEW.aprobada_en IS NOT NULL OR NEW.id_aprobador IS NOT NULL OR NEW.finalizada_en IS NOT NULL
  THEN RAISE EXCEPTION 'El contenido corregido necesita otra revisión' USING ERRCODE='23514'; END IF;
 ELSIF NEW.estado=OLD.estado THEN
  IF OLD.estado<>'PENDIENTE_REVISION' OR OLD.revisada_en IS NOT NULL OR NEW.revisada_en IS NULL
  OR NEW.id_revisor IS NULL OR NEW.aprobada_en IS DISTINCT FROM OLD.aprobada_en OR NEW.id_aprobador IS DISTINCT FROM OLD.id_aprobador OR NEW.finalizada_en IS NOT NULL
  THEN RAISE EXCEPTION 'Revisión inválida' USING ERRCODE='23514'; END IF;
 ELSE
  IF NEW.revisada_en IS DISTINCT FROM OLD.revisada_en OR NEW.id_revisor IS DISTINCT FROM OLD.id_revisor
  THEN RAISE EXCEPTION 'La decisión conserva la revisión realizada' USING ERRCODE='23514'; END IF;
  IF NEW.estado='APROBADO' THEN
   IF OLD.estado<>'PENDIENTE_REVISION' OR OLD.revisada_en IS NULL OR NEW.aprobada_en IS NULL OR NEW.id_aprobador IS NULL OR NEW.finalizada_en IS NOT NULL
   THEN RAISE EXCEPTION 'Aprobación sin revisión' USING ERRCODE='23514'; END IF;
  ELSIF NEW.estado IN ('RECHAZADO','CANCELADO') THEN
   IF (NEW.estado='RECHAZADO' AND OLD.estado NOT IN ('PENDIENTE_REVISION','CORRECCION_SOLICITADA')) OR NEW.finalizada_en IS NULL
   OR NEW.aprobada_en IS DISTINCT FROM OLD.aprobada_en OR NEW.id_aprobador IS DISTINCT FROM OLD.id_aprobador
   THEN RAISE EXCEPTION 'Finalización inválida' USING ERRCODE='23514'; END IF;
  ELSE RAISE EXCEPTION 'Transición no admitida' USING ERRCODE='23514'; END IF;
 END IF;
 RETURN NEW;
END $$;
