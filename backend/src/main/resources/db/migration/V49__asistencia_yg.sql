-- Los secretos de instalación sólo son accesibles al backend; las rutas de soporte nunca los serializan.
CREATE TABLE lamontana.conexion_yg (
    unica boolean PRIMARY KEY CHECK (unica),
    origen text NOT NULL,
    cliente text NOT NULL,
    credencial text NOT NULL,
    evidencia text NOT NULL,
    claves_publicas text NOT NULL,
    proxima_validacion timestamptz NOT NULL
);
ALTER TABLE lamontana.autorizacion_soporte ADD COLUMN ticket_yg varchar(100);
ALTER TABLE lamontana.usuario ADD COLUMN soporte_sin_configurar boolean NOT NULL DEFAULT false,
    ADD CONSTRAINT soporte_reservado_bloqueado CHECK (NOT soporte_sin_configurar OR (es_soporte AND estado='DESACTIVADO'));
CREATE FUNCTION lamontana.reservar_soporte() RETURNS void LANGUAGE sql AS $$
    INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado,es_soporte,soporte_sin_configurar)
    SELECT gen_random_uuid(),id_rol,'soporte-'||gen_random_uuid()||'@instalacion.invalid','!','Soporte','YG Soluciones','DESACTIVADO',true,true
    FROM lamontana.rol WHERE codigo='ADMIN_ADMIN'
    ON CONFLICT (es_soporte) WHERE es_soporte DO NOTHING;
$$;
SELECT lamontana.reservar_soporte() WHERE EXISTS (SELECT 1 FROM lamontana.inicializacion_sistema WHERE completada_en IS NOT NULL);
