-- Cada instalación conserva ejercicios individuales separados de sus operaciones comerciales.
CREATE TABLE lamontana.tutorial_progreso (
    id_usuario bigint NOT NULL REFERENCES lamontana.usuario ON DELETE CASCADE,
    recorrido text NOT NULL CHECK (recorrido IN ('cliente','empleado','propietario')),
    version_lecciones integer NOT NULL CHECK (version_lecciones > 0),
    intento bigint NOT NULL DEFAULT 0 CHECK (intento >= 0),
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0),
    estado text NOT NULL DEFAULT 'NUEVO' CHECK (estado IN ('NUEVO','ACTIVO','PAUSADO','COMPLETO')),
    pasos_completados integer NOT NULL DEFAULT 0 CHECK (pasos_completados >= 0),
    elecciones jsonb NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(elecciones) = 'object'),
    PRIMARY KEY (id_usuario, recorrido, version_lecciones)
);

-- Recibos del intento actual. Al reiniciar se eliminan los del intento anterior en la misma transacción.
CREATE TABLE lamontana.tutorial_operacion (
    id_usuario bigint NOT NULL,
    recorrido text NOT NULL,
    version_lecciones integer NOT NULL,
    operacion uuid NOT NULL,
    solicitud jsonb NOT NULL,
    PRIMARY KEY (id_usuario, recorrido, version_lecciones, operacion),
    FOREIGN KEY (id_usuario, recorrido, version_lecciones)
        REFERENCES lamontana.tutorial_progreso ON DELETE CASCADE
);
