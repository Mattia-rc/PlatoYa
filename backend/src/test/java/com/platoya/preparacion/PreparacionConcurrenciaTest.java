package com.platoya.preparacion;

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
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jayway.jsonpath.JsonPath;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PreparacionConcurrenciaTest {

    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;

    @AfterEach
    void limpiar() {
        jdbc.update("DELETE FROM items_comanda");
        jdbc.update("DELETE FROM comandas");
        jdbc.update("DELETE FROM cuentas");
        jdbc.update("UPDATE mesas SET estado = 'LIBRE', fecha_baja = NULL WHERE numero BETWEEN 1 AND 8");
    }

    @Test
    void cambiarEstado_dosSolicitudesSimultaneasUnaActualizaYOtraRecibe409() throws Exception {
        String mozo = token("mozo");
        String cocina = token("cocina");
        Long mesa = jdbc.queryForObject("SELECT id FROM mesas WHERE numero = 7", Long.class);
        Long cuenta = JsonPath.<Number>read(post("/cuentas", mozo, Map.of("mesaId", mesa)).getBody(), "$.cuentaId").longValue();
        Long producto = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Hamburguesa completa'", Long.class);
        Long item = JsonPath.<Number>read(post("/cuentas/" + cuenta + "/comandas", mozo,
                Map.of("items", List.of(Map.of("productoId", producto, "cantidad", 1)))).getBody(), "$.items[0].id").longValue();

        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try (Connection bloqueo = dataSource.getConnection()) {
            bloqueo.setAutoCommit(false);
            try (PreparedStatement select = bloqueo.prepareStatement("SELECT id FROM items_comanda WHERE id = ? FOR UPDATE")) {
                select.setLong(1, item);
                select.executeQuery().close();
            }
            Future<ResponseEntity<String>> primero = hilos.submit(() -> patch(item, cocina));
            Future<ResponseEntity<String>> segundo = hilos.submit(() -> patch(item, cocina));
            assertThat(esperarSesionesBloqueadas(2)).isTrue();
            bloqueo.commit();

            assertThat(List.of(primero.get(10, TimeUnit.SECONDS).getStatusCode().value(),
                    segundo.get(10, TimeUnit.SECONDS).getStatusCode().value())).containsExactlyInAnyOrder(200, 409);
        } finally {
            hilos.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT estado FROM items_comanda WHERE id = ?", String.class, item))
                .isEqualTo("EN_PREPARACION");
    }

    private boolean esperarSesionesBloqueadas(int cantidad) throws InterruptedException {
        long limite = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < limite) {
            Integer esperando = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity "
                    + "WHERE datname = current_database() AND wait_event_type = 'Lock'", Integer.class);
            if (esperando != null && esperando >= cantidad) return true;
            Thread.sleep(50);
        }
        return false;
    }

    private ResponseEntity<String> patch(Long id, String token) {
        return exchange("/preparacion/items/" + id + "/estado", HttpMethod.PATCH, token,
                Map.of("estado", "EN_PREPARACION"));
    }

    private ResponseEntity<String> post(String url, String token, Object body) {
        return exchange(url, HttpMethod.POST, token, body);
    }

    private ResponseEntity<String> exchange(String url, HttpMethod method, String token, Object body) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) headers.setBearerAuth(token);
        return rest.exchange(url, method, new HttpEntity<>(body, headers), String.class);
    }

    private String token(String usuario) {
        ResponseEntity<String> respuesta = post("/auth/login", null,
                Map.of("usuario", usuario, "contrasena", "1234"));
        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        return JsonPath.read(respuesta.getBody(), "$.token");
    }
}
