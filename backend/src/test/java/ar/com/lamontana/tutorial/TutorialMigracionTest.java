package ar.com.lamontana.tutorial;
import static org.assertj.core.api.Assertions.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class TutorialMigracionTest {
    @Test void ampliarRecorridosConservaLaEdicionAnteriorYSusOperaciones() throws Exception {
        try(var pg=EmbeddedPostgres.builder().start()) {
            var ds=pg.getPostgresDatabase();var j=new JdbcTemplate(ds);
            Flyway.configure().dataSource(ds).schemas("lamontana").defaultSchema("lamontana").target("73").load().migrate();
            long usuario=j.queryForObject("INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado) SELECT gen_random_uuid(),id_rol,'historial@example.test','hash-de-prueba','Historia','Tutorial','ACTIVO' FROM lamontana.rol WHERE codigo='CLIENTE' RETURNING id_usuario",Long.class);
            j.update("INSERT INTO lamontana.tutorial_progreso(id_usuario,recorrido,version_lecciones,estado,pasos_completados) VALUES(?,'cliente',2,'PAUSADO',3)",usuario);
            j.update("INSERT INTO lamontana.tutorial_operacion(id_usuario,recorrido,version_lecciones,operacion,solicitud) VALUES(?,'cliente',2,gen_random_uuid(),'{\"accion\":\"pausar\"}')",usuario);
            var antes=j.queryForList("SELECT to_jsonb(t)::text FROM lamontana.tutorial_progreso t",String.class);
            var operaciones=j.queryForList("SELECT to_jsonb(t)::text FROM lamontana.tutorial_operacion t",String.class);
            Flyway.configure().dataSource(ds).schemas("lamontana").defaultSchema("lamontana").load().migrate();
            assertThat(j.queryForList("SELECT to_jsonb(t)::text FROM lamontana.tutorial_progreso t",String.class)).isEqualTo(antes);
            assertThat(j.queryForList("SELECT to_jsonb(t)::text FROM lamontana.tutorial_operacion t",String.class)).isEqualTo(operaciones);
            for(var rol:java.util.List.of("repartidor","punto_retiro","soporte"))j.update("INSERT INTO lamontana.tutorial_progreso(id_usuario,recorrido,version_lecciones) VALUES(?,?,3)",usuario,rol);
            assertThat(j.queryForObject("SELECT count(*) FROM lamontana.pedido",Integer.class)).isZero();
            assertThat(j.queryForObject("SELECT count(*) FROM lamontana.caja_egreso",Integer.class)).isZero();
        }
    }
}
