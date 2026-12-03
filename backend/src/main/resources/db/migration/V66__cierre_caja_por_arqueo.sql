-- Los conteos anteriores no apartaban fondos. Sólo los arqueos nuevos cierran el ciclo.
ALTER TABLE lamontana.caja_arqueo
 ADD COLUMN cierra_caja boolean NOT NULL DEFAULT false;

CREATE INDEX caja_arqueo_cierres_sucursal_fecha
 ON lamontana.caja_arqueo(id_sucursal,fecha DESC)
 WHERE cierra_caja;
