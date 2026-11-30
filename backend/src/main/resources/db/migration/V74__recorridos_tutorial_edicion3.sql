-- Sólo amplía el catálogo de recorridos educativos; no concede permisos operativos.
ALTER TABLE lamontana.tutorial_progreso DROP CONSTRAINT tutorial_progreso_recorrido_check;
ALTER TABLE lamontana.tutorial_progreso ADD CONSTRAINT tutorial_progreso_recorrido_check
    CHECK (recorrido IN ('cliente','empleado','propietario','repartidor','punto_retiro','soporte'));
