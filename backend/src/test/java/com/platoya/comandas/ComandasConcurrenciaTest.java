package com.platoya.comandas;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jayway.jsonpath.JsonPath;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ComandasConcurrenciaTest {

    private static final long ESPERA_MAXIMA_MS = 10_000;

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;

    @AfterEach
    void limpiar() {
        jdbc.update("DELETE FROM items_comanda");
        jdbc.update("DELETE FROM comandas");
        jdbc.update("DELETE FROM cuentas");
        jdbc.update("DELETE FROM usuarios WHERE nombre_usuario = 'mozo2'");
        jdbc.update("UPDATE mesas SET estado = 'LIBRE', fecha_baja = NULL WHERE numero BETWEEN 1 AND 8");
    }

    @Test
    void enviar_dosEnviosSimultaneos_numerosCorrelativosSin500() throws Exception {
        jdbc.update("INSERT INTO usuarios (nombre, nombre_usuario, password_hash, rol) "
                + "SELECT 'Mozo Dos', 'mozo2', password_hash, 'MOZO' FROM usuarios WHERE nombre_usuario = 'mozo'");
        String mozo = token("mozo");
        String mozo2 = token("mozo2");
        Long mesa = jdbc.queryForObject("SELECT id FROM mesas WHERE numero = 7", Long.class);
        Long cuenta = ((Number) JsonPath.read(
                post("/cuentas", mozo, Map.of("mesaId", mesa)).getBody(), "$.cuentaId")).longValue();
        Long gaseosa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Gaseosa'", Long.class);
        Map<String, Object> comanda = Map.of("items", List.of(Map.of("productoId", gaseosa, "cantidad", 1)));
        String url = "/cuentas/" + cuenta + "/comandas";

        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try (Connection bloqueo = dataSource.getConnection()) {
            // Con la mesa bloqueada por el test, los dos envíos tienen que quedar esperando el mismo bloqueo:
            // así se garantiza que compiten de verdad, sin depender de los tiempos de cada hilo.
            bloqueo.setAutoCommit(false);
            try (PreparedStatement select = bloqueo.prepareStatement("SELECT id FROM mesas WHERE id = ? FOR UPDATE")) {
                select.setLong(1, mesa);
                select.executeQuery().close();
            }
            Future<ResponseEntity<String>> primero = hilos.submit(() -> post(url, mozo, comanda));
            Future<ResponseEntity<String>> segundo = hilos.submit(() -> post(url, mozo2, comanda));

            assertThat(esperarSesionesBloqueadas(2)).as("los dos envíos esperan el bloqueo de la mesa").isTrue();
            bloqueo.commit();

            List<ResponseEntity<String>> respuestas = List.of(primero.get(10, TimeUnit.SECONDS),
                    segundo.get(10, TimeUnit.SECONDS));
            assertThat(respuestas).allSatisfy(r -> assertThat(r.getStatusCode().value()).isEqualTo(201));
            assertThat(respuestas.stream().map(r -> (Integer) JsonPath.read(r.getBody(), "$.numero")))
                    .containsExactlyInAnyOrder(1, 2);
        } finally {
            hilos.shutdownNow();
        }
        assertThat(jdbc.queryForList("SELECT numero FROM comandas WHERE cuenta_id = ? ORDER BY numero", Integer.class,
                cuenta)).containsExactly(1, 2);
    }

    private boolean esperarSesionesBloqueadas(int cantidad) throws InterruptedException {
        long limite = System.currentTimeMillis() + ESPERA_MAXIMA_MS;
        while (System.currentTimeMillis() < limite) {
            Integer esperando = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity "
                    + "WHERE datname = current_database() AND wait_event_type = 'Lock'", Integer.class);
            if (esperando != null && esperando >= cantidad) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    private ResponseEntity<String> post(String url, String token, Object cuerpo) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) headers.setBearerAuth(token);
        return rest.postForEntity(url, new HttpEntity<>(cuerpo, headers), String.class);
    }

    private String token(String usuario) {
        ResponseEntity<String> respuesta = post("/auth/login", null, Map.of("usuario", usuario, "contrasena", "1234"));
        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        return JsonPath.read(respuesta.getBody(), "$.token");
    }
}
