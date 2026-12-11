package ar.com.lamontana;

import static org.assertj.core.api.Assertions.*;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.charset.StandardCharsets;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

class MigracionesDeInstalacionTest {
    @org.junit.jupiter.api.io.TempDir java.nio.file.Path archivos;
    private static final String HISTORIAL = "SELECT * FROM lamontana.flyway_schema_history ORDER BY installed_rank";

    private void preparar(DataSource ds, int version) {
        Flyway.configure().dataSource(ds).schemas("lamontana").defaultSchema("lamontana")
                .target(String.valueOf(version)).load().migrate();
    }

    private void arrancar(EmbeddedPostgres pg) {
        arrancar(pg, "DESARROLLO");
    }

    private void arrancar(EmbeddedPostgres pg, String modo) {
        try (var app = new SpringApplicationBuilder(LaMontanaApplication.class).run("--server.port=0",
                "--spring.datasource.url=" + pg.getJdbcUrl("postgres", "postgres"),
                "--lamontana.archivos.directorio=" + archivos, "--spring.datasource.username=postgres", "--spring.datasource.password=", "--lamontana.instalacion.modo=" + modo)) {
            app.getBean(Flyway.class).validate();
        }
    }

    @Test void instalacionNuevaYReinicioConservanElEsquemaYLosSaldosVacios() throws Exception {
        try (var pg = EmbeddedPostgres.builder().start()) {
            var jdbc = new JdbcTemplate(pg.getPostgresDatabase());
            for (int inicio = 0; inicio < 2; inicio++) {
                arrancar(pg, "STANDARD");
                assertThat(jdbc.queryForList("""
                    SELECT version::integer FROM lamontana.flyway_schema_history
                    WHERE version IS NOT NULL AND success ORDER BY installed_rank
                    """, Integer.class)).containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(1, 80).boxed().toList());
                for (String tabla : java.util.List.of("sucursal","usuario","impresora","punto_entrega","cuenta_punto",
                        "configuracion_version","cotizacion","pedido","pago","caja_movimiento","caja_arqueo","rendicion_punto","conexion_impresora_local","envio_impresion_local","evento_envio_impresion_local","mp_contracargo","mp_restauracion")) {
                    assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana." + tabla, Integer.class)).as(tabla).isZero();
                }
            }
        }
    }

    @Test void unaSucursalConPedidoQuedaProtegidaYConservaElPedidoFinalizadoYSuPago() throws Exception {
        try (var pg = EmbeddedPostgres.builder().start()) {
            var ds = pg.getPostgresDatabase();
            preparar(ds, 43);
            var db = new JdbcTemplate(ds);
            db.execute(new ClassPathResource("migraciones/pedido-con-pago.sql").getContentAsString(StandardCharsets.UTF_8));
            Flyway.configure().dataSource(ds).schemas("lamontana").defaultSchema("lamontana").load().migrate();
            var tx = new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds));
            var organizacion = new ar.com.lamontana.organizacion.OrganizacionService(db, null, null);
            String admin = "admin@example.test";
            var sucursal = db.queryForObject("SELECT codigo_publico FROM lamontana.sucursal", java.util.UUID.class);
            var impacto = organizacion.impactoBaja(sucursal, admin);
            assertThat(impacto.vinculos()).anyMatch(v -> v.grupo().equals("Pedidos en curso") && v.bloquea());
            assertThatThrownBy(() -> tx.executeWithoutResult(t -> organizacion.eliminarSucursal(sucursal, impacto.version(), impacto.huella(), admin)))
                    .isInstanceOf(org.springframework.web.server.ResponseStatusException.class).hasMessageContaining("409");
            tx.executeWithoutResult(t -> {
                db.update("UPDATE lamontana.pedido SET estado='CANCELADO',finalizada_en=now(),version=version+1");
                db.update("UPDATE lamontana.reserva_entrega SET estado='LIBERADA'");
                db.update("""
                        INSERT INTO lamontana.historial_estado_pedido(id_pedido,id_actor,id_operacion,huella,estado_destino,motivo,fecha,
                            estado_origen,version_pedido,accion,mensaje_cliente,actor_nombre,actor_tipo)
                        SELECT id_pedido,id_usuario_creador,gen_random_uuid(),repeat('b',64),'CANCELADO','A pedido del cliente',now(),
                            'PENDIENTE_REVISION',version,'CANCELAR','A pedido del cliente','Admin Test','ADMIN_ADMIN' FROM lamontana.pedido
                        """);
            });
            String historia = """
                    SELECT p.codigo_publico,p.estado,p.total,s.nombre,g.importe,u.correo
                    FROM lamontana.pedido_actual p JOIN lamontana.sucursal s USING(id_sucursal)
                    JOIN lamontana.usuario u ON u.id_usuario=p.id_usuario_creador JOIN lamontana.pago g USING(id_cotizacion)
                    """;
            var antes = db.queryForMap(historia);
            var confirmado = organizacion.impactoBaja(sucursal, admin);
            tx.executeWithoutResult(t -> organizacion.eliminarSucursal(sucursal, confirmado.version(), confirmado.huella(), admin));
            assertThat(db.queryForMap(historia)).isEqualTo(antes).containsEntry("estado","CANCELADO");
            assertThat(db.queryForObject("SELECT eliminada_en IS NOT NULL FROM lamontana.sucursal", Boolean.class)).isTrue();
        }
    }

    @Test void reservaUnaSolaIdentidadBloqueadaParaUnPropietarioInstaladoEnV48() throws Exception {
        try (var pg = EmbeddedPostgres.builder().start()) {
            preparar(pg.getPostgresDatabase(), 48);
            var jdbc = new JdbcTemplate(pg.getPostgresDatabase());
            long propietario = jdbc.queryForObject("""
                INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado,es_administrador_propietario)
                SELECT gen_random_uuid(),id_rol,'propietario@example.test','hash-existente','Propietario','Prueba','ACTIVO',true
                  FROM lamontana.rol WHERE codigo='ADMIN_ADMIN' RETURNING id_usuario
                """,Long.class);
            jdbc.update("UPDATE lamontana.inicializacion_sistema SET completada_en=now(),id_usuario_propietario=?", propietario);
            jdbc.update("""
                INSERT INTO lamontana.tutorial_progreso(id_usuario,recorrido,version_lecciones,intento,revision,estado,pasos_completados,elecciones)
                VALUES (?,'propietario',2,1,4,'PAUSADO',1,'{"webNombre":"Pliego Sur","webIdentidad":"si"}')
                """, propietario);
            arrancar(pg);
            assertThat(jdbc.queryForObject("SELECT elecciones->>'webNombre' FROM lamontana.tutorial_progreso", String.class))
                    .isEqualTo("Imprenta Ejemplo");
            assertThat(jdbc.queryForObject("SELECT revision FROM lamontana.tutorial_progreso", Long.class)).isEqualTo(4L);
            assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM lamontana.usuario WHERE es_soporte AND soporte_sin_configurar AND estado='DESACTIVADO'
                    AND correo='soporteyg@yg-soluciones.com' AND NOT lamontana.soporte_habilitado(id_usuario)
                """,Integer.class)).isOne();
            assertThat(jdbc.queryForObject("SELECT hash_contrasena FROM lamontana.usuario WHERE id_usuario=?",String.class,propietario)).isEqualTo("hash-existente");
        }
    }

    @Test void unaColisionConOtraCuentaDetieneV50SinModificarLasFilas() throws Exception {
        try (var pg = EmbeddedPostgres.builder().start()) {
            var ds = pg.getPostgresDatabase();
            preparar(ds, 49);
            var jdbc = new JdbcTemplate(ds);
            jdbc.execute("SELECT lamontana.reservar_soporte()");
            jdbc.update("""
                INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado)
                SELECT gen_random_uuid(),id_rol,'SoporteYG@yg-soluciones.com','hash-existente','Otra','Cuenta','ACTIVO'
                FROM lamontana.rol WHERE codigo='CLIENTE'
                """);
            var cuentas = jdbc.queryForList("SELECT * FROM lamontana.usuario ORDER BY id_usuario");
            assertThatThrownBy(() -> preparar(ds, 50))
                    .hasStackTraceContaining("El correo SoporteYG@yg-soluciones.com pertenece a otra cuenta.");
            assertThat(jdbc.queryForList("SELECT * FROM lamontana.usuario ORDER BY id_usuario")).isEqualTo(cuentas);
        }
    }

    @Test void actualizaV47ConElIntentoParcialYLosRecibosDeLaGuiaAnterior() throws Exception {
        try (var pg = EmbeddedPostgres.builder().start()) {
            preparar(pg.getPostgresDatabase(),47);
            var db = new JdbcTemplate(pg.getPostgresDatabase());
            long cuenta = db.queryForObject("""
                    INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado)
                    SELECT gen_random_uuid(),id_rol,'guia@example.test','hash-fixture','Guía','Práctica','ACTIVO'
                    FROM lamontana.rol WHERE codigo='CLIENTE' RETURNING id_usuario
                    """,Long.class);
            db.update("""
                    INSERT INTO lamontana.tutorial_progreso(id_usuario,recorrido,version_lecciones,intento,revision,estado,pasos_completados,elecciones)
                    VALUES (?,'cliente',2,1,4,'PAUSADO',1,'{"ficha":"impresiones","nombreMara":"2"}')
                    """,cuenta);
            db.update("""
                    INSERT INTO lamontana.tutorial_operacion(id_usuario,recorrido,version_lecciones,operacion,solicitud)
                    VALUES (?,'cliente',2,gen_random_uuid(),'{"accion":"pausar","elecciones":{}}')
                    """,cuenta);
            var avance = db.queryForMap("SELECT * FROM lamontana.tutorial_progreso");
            var recibo = db.queryForMap("SELECT * FROM lamontana.tutorial_operacion");
            arrancar(pg);
            assertThat(db.queryForMap("SELECT * FROM lamontana.tutorial_progreso"))
                    .containsAllEntriesOf(avance).containsEntry("segmento",null).hasSize(avance.size()+1);
            assertThat(db.queryForMap("SELECT * FROM lamontana.tutorial_operacion")).isEqualTo(recibo);
        }
    }

    @Test
    void actualizaDesdeV43YV45ConservandoPedidosPagosYSoporte() throws Exception {
        try (var remoto = EmbeddedPostgres.builder().start(); var v45 = EmbeddedPostgres.builder().start()) {
            preparar(remoto.getPostgresDatabase(), 43);
            var negocio = new JdbcTemplate(remoto.getPostgresDatabase());
            negocio.execute(new ClassPathResource("migraciones/pedido-con-pago.sql").getContentAsString(StandardCharsets.UTF_8));
            String consulta = """
                    SELECT to_jsonb(i) AS impresora, to_jsonb(p) AS pedido, (to_jsonb(g)-'destino_cobro_punto'-'nombre_destino_cobro'-'id_sucursal_receptora') AS pago,
                           (to_jsonb(c)-'id_preparacion_interna') AS cotizacion, (to_jsonb(r)-'id_version_red_punto') AS reserva,
                           (to_jsonb(h)-'origen_registro') AS historial, to_jsonb(f) AS evento_financiero
                    FROM lamontana.pedido p JOIN lamontana.cotizacion c USING(id_cotizacion)
                    JOIN lamontana.pago g USING(id_cotizacion) JOIN lamontana.reserva_entrega r USING(id_pedido)
                    JOIN lamontana.historial_estado_pedido h USING(id_pedido)
                    JOIN lamontana.evento_financiero f ON f.id_evento=g.id_evento
                    JOIN lamontana.impresora i ON i.id_sucursal=p.id_sucursal
                    """;
            var operacion = negocio.queryForMap(consulta);
            var historialRemoto = negocio.queryForList(HISTORIAL);
            arrancar(remoto);
            assertThat(negocio.queryForMap(consulta)).isEqualTo(operacion);
            assertThat(negocio.queryForObject("SELECT count(*) FROM lamontana.historial_estado_pedido WHERE origen_registro<>'OPERADOR'", Integer.class)).isZero();
            assertThat(negocio.queryForList(HISTORIAL).subList(0, historialRemoto.size())).isEqualTo(historialRemoto);
            assertThat(negocio.queryForObject("SELECT modo FROM lamontana.entorno_instalacion", String.class)).isEqualTo("DESARROLLO");
            assertThat(negocio.queryForObject("SELECT count(*) FROM lamontana.usuario WHERE es_soporte", Integer.class)).isZero();

            preparar(v45.getPostgresDatabase(), 45);
            var soporte = new JdbcTemplate(v45.getPostgresDatabase());
            soporte.execute(new ClassPathResource("migraciones/pedido-con-pago.sql").getContentAsString(StandardCharsets.UTF_8));
            var operacionV45 = soporte.queryForMap(consulta);
            soporte.execute("""
                    INSERT INTO lamontana.entorno_instalacion VALUES (true,gen_random_uuid(),'DESARROLLO',now());
                    INSERT INTO lamontana.usuario(codigo_publico,id_rol,correo,hash_contrasena,nombre,apellido,estado,es_soporte,es_administrador_propietario)
                      SELECT gen_random_uuid(),id_rol,correo,'hash-prueba','Cuenta','Test','ACTIVO',es_soporte,NOT es_soporte
                      FROM lamontana.rol CROSS JOIN (VALUES ('soporte@example.test',true),('propietario@example.test',false)) x(correo,es_soporte)
                      WHERE codigo='ADMIN_ADMIN';
                    INSERT INTO lamontana.autorizacion_soporte(id_usuario_soporte,id_usuario_habilitante,motivo,estado,fecha_inicio,fecha_fin)
                      SELECT s.id_usuario,a.id_usuario,'Actualización','VIGENTE',now(),now()+interval '1 hour'
                      FROM lamontana.usuario s, lamontana.usuario a WHERE s.es_soporte AND a.es_administrador_propietario;
                    INSERT INTO lamontana.evento_soporte(id_usuario,tipo,recurso,resultado)
                      SELECT id_usuario,'ACCESO','administracion',200 FROM lamontana.usuario WHERE es_soporte;
                    """);
            String consultaSoporte = """
                    SELECT to_jsonb(e) AS entorno, (to_jsonb(s)-'soporte_sin_configurar'-'correo'-'alias_acceso'-'eliminado_en'-'correo_local') AS cuenta, (to_jsonb(p)-'soporte_sin_configurar'-'alias_acceso'-'eliminado_en'-'correo_local') AS propietario,
                           (to_jsonb(a)-'ticket_yg') AS autorizacion, to_jsonb(h) AS evento, lamontana.soporte_habilitado(s.id_usuario) AS habilitado
                    FROM lamontana.entorno_instalacion e CROSS JOIN lamontana.autorizacion_soporte a
                    JOIN lamontana.usuario s ON s.id_usuario=a.id_usuario_soporte
                    JOIN lamontana.usuario p ON p.id_usuario=a.id_usuario_habilitante
                    JOIN lamontana.evento_soporte h ON h.id_usuario=s.id_usuario
                    """;
            var cuentas = soporte.queryForMap(consultaSoporte);
            var historialAnterior = soporte.queryForList(HISTORIAL);
            arrancar(v45);
            assertThat(soporte.queryForMap(consultaSoporte)).isEqualTo(cuentas);
            assertThat(soporte.queryForObject("SELECT correo FROM lamontana.usuario WHERE es_soporte", String.class))
                    .isEqualTo("soporteyg@yg-soluciones.com");
            assertThat(soporte.queryForObject("SELECT count(*) FROM lamontana.usuario WHERE correo_local OR eliminado_en IS NOT NULL", Integer.class)).isZero();
            assertThat(soporte.queryForList(HISTORIAL).subList(0, historialAnterior.size())).isEqualTo(historialAnterior);
            assertThat(soporte.queryForMap(consulta)).isEqualTo(operacionV45);
            for (var pg : java.util.List.of(remoto, v45)) {
                var db = new JdbcTemplate(pg.getPostgresDatabase());
                var completo = db.queryForList(HISTORIAL);
                arrancar(pg);
                assertThat(db.queryForList(HISTORIAL)).isEqualTo(completo);
                assertThat(db.queryForMap(consulta)).isEqualTo(pg == remoto ? operacion : operacionV45);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {39, 40, 43, 44})
    void completaPrefijosValidosSinCrearCuentaDeSoporte(int version) throws Exception {
        try (var pg = EmbeddedPostgres.builder().start()) {
            preparar(pg.getPostgresDatabase(), version);
            arrancar(pg);
            var jdbc = new JdbcTemplate(pg.getPostgresDatabase());
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.flyway_schema_history WHERE version='46' AND success", Integer.class)).isOne();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lamontana.usuario WHERE es_soporte", Integer.class)).isZero();
        }
    }

    @Test
    void conservaElModoStandardYLaIdentidadDesdeV45() throws Exception {
        try (var pg = EmbeddedPostgres.builder().start()) {
            preparar(pg.getPostgresDatabase(), 45);
            var jdbc = new JdbcTemplate(pg.getPostgresDatabase());
            jdbc.update("INSERT INTO lamontana.entorno_instalacion VALUES (true,gen_random_uuid(),'STANDARD',now())");
            String consulta = "SELECT * FROM lamontana.entorno_instalacion";
            var identidad = jdbc.queryForMap(consulta);
            arrancar(pg, "STANDARD");
            assertThat(jdbc.queryForMap(consulta)).isEqualTo(identidad);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            checksum=0                            | checksum mismatch
            script='V41__soporte_temporal.sql' | Historial de migraciones incompatible
            success=false                         | Migración fallida
            version='99'                          | Historial de migraciones incompatible
            """)
    void rechazaHistorialIncompatibleAntesDeMigrar(String alteracion, String diagnostico) throws Exception {
        try (var pg = EmbeddedPostgres.builder().start()) {
            preparar(pg.getPostgresDatabase(), 41);
            var jdbc = new JdbcTemplate(pg.getPostgresDatabase());
            jdbc.update("UPDATE lamontana.flyway_schema_history SET " + alteracion + " WHERE version='41'");
            var antes = jdbc.queryForList(HISTORIAL);
            assertThatThrownBy(() -> arrancar(pg)).hasStackTraceContaining(diagnostico);
            assertThat(jdbc.queryForList(HISTORIAL)).isEqualTo(antes);
            assertThat(jdbc.queryForObject("SELECT to_regclass('lamontana.preparacion_cliente') IS NULL", Boolean.class)).isTrue();
        }
    }
}
