CREATE TABLE lamontana.mp_restauracion (
    id uuid PRIMARY KEY
);

CREATE TABLE lamontana.mp_contracargo (
    orden uuid NOT NULL REFERENCES lamontana.mp_orden(id),
    caso text NOT NULL,
    cobertura boolean,
    importe numeric(19,2) CHECK (importe > 0),
    fecha timestamptz,
    asentado boolean NOT NULL DEFAULT false,
    PRIMARY KEY (orden, caso)
);
