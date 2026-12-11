ALTER TABLE lamontana.mp_orden ADD COLUMN restaurada boolean NOT NULL DEFAULT false, ADD COLUMN referencia_liquidacion text;
ALTER TABLE lamontana.mp_devolucion ADD COLUMN restaurada boolean NOT NULL DEFAULT false,
 ADD COLUMN fecha_efectiva timestamptz, ADD COLUMN motivo_revision varchar(300);
ALTER TABLE lamontana.reembolso ALTER COLUMN devuelto_en DROP NOT NULL,
 ADD CHECK (devuelto_en IS NOT NULL OR medio='MERCADO_PAGO');

-- Un reembolso confirmado afecta el saldo inmediatamente. Caja espera la fecha del proveedor.
ALTER VIEW lamontana.caja_movimiento RENAME TO caja_movimiento_sin_fecha_mp;
CREATE VIEW lamontana.caja_movimiento AS
 SELECT v.id_sucursal,v.codigo,v.tipo,v.medio,v.importe,coalesce(v.fecha,d.fecha_efectiva) AS fecha,
        v.actor,v.concepto,v.destinatario,v.adjunto,v.cotizacion
 FROM lamontana.caja_movimiento_sin_fecha_mp v
 LEFT JOIN lamontana.mp_devolucion d ON v.tipo='DEVOLUCION' AND v.medio='MERCADO_PAGO' AND d.id=v.codigo
 WHERE coalesce(v.fecha,d.fecha_efectiva) IS NOT NULL;

ALTER TABLE lamontana.mp_restauracion ADD COLUMN desde timestamptz, ADD COLUMN hasta timestamptz;
CREATE TABLE lamontana.mp_busqueda_restaurada (
 restauracion uuid NOT NULL REFERENCES lamontana.mp_restauracion,
 cuenta uuid NOT NULL REFERENCES lamontana.mp_cuenta, desde timestamptz NOT NULL, desplazamiento integer NOT NULL DEFAULT 0,
 terminada boolean NOT NULL DEFAULT false, error text, PRIMARY KEY(restauracion,cuenta)
);
CREATE TABLE lamontana.mp_revision_restaurada (
 id uuid PRIMARY KEY, cuenta uuid NOT NULL REFERENCES lamontana.mp_cuenta, remota text UNIQUE NOT NULL,
 referencia uuid NOT NULL, cotizacion uuid, importe numeric(19,2) NOT NULL CHECK(importe>0),
 estado text NOT NULL, motivo text, revisada_por text, revisada_en timestamptz
);

CREATE VIEW lamontana.mp_reserva_cobro AS
 SELECT o.cotizacion,o.importe,o.id AS operacion FROM lamontana.mp_orden o
 JOIN lamontana.mp_cuenta c ON c.id=o.cuenta
 WHERE c.produccion AND o.transaccion IS NULL AND o.estado IN ('CREANDO','PENDIENTE','EN_REVISION')
 UNION ALL
 SELECT r.cotizacion,r.importe,r.referencia FROM lamontana.mp_revision_restaurada r
 JOIN lamontana.mp_cuenta c ON c.id=r.cuenta
 WHERE c.produccion AND r.revisada_en IS NULL AND r.cotizacion IS NOT NULL AND r.estado NOT IN ('expired','failed','canceled','cancelled')
 AND NOT EXISTS(SELECT 1 FROM lamontana.mp_orden o WHERE o.id=r.referencia);

-- Un instalador anterior pudo consumir la marca de impresión antes de la actualización.
-- Revisar una vez la historia accesible de las cuentas anteriores, sin emitir operaciones.
INSERT INTO lamontana.mp_restauracion(id)
 SELECT gen_random_uuid() WHERE EXISTS(SELECT 1 FROM lamontana.mp_cuenta)
 AND NOT EXISTS(SELECT 1 FROM lamontana.mp_restauracion);
UPDATE lamontana.mp_restauracion SET hasta=now(),
 desde=greatest((SELECT min(creada) FROM lamontana.mp_cuenta)-interval '5 minutes',now()-interval '5 years'+interval '1 day')
 WHERE desde IS NULL;
