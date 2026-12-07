package com.platoya.pagos;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jayway.jsonpath.JsonPath;
import com.platoya.comandas.EstadoItem;
import com.platoya.pagos.CasoAnalisis.Caso;

/**
 * Una conexión JDBC toma la fila con FOR UPDATE, se lanzan las requests y se suelta cuando quedan esperando.
 * Qué prueba cada test si se quita el @Lock de CuentaRepository.findByIdParaActualizar, que comparten el pago, la
 * anulación de un ítem y el envío de una comanda:
 * <ul>
 * <li>dos pagos: pasa igual, porque uq_pagos_cuenta rechaza el segundo; prueba que nunca hay dos pagos ni un 500;</li>
 * <li>anular un ítem: falla porque la anulación deja de esperar la cuenta;</li>
 * <li>enviar una comanda: falla en los dos órdenes, con un 201 sobre una cuenta pagada o un pago sobre una cuenta
 * reabierta;</li>
 * <li>entregar: no depende de ese bloqueo; falla si el pago bloquea ítems.</li>
 * </ul>
 * Sin el bloqueo solo en el pago, el auto-flush del UPDATE de la cuenta, que sale antes de leer los ítems, igual lo
 * deja esperando: anular un ítem pasa, y enviar una comanda falla solo con el envío primero, porque el pago valida
 * el estado sobre una lectura vieja.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PagoConcurrenciaTest {

    private static final String BLOQUEAR_CUENTA = "SELECT id FROM cuentas WHERE id = ? FOR UPDATE";
    private static final String BLOQUEAR_ITEM = "SELECT id FROM items_comanda WHERE id = ? FOR UPDATE";
    private static final String PAGO_65000 = "{\"medioPago\": \"QR\", \"monto\": 65000.00}";

    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;

    private CasoAnalisis caso;

    @BeforeEach
    void preparar() {
        caso = new CasoAnalisis(rest, jdbc);
    }

    @AfterEach
    void limpiar() {
        caso.limpiar();
    }

    @Test
    void pagar_dosPagosSimultaneosUnoGanaYOtroRecibe409RN26() throws Exception {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);
        String admin = caso.token("admin");

        ExecutorService hilos = Executors.newFixedThreadPool(2);
        ResponseEntity<String> primera;
        ResponseEntity<String> segunda;
        try (Connection bloqueo = bloquear(BLOQUEAR_CUENTA, datos.cuenta())) {
            Future<ResponseEntity<String>> uno = hilos.submit(() -> pagar(datos.cuenta(), admin));
            Future<ResponseEntity<String>> dos = hilos.submit(() -> pagar(datos.cuenta(), admin));
            assertThat(esperarSesionesBloqueadas(2)).isTrue();
            bloqueo.commit();
            primera = uno.get(10, TimeUnit.SECONDS);
            segunda = dos.get(10, TimeUnit.SECONDS);
        } finally {
            hilos.shutdownNow();
        }

        assertThat(List.of(primera.getStatusCode().value(), segunda.getStatusCode().value()))
                .containsExactlyInAnyOrder(201, 409);
        ResponseEntity<String> perdedora = primera.getStatusCode().value() == 409 ? primera : segunda;
        assertThat(JsonPath.<String>read(perdedora.getBody(), "$.codigo")).isEqualTo("RN-26");
        assertThat(JsonPath.<String>read(perdedora.getBody(), "$.mensaje"))
                .isEqualTo("La cuenta ya tiene un pago registrado.");
        assertThat(caso.pagos(datos.cuenta())).isEqualTo(1);
        assertThat(caso.estadoCuenta(datos.cuenta())).isEqualTo("PAGADA");
    }

    @ParameterizedTest(name = "pago primero: {0}")
    @ValueSource(booleans = {true, false})
    void pagar_simultaneoConAnularItem(boolean pagoPrimero) throws Exception {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);
        String admin = caso.token("admin");

        Resultados r = enOrden(datos.cuenta(), pagoPrimero, () -> pagar(datos.cuenta(), admin),
                () -> caso.post("/items/" + datos.cerveza() + "/anular", admin,
                        "{\"motivo\": \"plato devuelto\"}"));

        String cerveza = jdbc.queryForObject("SELECT estado FROM items_comanda WHERE id = ?", String.class,
                datos.cerveza());
        if (pagoPrimero) {
            assertThat(r.pago().getStatusCode().value()).isEqualTo(201);
            assertThat(r.otra().getStatusCode().value()).isEqualTo(409);
            assertThat(r.otra().getBody()).doesNotContain("\"codigo\"");
            assertThat(JsonPath.<String>read(r.otra().getBody(), "$.mensaje"))
                    .isEqualTo("No se puede anular un ítem de una cuenta pagada.");
            assertThat(cerveza).isEqualTo("ENTREGADO");
            assertThat(jdbc.queryForObject("SELECT monto FROM pagos WHERE cuenta_id = ?", BigDecimal.class,
                    datos.cuenta())).isEqualByComparingTo("65000");
        } else {
            assertThat(r.otra().getStatusCode().value()).isEqualTo(200);
            assertThat(r.pago().getStatusCode().value()).isEqualTo(409);
            assertThat(JsonPath.<String>read(r.pago().getBody(), "$.codigo")).isEqualTo("RN-26");
            assertThat(JsonPath.<String>read(r.pago().getBody(), "$.mensaje")).isEqualTo(
                    "El monto no coincide con el total actual de la cuenta. Revisá el total y volvé a confirmar.");
            assertThat(cerveza).isEqualTo("ANULADO");
            assertThat(caso.estadoCuenta(datos.cuenta())).isEqualTo("CUENTA_PEDIDA");
            assertThat(caso.pagos(datos.cuenta())).isZero();
        }
        assertPagoCoincideConItems(datos.cuenta());
    }

    @ParameterizedTest(name = "pago primero: {0}")
    @ValueSource(booleans = {true, false})
    void pagar_simultaneoConEnviarComanda(boolean pagoPrimero) throws Exception {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);
        String admin = caso.token("admin");
        String mozo = caso.token("mozo");
        Map<String, Object> comanda = Map.of("items", List.of(caso.linea("Gaseosa", 1, null)));

        Resultados r = enOrden(datos.cuenta(), pagoPrimero, () -> pagar(datos.cuenta(), admin),
                () -> caso.post("/cuentas/" + datos.cuenta() + "/comandas", mozo, comanda));

        int comandas = jdbc.queryForObject("SELECT count(*) FROM comandas WHERE cuenta_id = ?", Integer.class,
                datos.cuenta());
        if (pagoPrimero) {
            assertThat(r.pago().getStatusCode().value()).isEqualTo(201);
            assertThat(r.otra().getStatusCode().value()).isEqualTo(409);
            assertThat(JsonPath.<String>read(r.otra().getBody(), "$.codigo")).isEqualTo("RN-04");
            assertThat(caso.estadoCuenta(datos.cuenta())).isEqualTo("PAGADA");
            assertThat(comandas).isEqualTo(2);
        } else {
            assertThat(r.otra().getStatusCode().value()).isEqualTo(201);
            assertThat(r.pago().getStatusCode().value()).isEqualTo(409);
            assertThat(r.pago().getBody()).doesNotContain("\"codigo\"");
            assertThat(JsonPath.<String>read(r.pago().getBody(), "$.mensaje"))
                    .isEqualTo("Solo se puede registrar el pago de una cuenta pedida.");
            assertThat(caso.estadoCuenta(datos.cuenta())).isEqualTo("ABIERTA");
            assertThat(comandas).isEqualTo(3);
            assertThat(caso.pagos(datos.cuenta())).isZero();
        }
        assertPagoCoincideConItems(datos.cuenta());
    }

    @Test
    void pagar_noEsperaUnaEntregaEnCurso() throws Exception {
        Caso datos = caso.armar(EstadoItem.LISTO, true);
        String admin = caso.token("admin");
        String mozo = caso.token("mozo");
        String pago72000 = "{\"medioPago\": \"QR\", \"monto\": 72000.00}";

        ExecutorService hilos = Executors.newSingleThreadExecutor();
        ResponseEntity<String> entregada;
        try (Connection bloqueo = bloquear(BLOQUEAR_ITEM, datos.papas())) {
            Future<ResponseEntity<String>> entrega = hilos.submit(
                    () -> caso.post("/items/" + datos.papas() + "/entregar", mozo, null));
            assertThat(esperarSesionesBloqueadas(1)).isTrue();

            long inicio = System.nanoTime();
            ResponseEntity<String> pago = caso.post("/cuentas/" + datos.cuenta() + "/pago", admin, pago72000);
            long demora = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio);

            assertThat(demora).isLessThan(5_000);
            assertThat(entrega.isDone()).isFalse();
            assertThat(pago.getStatusCode().value()).isEqualTo(409);
            assertThat(JsonPath.<String>read(pago.getBody(), "$.codigo")).isEqualTo("RN-25");
            assertThat(JsonPath.<String>read(pago.getBody(), "$.mensaje"))
                    .isEqualTo("No se puede registrar el pago: queda 1 ítem sin entregar ni anular.");
            assertThat(caso.estadoCuenta(datos.cuenta())).isEqualTo("CUENTA_PEDIDA");
            assertThat(caso.pagos(datos.cuenta())).isZero();

            bloqueo.commit();
            entregada = entrega.get(10, TimeUnit.SECONDS);
        } finally {
            hilos.shutdownNow();
        }

        assertThat(entregada.getStatusCode().value()).isEqualTo(200);
        ResponseEntity<String> pago = caso.post("/cuentas/" + datos.cuenta() + "/pago", admin, pago72000);
        assertThat(pago.getStatusCode().value()).isEqualTo(201);
        assertPagoCoincideConItems(datos.cuenta());
    }

    /**
     * Con la cuenta bloqueada por JDBC, lanza una request, espera a que quede bloqueada, lanza la otra y espera las
     * dos. Postgres le da el lock de la fila al primero que espera, así que el orden es determinista.
     */
    private Resultados enOrden(Long cuenta, boolean pagoPrimero, Callable<ResponseEntity<String>> pago,
            Callable<ResponseEntity<String>> otra) throws Exception {
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try (Connection bloqueo = bloquear(BLOQUEAR_CUENTA, cuenta)) {
            Future<ResponseEntity<String>> primera = hilos.submit(pagoPrimero ? pago : otra);
            assertThat(esperarSesionesBloqueadas(1)).isTrue();
            Future<ResponseEntity<String>> segunda = hilos.submit(pagoPrimero ? otra : pago);
            assertThat(esperarSesionesBloqueadas(2)).isTrue();
            bloqueo.commit();
            ResponseEntity<String> deLaPrimera = primera.get(10, TimeUnit.SECONDS);
            ResponseEntity<String> deLaSegunda = segunda.get(10, TimeUnit.SECONDS);
            return pagoPrimero ? new Resultados(deLaPrimera, deLaSegunda) : new Resultados(deLaSegunda, deLaPrimera);
        } finally {
            hilos.shutdownNow();
        }
    }

    /** Si la cuenta quedó pagada, el monto del pago es la suma de sus ítems no anulados. */
    private void assertPagoCoincideConItems(Long cuenta) {
        if (!"PAGADA".equals(caso.estadoCuenta(cuenta))) {
            return;
        }
        BigDecimal suma = jdbc.queryForObject("SELECT coalesce(sum(i.cantidad * i.precio_unitario), 0) "
                + "FROM items_comanda i JOIN comandas c ON c.id = i.comanda_id "
                + "WHERE c.cuenta_id = ? AND i.estado <> 'ANULADO'", BigDecimal.class, cuenta);
        BigDecimal monto = jdbc.queryForObject("SELECT monto FROM pagos WHERE cuenta_id = ?", BigDecimal.class,
                cuenta);
        assertThat(monto).isEqualByComparingTo(suma);
    }

    private ResponseEntity<String> pagar(Long cuenta, String token) {
        return caso.post("/cuentas/" + cuenta + "/pago", token, PAGO_65000);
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

    private record Resultados(ResponseEntity<String> pago, ResponseEntity<String> otra) {}
}
