-- Impresión nativa: las instalaciones comienzan sin colas, asociaciones ni trabajos de ejemplo.
ALTER TABLE lamontana.trabajo_impresion DROP CONSTRAINT trabajo_impresion_modo_check;
ALTER TABLE lamontana.trabajo_impresion ADD CHECK (modo IN ('MANUAL','LOCAL'));
ALTER TABLE lamontana.historial_trabajo_impresion ADD COLUMN origen_registro varchar(24) NOT NULL DEFAULT 'OPERADOR'
 CHECK (origen_registro IN ('OPERADOR','SISTEMA_IMPRESION'));
ALTER TABLE lamontana.historial_estado_pedido ADD COLUMN origen_registro varchar(24) NOT NULL DEFAULT 'OPERADOR'
 CHECK (origen_registro IN ('OPERADOR','SISTEMA_IMPRESION'));

CREATE TABLE lamontana.conexion_impresora_local (
 id_impresora bigint PRIMARY KEY REFERENCES lamontana.impresora,
 instalacion uuid NOT NULL,
 cola varchar(255) NOT NULL CHECK (length(trim(cola))>0),
 destino text NOT NULL,
 capacidades jsonb NOT NULL,
 habilitada boolean NOT NULL DEFAULT true,
 version bigint NOT NULL CHECK(version>0),
 id_actor bigint NOT NULL REFERENCES lamontana.usuario,
 actualizada_en timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE UNIQUE INDEX conexion_local_unica ON lamontana.conexion_impresora_local(instalacion,cola) WHERE habilitada;
CREATE TABLE lamontana.evento_conexion_impresora_local (
 id_evento bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 id_operacion uuid NOT NULL UNIQUE,
 id_impresora bigint NOT NULL REFERENCES lamontana.impresora,
 id_actor bigint NOT NULL REFERENCES lamontana.usuario,
 huella char(64) NOT NULL,
 version bigint NOT NULL,
 datos jsonb NOT NULL,
 fecha timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER conexion_local_historia_inmutable BEFORE UPDATE OR DELETE ON lamontana.evento_conexion_impresora_local
 FOR EACH ROW EXECUTE FUNCTION lamontana.proteger_detalle_cotizacion();

CREATE TABLE lamontana.envio_impresion_local (
 id_trabajo_impresion bigint PRIMARY KEY REFERENCES lamontana.trabajo_impresion,
 instalacion uuid NOT NULL,
 cola varchar(255) NOT NULL,
 destino text NOT NULL,
 opciones jsonb NOT NULL,
 estado varchar(32) NOT NULL DEFAULT 'PENDIENTE' CHECK(estado IN
  ('PENDIENTE','PREPARANDO','ENVIANDO','EN_COLA','IMPRIMIENDO','ATENCION','DESCONOCIDO',
   'CANCELACION_SOLICITADA','FINALIZADO_COLA','FINALIZADO_IMPRESORA','ERROR','CANCELADO','VERIFICADO_MANUAL')),
 id_nativo integer CHECK(id_nativo>0),
 cancelacion_solicitada boolean NOT NULL DEFAULT false,
 evidencia varchar(16) CHECK(evidencia IN ('COLA','IMPRESORA','MANUAL')),
 detalle varchar(500) NOT NULL,
 version bigint NOT NULL DEFAULT 1 CHECK(version>0),
 origen_registro varchar(24) NOT NULL DEFAULT 'OPERADOR' CHECK(origen_registro IN ('OPERADOR','SISTEMA_IMPRESION')),
 id_actor bigint REFERENCES lamontana.usuario,
 actualizada_en timestamptz NOT NULL DEFAULT clock_timestamp(),
 CHECK(origen_registro<>'OPERADOR' OR id_actor IS NOT NULL),
 CHECK((estado='FINALIZADO_COLA')=(evidencia IS NOT DISTINCT FROM 'COLA')),
 CHECK((estado='FINALIZADO_IMPRESORA')=(evidencia IS NOT DISTINCT FROM 'IMPRESORA')),
 CHECK((estado='VERIFICADO_MANUAL')=(evidencia IS NOT DISTINCT FROM 'MANUAL'))
);
CREATE INDEX envios_locales_pendientes ON lamontana.envio_impresion_local(instalacion,estado,id_trabajo_impresion);
CREATE TABLE lamontana.cancelacion_envio_impresion_local (
 id_operacion uuid PRIMARY KEY,
 id_trabajo_impresion bigint NOT NULL REFERENCES lamontana.trabajo_impresion,
 id_actor bigint NOT NULL REFERENCES lamontana.usuario,
 huella char(64) NOT NULL,
 fecha timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER cancelacion_envio_inmutable BEFORE UPDATE OR DELETE ON lamontana.cancelacion_envio_impresion_local
 FOR EACH ROW EXECUTE FUNCTION lamontana.proteger_detalle_cotizacion();
CREATE TABLE lamontana.evento_envio_impresion_local (
 id_evento bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 id_trabajo_impresion bigint NOT NULL REFERENCES lamontana.trabajo_impresion,
 estado varchar(32) NOT NULL,
 id_nativo integer,
 evidencia varchar(16),
 detalle varchar(500) NOT NULL,
 version bigint NOT NULL,
 origen_registro varchar(24) NOT NULL,
 id_actor bigint REFERENCES lamontana.usuario,
 fecha timestamptz NOT NULL,
 UNIQUE(id_trabajo_impresion,version)
);
CREATE FUNCTION lamontana.auditar_envio_local() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP='UPDATE' AND (NEW.version<>OLD.version+1 OR OLD.estado IN ('FINALIZADO_COLA','FINALIZADO_IMPRESORA','ERROR','CANCELADO','VERIFICADO_MANUAL'))
 THEN RAISE EXCEPTION 'El envío terminal es inmutable y cada cambio incrementa su versión' USING ERRCODE='23514'; END IF;
 IF TG_OP='UPDATE' AND (ROW(NEW.id_trabajo_impresion,NEW.instalacion,NEW.cola,NEW.destino,NEW.opciones)
  IS DISTINCT FROM ROW(OLD.id_trabajo_impresion,OLD.instalacion,OLD.cola,OLD.destino,OLD.opciones)
  OR (OLD.id_nativo IS NOT NULL AND NEW.id_nativo IS DISTINCT FROM OLD.id_nativo)
  OR (OLD.cancelacion_solicitada AND NOT NEW.cancelacion_solicitada))
 THEN RAISE EXCEPTION 'El destino, documento e identidad del intento no se reemplazan' USING ERRCODE='23514'; END IF;
 INSERT INTO lamontana.evento_envio_impresion_local(id_trabajo_impresion,estado,id_nativo,evidencia,detalle,version,origen_registro,id_actor,fecha)
 VALUES(NEW.id_trabajo_impresion,NEW.estado,NEW.id_nativo,NEW.evidencia,NEW.detalle,NEW.version,NEW.origen_registro,NEW.id_actor,NEW.actualizada_en);
 RETURN NEW;
END $$;
CREATE TRIGGER envio_local_con_historia AFTER INSERT OR UPDATE ON lamontana.envio_impresion_local
 FOR EACH ROW EXECUTE FUNCTION lamontana.auditar_envio_local();
CREATE TRIGGER envio_local_no_borrar BEFORE DELETE ON lamontana.envio_impresion_local
 FOR EACH ROW EXECUTE FUNCTION lamontana.proteger_detalle_cotizacion();
CREATE TRIGGER envio_local_historia_inmutable BEFORE UPDATE OR DELETE ON lamontana.evento_envio_impresion_local
 FOR EACH ROW EXECUTE FUNCTION lamontana.proteger_detalle_cotizacion();

CREATE FUNCTION lamontana.validar_origen_impresion() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.origen_registro='SISTEMA_IMPRESION' AND NOT EXISTS (
  SELECT 1 FROM lamontana.trabajo_impresion t JOIN lamontana.envio_impresion_local e USING(id_trabajo_impresion)
  JOIN lamontana.historial_estado_pedido h ON h.id_evento=NEW.id_evento_pedido
  WHERE t.id_trabajo_impresion=NEW.id_trabajo_impresion AND t.modo='LOCAL'
   AND h.origen_registro=NEW.origen_registro AND h.id_actor=t.id_operador AND NEW.id_actor=t.id_operador
   AND ((NEW.accion='COMPLETAR_TRABAJO' AND e.estado IN ('FINALIZADO_COLA','FINALIZADO_IMPRESORA'))
    OR (NEW.accion='ERROR_TRABAJO' AND e.estado='ERROR') OR (NEW.accion='CANCELAR_TRABAJO' AND e.estado='CANCELADO')))
 THEN RAISE EXCEPTION 'La transición automática requiere evidencia del envío local' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE CONSTRAINT TRIGGER impresion_origen_consistente AFTER INSERT ON lamontana.historial_trabajo_impresion
 DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION lamontana.validar_origen_impresion();
