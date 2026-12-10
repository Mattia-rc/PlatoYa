package com.platoya;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Escenario "La migración no rompe datos existentes": aplica V3 sobre una base con V1, V2 y un ítem anterior a V3.
 * Sin contexto de Spring; cada test usa su propio contenedor.
 */
@Testcontainers
class MigracionV3Test {

    @Container
    PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    private final OffsetDateTime base = OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS).minusMinutes(10);

    private DataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void conectar() {
        dataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword());
        jdbc = new JdbcTemplate(dataSource);
    }

    @Test
    void v3_sobreBaseConItemsPrevios_dejaLasColumnasEnNuloYTrabaElItemViejo() {
        flyway("2").migrate();
        Long item = insertarItem();
        jdbc.update("UPDATE items_comanda SET estado = 'EN_PREPARACION', fecha_preparacion = ? WHERE id = ?",
                base.plusMinutes(1), item);

        flyway(null).migrate();

        MigrationInfo v3 = flyway(null).info().current();
        assertThat(v3.getVersion().getVersion()).isEqualTo("3");
        assertThat(v3.getState()).isEqualTo(MigrationState.SUCCESS);
        Map<String, Object> fila = jdbc.queryForMap("SELECT estado, fecha_preparacion, preparado_por_id, "
                + "listo_por_id, entregado_por_id FROM items_comanda WHERE id = ?", item);
        assertThat(fila.get("estado")).isEqualTo("EN_PREPARACION");
        assertThat(fila.get("fecha_preparacion")).isNotNull();
        assertThat(fila.get("preparado_por_id")).isNull();
        assertThat(fila.get("listo_por_id")).isNull();
        assertThat(fila.get("entregado_por_id")).isNull();

        assertThatThrownBy(() -> jdbc.update("UPDATE items_comanda SET estado = 'LISTO', fecha_listo = ?, "
                + "listo_por_id = (SELECT id FROM usuarios WHERE nombre_usuario = 'cocina') WHERE id = ?",
                base.plusMinutes(2), item))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_items_preparado_por");
    }

    @Test
    void v3_rechazaUnaFechaSinSuUsuario() {
        flyway(null).migrate();
        Long item = insertarItem();

        assertThatThrownBy(() -> jdbc.update("UPDATE items_comanda SET estado = 'EN_PREPARACION', "
                + "fecha_preparacion = ? WHERE id = ?", base.plusMinutes(1), item))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_items_preparado_por");
    }

    private Flyway flyway(String target) {
        var config = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    /** Cuenta, comanda e ítem PENDIENTE de hamburguesa en la Mesa 7, con los usuarios y productos de V2. */
    private Long insertarItem() {
        Long cuenta = jdbc.queryForObject("INSERT INTO cuentas (mesa_id, mozo_apertura_id, fecha_apertura) "
                + "VALUES ((SELECT id FROM mesas WHERE numero = 7), "
                + "(SELECT id FROM usuarios WHERE nombre_usuario = 'mozo'), ?) RETURNING id", Long.class, base);
        Long comanda = jdbc.queryForObject("INSERT INTO comandas (cuenta_id, mozo_id, numero, fecha_envio) "
                + "VALUES (?, (SELECT id FROM usuarios WHERE nombre_usuario = 'mozo'), 1, ?) RETURNING id",
                Long.class, cuenta, base);
        return jdbc.queryForObject("INSERT INTO items_comanda (comanda_id, producto_id, nombre_producto, "
                + "precio_unitario, destino, cantidad) SELECT ?, id, nombre, precio, 'COCINA', 1 FROM productos "
                + "WHERE nombre = 'Hamburguesa completa' RETURNING id", Long.class, comanda);
    }
}
