-- Conserva los intentos en curso al cambiar el texto de la imprenta ficticia.
UPDATE lamontana.tutorial_progreso
SET elecciones = jsonb_set(elecciones, '{webNombre}', to_jsonb(
    CASE WHEN elecciones->>'webNombre' = 'Pliego Sur' THEN 'Imprenta Ejemplo'
    ELSE left('Imprenta Ejemplo', length(elecciones->>'webNombre'))
    END))
WHERE recorrido='propietario' AND elecciones->>'webNombre' <> ''
    AND starts_with('Pliego Sur', elecciones->>'webNombre');
