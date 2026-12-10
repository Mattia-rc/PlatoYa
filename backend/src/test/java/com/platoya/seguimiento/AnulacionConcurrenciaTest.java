package com.platoya.seguimiento;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jayway.jsonpath.JsonPath;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AnulacionConcurrenciaTest {

    private static final String BLOQUEAR_ITEM = "SELECT id FROM items_comanda WHERE id = ? FOR UPDATE";
    private static final String BLOQUEAR_CUENTA = "SELECT id FROM cuentas WHERE id = ? FOR UPDATE";
    private static final String COCINA = "(SELECT id FROM usuarios WHERE nombre_usuario = 'cocina')";
    private static final String MOZO = "(SELECT id FROM usuarios WHERE nombre_usuario = 'mozo')";

    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;

    private final OffsetDateTime base = OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS).minusMinutes(10);

    @AfterEach
    void limpiar() {
        jdbc.update("DELETE FROM items_comanda");
        jdbc.update("DELETE FROM comandas");
        jdbc.update("DELETE FROM cuentas");
        jdbc.update("DELETE FROM usuarios WHERE nombre_usuario = 'mozo2'");
        jdbc.update("UPDATE mesas SET estado = 'LIBRE', fecha_baja = NULL WHERE numero BETWEEN 1 AND 8");
    }

    @Test
    void anular_dosAnulacionesSimultaneasUnaGanaYOtraRecibe409() throws Exception {
        jdbc.update("INSERT INTO usuarios (nombre, nombre_usuario, password_hash, rol) "
                + "SELECT 'Mozo Dos', 'mozo2', password_hash, 'MOZO' FROM usuarios WHERE nombre_usuario = 'mozo'");
        Datos datos = crearCuentaConPapas();
        String mozo = token("mozo");
        String mozo2 = token("mozo2");

        ExecutorService hilos = Executors.newFixedThreadPool(2);
        ResponseEntity<String> primera;
        ResponseEntity<String> segunda;
        try (Connection bloqueo = bloquear(BLOQUEAR_ITEM, datos.item())) {
            Future<ResponseEntity<String>> deMozo = hilos.submit(() -> anular(datos.item(), mozo, "{}"));
            Future<ResponseEntity<String>> deMozo2 = hilos.submit(() -> anular(datos.item(), mozo2, "{}"));
            assertThat(esperarSesionesBloqueadas(2)).isTrue();
            bloqueo.commit();
            primera = deMozo.get(10, TimeUnit.SECONDS);
            segunda = deMozo2.get(10, TimeUnit.SECONDS);
        } finally {
            hilos.shutdownNow();
        }

        assertThat(List.of(primera.getStatusCode().value(), segunda.getStatusCode().value()))
                .containsExactlyInAnyOrder(200, 409);
        ResponseEntity<String> perdedora = primera.getStatusCode().value() == 409 ? primera : segunda;
        assertThat(perdedora.getBody()).doesNotContain("\"codigo\"");
        assertThat(JsonPath.<String>read(perdedora.getBody(), "$.mensaje")).isEqualTo("El ítem ya está anulado.");
        String ganador = primera.getStatusCode().value() == 200 ? "mozo" : "mozo2";
        Map<String, Object> fila = fila(datos.item());
        assertThat(fila.get("estado")).isEqualTo("ANULADO");
        assertThat(fila.get("anulado_por_id")).isEqualTo(idUsuario(ganador));
    }

    @ParameterizedTest(name = "anular primero: {0}")
    @ValueSource(booleans = {true, false})
    void anular_simultaneoConComenzarRespetaMerma(boolean anularPrimero) throws Exception {
        Datos datos = crearCuentaConPapas();
        String mozo = token("mozo");
        String cocina = token("cocina");

        Resultados r = enOrden(datos.item(), anularPrimero,
                () -> anular(datos.item(), mozo, "{\"motivo\": \"cliente desiste\"}"),
                () -> exchange("/preparacion/items/" + datos.item() + "/estado", HttpMethod.PATCH, cocina,
                        Map.of("estado", "EN_PREPARACION")));

        assertThat(r.anular().getStatusCode().value()).isEqualTo(200);
        assertThat(r.otra().getStatusCode().value()).isEqualTo(anularPrimero ? 409 : 200);
        Map<String, Object> fila = fila(datos.item());
        assertThat(fila.get("estado")).isEqualTo("ANULADO");
        if (r.otra().getStatusCode().value() == 200) {
            assertThat(fila.get("fecha_preparacion")).isNotNull();
            assertThat(fila.get("merma")).isEqualTo(true);
            assertThat(comparar(datos.item(), "fecha_anulacion >= fecha_preparacion")).isTrue();
        } else {
            assertThat(fila.get("fecha_preparacion")).isNull();
            assertThat(fila.get("merma")).isEqualTo(false);
        }
    }

    @ParameterizedTest(name = "anular primero: {0}")
    @ValueSource(booleans = {true, false})
    void anular_simultaneoConEntregar(boolean anularPrimero) throws Exception {
        Datos datos = crearCuentaConPapas();
        jdbc.update("UPDATE items_comanda SET estado = 'LISTO', fecha_preparacion = ?, preparado_por_id = " + COCINA
                + ", fecha_listo = ?, listo_por_id = " + COCINA + " WHERE id = ?",
                base.plusMinutes(1), base.plusMinutes(2), datos.item());
        String admin = token("admin");
        String mozo = token("mozo");

        Resultados r = enOrden(datos.item(), anularPrimero,
                () -> anular(datos.item(), admin, "{\"motivo\": \"plato devuelto\"}"),
                () -> exchange("/items/" + datos.item() + "/entregar", HttpMethod.POST, mozo, Map.of()));

        Map<String, Object> fila = fila(datos.item());
        assertThat(fila.get("fecha_listo")).isNotNull();
        if (anularPrimero) {
            assertThat(r.anular().getStatusCode().value()).isEqualTo(200);
            assert409(r.otra(), null, "Solo se puede entregar un ítem listo.");
            assertThat(fila.get("estado")).isEqualTo("ANULADO");
            assertThat(fila.get("merma")).isEqualTo(true);
            assertThat(fila.get("fecha_entrega")).isNull();
        } else {
            assertThat(r.otra().getStatusCode().value()).isEqualTo(200);
            assert409(r.anular(), "RN-20", "Un ítem entregado no se puede anular.");
            assertThat(fila.get("estado")).isEqualTo("ENTREGADO");
            assertThat(fila.get("merma")).isEqualTo(false);
            assertThat(fila.get("fecha_entrega")).isNotNull();
            assertThat(fila.get("entregado_por_id")).isEqualTo(idUsuario("mozo"));
        }
    }

    private static void assert409(ResponseEntity<String> respuesta, String codigo, String mensaje) {
        assertThat(respuesta.getStatusCode().value()).isEqualTo(409);
        if (codigo == null) {
            assertThat(respuesta.getBody()).doesNotContain("\"codigo\"");
        } else {
            assertThat(JsonPath.<String>read(respuesta.getBody(), "$.codigo")).isEqualTo(codigo);
        }
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje")).isEqualTo(mensaje);
    }

    @Test
    void anular_esperaLaCuentaYRechazaSiQuedoPagada() throws Exception {
        Datos datos = crearCuentaConPapas();
        jdbc.update("UPDATE items_comanda SET estado = 'ENTREGADO', fecha_preparacion = ?, preparado_por_id = "
                + COCINA + ", fecha_listo = ?, listo_por_id = " + COCINA + ", fecha_entrega = ?, entregado_por_id = "
                + MOZO + " WHERE id = ?", base.plusMinutes(1), base.plusMinutes(2), base.plusMinutes(3),
                datos.item());
        String admin = token("admin");

        ExecutorService hilos = Executors.newSingleThreadExecutor();
        ResponseEntity<String> respuesta;
        try (Connection bloqueo = bloquear(BLOQUEAR_CUENTA, datos.cuenta())) {
            Future<ResponseEntity<String>> anulacion = hilos.submit(
                    () -> anular(datos.item(), admin, "{\"motivo\": \"plato devuelto\"}"));
            assertThat(esperarSesionesBloqueadas(1)).isTrue();
            try (PreparedStatement pagar = bloqueo.prepareStatement(
                    "UPDATE cuentas SET estado = 'PAGADA', fecha_cierre = ? WHERE id = ?")) {
                pagar.setObject(1, OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS));
                pagar.setLong(2, datos.cuenta());
                pagar.executeUpdate();
            }
            bloqueo.commit();
            respuesta = anulacion.get(10, TimeUnit.SECONDS);
        } finally {
            hilos.shutdownNow();
        }

        assertThat(respuesta.getStatusCode().value()).isEqualTo(409);
        assertThat(respuesta.getBody()).doesNotContain("\"codigo\"");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje"))
                .isEqualTo("No se puede anular un ítem de una cuenta pagada.");
        assertThat(fila(datos.item()).get("estado")).isEqualTo("ENTREGADO");
    }

    /**
     * Con el ítem bloqueado por JDBC, lanza una request, espera a que quede bloqueada, lanza la otra y espera las
     * dos. Postgres le da el lock de la fila al primero que espera, así que el orden es determinista.
     */
    private Resultados enOrden(Long item, boolean anularPrimero, Callable<ResponseEntity<String>> anulacion,
            Callable<ResponseEntity<String>> otra) throws Exception {
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try (Connection bloqueo = bloquear(BLOQUEAR_ITEM, item)) {
            Future<ResponseEntity<String>> primera = hilos.submit(anularPrimero ? anulacion : otra);
            assertThat(esperarSesionesBloqueadas(1)).isTrue();
            Future<ResponseEntity<String>> segunda = hilos.submit(anularPrimero ? otra : anulacion);
            assertThat(esperarSesionesBloqueadas(2)).isTrue();
            bloqueo.commit();
            ResponseEntity<String> deLaPrimera = primera.get(10, TimeUnit.SECONDS);
            ResponseEntity<String> deLaSegunda = segunda.get(10, TimeUnit.SECONDS);
            return anularPrimero ? new Resultados(deLaPrimera, deLaSegunda) : new Resultados(deLaSegunda, deLaPrimera);
        } finally {
            hilos.shutdownNow();
        }
    }

    private Connection bloquear(String sql, Long id) throws Exception {
        Connection conexion = dataSource.getConnection();
        conexion.setAutoCommit(false);
        try (PreparedStatement select = conexion.prepareStatement(sql)) {
            select.setLong(1, id);
            select.executeQuery().close();
        }
        return conexion;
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

    private Map<String, Object> fila(Long item) {
        return jdbc.queryForMap("SELECT estado, fecha_preparacion, fecha_listo, fecha_entrega, fecha_anulacion, "
                + "entregado_por_id, anulado_por_id, merma FROM items_comanda WHERE id = ?", item);
    }

    private boolean comparar(Long item, String condicion) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT " + condicion + " FROM items_comanda WHERE id = ?",
                Boolean.class, item));
    }

    private Long idUsuario(String usuario) {
        return jdbc.queryForObject("SELECT id FROM usuarios WHERE nombre_usuario = ?", Long.class, usuario);
    }

    private Datos crearCuentaConPapas() {
        String mozo = token("mozo");
        Long mesa = jdbc.queryForObject("SELECT id FROM mesas WHERE numero = 7", Long.class);
        Long cuenta = JsonPath.<Number>read(exchange("/cuentas", HttpMethod.POST, mozo, Map.of("mesaId", mesa))
                .getBody(), "$.cuentaId").longValue();
        Long papas = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Porción de papas'", Long.class);
        ResponseEntity<String> respuesta = exchange("/cuentas/" + cuenta + "/comandas", HttpMethod.POST, mozo,
                Map.of("items", List.of(Map.of("productoId", papas, "cantidad", 1))));
        assertThat(respuesta.getStatusCode().value()).isEqualTo(201);
        return new Datos(cuenta, JsonPath.<Number>read(respuesta.getBody(), "$.items[0].id").longValue());
    }

    private ResponseEntity<String> anular(Long item, String token, String body) {
        return exchange("/items/" + item + "/anular", HttpMethod.POST, token, body);
    }

    private ResponseEntity<String> exchange(String url, HttpMethod method, String token, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        return rest.exchange(url, method, new HttpEntity<>(body, headers), String.class);
    }

    private String token(String usuario) {
        ResponseEntity<String> respuesta = exchange("/auth/login", HttpMethod.POST, null,
                Map.of("usuario", usuario, "contrasena", "1234"));
        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        return JsonPath.read(respuesta.getBody(), "$.token");
    }

    private record Datos(Long cuenta, Long item) {}

    private record Resultados(ResponseEntity<String> anular, ResponseEntity<String> otra) {}
}
