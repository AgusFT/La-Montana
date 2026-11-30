package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;

public class V50__Identidad_tecnica_fija extends BaseJavaMigration {
    @Override
    public void migrate(Context context) {
        var jdbc = new JdbcTemplate(new SingleConnectionDataSource(context.getConnection(), true));
        jdbc.execute("LOCK TABLE lamontana.usuario IN SHARE ROW EXCLUSIVE MODE");
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM lamontana.usuario
                    WHERE lower(correo)='soporteyg@yg-soluciones.com' AND NOT es_soporte)
                """, Boolean.class))) {
            throw new IllegalStateException("El correo SoporteYG@yg-soluciones.com pertenece a otra cuenta. Corregí la colisión antes de actualizar La Montaña.");
        }

        // Las sesiones anteriores contienen el principal viejo. La ventana de autorización se conserva.
        jdbc.update("""
                DELETE FROM lamontana.sesion_http WHERE principal_name IN (
                    SELECT correo FROM lamontana.usuario WHERE es_soporte AND correo<>'soporteyg@yg-soluciones.com'
                )
                """);
        jdbc.update("""
                UPDATE lamontana.usuario SET correo='soporteyg@yg-soluciones.com', correo_verificado_en=NULL
                WHERE es_soporte AND correo<>'soporteyg@yg-soluciones.com'
                """);
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM lamontana.usuario WHERE es_soporte AND soporte_sin_configurar)
                """, Boolean.class))) {
            String hash = "{pbkdf2@SpringSecurity_v5_8}" +
                    Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode("12345678");
            jdbc.update("UPDATE lamontana.usuario SET hash_contrasena=? WHERE es_soporte AND soporte_sin_configurar", hash);
        }
        jdbc.execute("""
                ALTER TABLE lamontana.usuario ADD CONSTRAINT usuario_correo_tecnico_reservado CHECK (
                    (es_soporte AND correo='soporteyg@yg-soluciones.com')
                    OR (NOT es_soporte AND lower(correo)<>'soporteyg@yg-soluciones.com')
                )
                """);
        jdbc.execute("DROP FUNCTION lamontana.reservar_soporte()");
    }
}
