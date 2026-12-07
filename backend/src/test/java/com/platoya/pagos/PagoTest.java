package com.platoya.pagos;

import static com.platoya.pagos.CasoAnalisis.monto;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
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
import com.platoya.common.error.GlobalExceptionHandler;
import com.platoya.pagos.CasoAnalisis.Caso;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PagoTest {

    private static final String PAGO_QR = "{\"medioPago\": \"QR\", \"monto\": 65000.00}";
    private static final String MONTO_DISTINTO =
            "El monto no coincide con el total actual de la cuenta. Revisá el total y volvé a confirmar.";

    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;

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
    void registrar_casoAnalisisConQrPagaYMesaSigueOcupada() {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);

        ResponseEntity<String> respuesta = pagar(datos.cuenta(), "admin", PAGO_QR);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(201);
        String json = respuesta.getBody();
        assertThat(JsonPath.<String>read(json, "$.estado")).isEqualTo("PAGADA");
        assertThat(JsonPath.<List<?>>read(json, "$.lineas")).hasSize(6);
        assertThat(monto(json, "$.total")).isEqualByComparingTo("65000");
        assertThat(monto(json, "$.pago.monto")).isEqualByComparingTo("65000");
        assertThat(json).contains("\"total\":65000.00").contains("\"monto\":65000.00");
        assertThat(JsonPath.<String>read(json, "$.pago.medioPago")).isEqualTo("QR");
        assertThat(JsonPath.<String>read(json, "$.pago.registradoPorNombre")).isEqualTo("Ana Administración");
        assertThat(OffsetDateTime.parse(JsonPath.read(json, "$.fechaCierre")))
                .isAtSameInstantAs(OffsetDateTime.parse(JsonPath.read(json, "$.pago.fechaPago")));

        Map<String, Object> pago = jdbc.queryForMap(
                "SELECT registrado_por_id, monto, medio_pago, fecha_pago FROM pagos WHERE cuenta_id = ?",
                datos.cuenta());
        assertThat(pago.get("registrado_por_id")).isEqualTo(caso.idUsuario("admin"));
        assertThat((BigDecimal) pago.get("monto")).isEqualByComparingTo("65000");
        assertThat(pago.get("medio_pago")).isEqualTo("QR");
        assertThat(caso.pagos(datos.cuenta())).isEqualTo(1);
        Map<String, Object> cuenta = jdbc.queryForMap(
                "SELECT estado, fecha_cierre FROM cuentas WHERE id = ?", datos.cuenta());
        assertThat(cuenta.get("estado")).isEqualTo("PAGADA");
        assertThat(((Timestamp) cuenta.get("fecha_cierre")).toInstant())
                .isEqualTo(((Timestamp) pago.get("fecha_pago")).toInstant());
        assertThat(jdbc.queryForObject("SELECT estado FROM mesas WHERE id = ?", String.class, datos.mesa()))
                .isEqualTo("OCUPADA");
    }

    @ParameterizedTest(name = "monto {0}")
    @ValueSource(strings = {"65000", "65000.0", "\"65000\""})
    void registrar_montoSeComparaPorValor(String monto) {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);

        ResponseEntity<String> respuesta = pagar(datos.cuenta(), "admin",
                "{\"medioPago\": \"EFECTIVO\", \"monto\": " + monto + "}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(201);
        BigDecimal guardado = jdbc.queryForObject("SELECT monto FROM pagos WHERE cuenta_id = ?", BigDecimal.class,
                datos.cuenta());
        assertThat(guardado).isEqualByComparingTo("65000");
        assertThat(guardado.scale()).isEqualTo(2);
        assertThat(respuesta.getBody()).contains("\"monto\":65000.00");
    }

    @Test
    void registrar_despuesDelPagoComandaDevuelveRN04YMesaSeLibera() {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);
        assertThat(pagar(datos.cuenta(), "admin", PAGO_QR).getStatusCode().value()).isEqualTo(201);

        ResponseEntity<String> comanda = caso.post("/cuentas/" + datos.cuenta() + "/comandas", caso.token("mozo"),
                Map.of("items", List.of(caso.linea("Gaseosa", 1, null))));

        assertThat(comanda.getStatusCode().value()).isEqualTo(409);
        assertThat(JsonPath.<String>read(comanda.getBody(), "$.codigo")).isEqualTo("RN-04");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM comandas WHERE cuenta_id = ?", Integer.class,
                datos.cuenta())).isEqualTo(2);

        ResponseEntity<String> liberar = caso.post("/mesas/" + datos.mesa() + "/liberar", caso.token("mozo"), null);

        assertThat(liberar.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(liberar.getBody(), "$.estado")).isEqualTo("LIBRE");
    }

    @Test
    void registrar_montoDistintoDevuelve409RN26() {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);

        ResponseEntity<String> respuesta = pagar(datos.cuenta(), "admin",
                "{\"medioPago\": \"QR\", \"monto\": 72000.00}");

        assert409(respuesta, "RN-26", MONTO_DISTINTO);
        assertSinPago(datos.cuenta(), "CUENTA_PEDIDA");
    }

    @ParameterizedTest
    @EnumSource(value = EstadoItem.class, names = {"PENDIENTE", "EN_PREPARACION", "LISTO"})
    void registrar_itemSinEntregarNiAnularDevuelve409RN25(EstadoItem estado) {
        Caso datos = caso.armar(estado, true);

        ResponseEntity<String> respuesta = pagar(datos.cuenta(), "admin",
                "{\"medioPago\": \"QR\", \"monto\": 72000.00}");

        assert409(respuesta, "RN-25", "No se puede registrar el pago: queda 1 ítem sin entregar ni anular.");
        assertSinPago(datos.cuenta(), "CUENTA_PEDIDA");
    }

    @Test
    void registrar_variosPendientesUsaPlural() {
        Caso datos = caso.armar(EstadoItem.LISTO, true);
        caso.llevarA(datos.hamburguesas(), EstadoItem.EN_PREPARACION);

        ResponseEntity<String> respuesta = pagar(datos.cuenta(), "admin",
                "{\"medioPago\": \"QR\", \"monto\": 72000.00}");

        assert409(respuesta, "RN-25", "No se puede registrar el pago: quedan 2 ítems sin entregar ni anular.");
        assertSinPago(datos.cuenta(), "CUENTA_PEDIDA");
    }

    @Test
    void registrar_cuentaAbiertaDevuelve409SinCodigo() {
        Caso datos = caso.armar(EstadoItem.ANULADO, false);

        ResponseEntity<String> respuesta = pagar(datos.cuenta(), "admin", PAGO_QR);

        assert409(respuesta, null, "Solo se puede registrar el pago de una cuenta pedida.");
        assertSinPago(datos.cuenta(), "ABIERTA");
    }

    @Test
    void registrar_segundoPagoDevuelve409RN26() {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);
        assertThat(pagar(datos.cuenta(), "admin", PAGO_QR).getStatusCode().value()).isEqualTo(201);

        ResponseEntity<String> respuesta = pagar(datos.cuenta(), "admin",
                "{\"medioPago\": \"EFECTIVO\", \"monto\": 65000.00}");

        assert409(respuesta, "RN-26", "La cuenta ya tiene un pago registrado.");
        assertThat(caso.pagos(datos.cuenta())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT medio_pago FROM pagos WHERE cuenta_id = ?", String.class,
                datos.cuenta())).isEqualTo("QR");
    }

    @Test
    void registrar_violacionDeUqPagosCuentaDevuelve409RN26() {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);
        jdbc.update("INSERT INTO pagos (cuenta_id, registrado_por_id, monto, medio_pago, fecha_pago) "
                + "VALUES (?, ?, 65000, 'EFECTIVO', ?)", datos.cuenta(), caso.idUsuario("admin"),
                OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS));

        ResponseEntity<String> respuesta = pagar(datos.cuenta(), "admin", PAGO_QR);

        assert409(respuesta, "RN-26", "La cuenta ya tiene un pago registrado.");
        assertThat(caso.estadoCuenta(datos.cuenta())).isEqualTo("CUENTA_PEDIDA");
        assertThat(caso.pagos(datos.cuenta())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT medio_pago FROM pagos WHERE cuenta_id = ?", String.class,
                datos.cuenta())).isEqualTo("EFECTIVO");
    }

    @Test
    void registrar_cuentaAnuladaDevuelve409SinCodigo() {
        Long cuenta = caso.abrirCuenta(3);
        assertThat(caso.post("/cuentas/" + cuenta + "/anular", caso.token("admin"),
                Map.of("motivo", "Apertura por error")).getStatusCode().value()).isEqualTo(200);

        ResponseEntity<String> respuesta = pagar(cuenta, "admin", "{\"medioPago\": \"QR\", \"monto\": 0.00}");

        assert409(respuesta, null, "No se puede pagar una cuenta anulada.");
        assertSinPago(cuenta, "ANULADA");
    }

    @Test
    void registrar_todosLosItemsAnuladosDevuelve409YLaCuentaSeAnula() {
        Long cuenta = caso.abrirCuenta(7);
        List<Long> items = caso.enviarComanda(cuenta, List.of(caso.linea("Gaseosa", 1, null),
                caso.linea("Porción de papas", 1, null)));
        for (Long item : items) {
            assertThat(caso.post("/items/" + item + "/anular", caso.token("mozo"), "{}").getStatusCode().value())
                    .isEqualTo(200);
        }
        caso.pedir(cuenta);

        ResponseEntity<String> respuesta = pagar(cuenta, "admin", "{\"medioPago\": \"QR\", \"monto\": 0.00}");

        assert409(respuesta, null, "La cuenta no tiene consumos para cobrar. Si corresponde, anulala.");
        assertSinPago(cuenta, "CUENTA_PEDIDA");

        ResponseEntity<String> anulacion = caso.post("/cuentas/" + cuenta + "/anular", caso.token("admin"),
                Map.of("motivo", "cliente se retiró"));

        assertThat(anulacion.getStatusCode().value()).isEqualTo(200);
        assertSinPago(cuenta, "ANULADA");
    }

    static Stream<Arguments> bodiesInvalidos() {
        String obligatorioMedio = "El medio de pago es obligatorio.";
        String formato = "El valor no tiene el formato esperado.";
        String digitos = "El monto puede tener hasta 10 enteros y 2 decimales.";
        return Stream.of(
                Arguments.of("{\"monto\": 65000.00}", Map.of("medioPago", obligatorioMedio)),
                Arguments.of("{\"medioPago\": \"CHEQUE\", \"monto\": 65000}", Map.of("medioPago", formato)),
                Arguments.of("{\"medioPago\": \"qr\", \"monto\": 65000}", Map.of("medioPago", formato)),
                Arguments.of("{\"medioPago\": \"QR\"}", Map.of("monto", "El monto es obligatorio.")),
                Arguments.of("{\"medioPago\": \"QR\", \"monto\": -1}", Map.of("monto", "El monto no puede ser negativo.")),
                Arguments.of("{\"medioPago\": \"QR\", \"monto\": 65000.001}", Map.of("monto", digitos)),
                Arguments.of("{\"medioPago\": \"QR\", \"monto\": 12345678901}", Map.of("monto", digitos)),
                Arguments.of("{\"medioPago\": \"QR\", \"monto\": \"abc\"}", Map.of("monto", formato)),
                Arguments.of("{}", Map.of("medioPago", obligatorioMedio, "monto", "El monto es obligatorio.")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("bodiesInvalidos")
    void registrar_bodyInvalidoDevuelve400(String body, Map<String, String> detalles) {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);

        ResponseEntity<String> respuesta = pagar(datos.cuenta(), "admin", body);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(400);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje")).isEqualTo("Los datos enviados no son válidos.");
        assertThat(JsonPath.<Map<String, String>>read(respuesta.getBody(), "$.detalles")).isEqualTo(detalles);
        assertSinPago(datos.cuenta(), "CUENTA_PEDIDA");
    }

    @Test
    void registrar_sinBodyDevuelve400() {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);

        ResponseEntity<String> respuesta = pagar(datos.cuenta(), "admin", null);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(400);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje"))
                .isEqualTo("El cuerpo de la solicitud no es válido.");
        assertSinPago(datos.cuenta(), "CUENTA_PEDIDA");
    }

    @Test
    void registrar_cuentaInexistenteDevuelve404() {
        ResponseEntity<String> respuesta = pagar(999999L, "admin", PAGO_QR);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(404);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje")).isEqualTo("La cuenta no existe.");
    }

    static Stream<Arguments> registradores() {
        return Stream.of(
                Arguments.of("mozo", true, 403),
                Arguments.of("cocina", true, 403),
                Arguments.of("barra", true, 403),
                Arguments.of("cocina", false, 403),
                Arguments.of(null, true, 401));
    }

    @ParameterizedTest(name = "{0} sobre cuenta existente {1}: {2}")
    @MethodSource("registradores")
    void seguridad_soloAdminRegistraPagos(String usuario, boolean cuentaExistente, int esperado) {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);
        Long cuenta = cuentaExistente ? datos.cuenta() : 999999L;

        ResponseEntity<String> respuesta = caso.post("/cuentas/" + cuenta + "/pago",
                usuario == null ? null : caso.token(usuario), PAGO_QR);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(esperado);
        if (esperado == 403) {
            assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje"))
                    .isEqualTo(GlobalExceptionHandler.MENSAJE_SIN_PERMISO);
        }
        assertSinPago(datos.cuenta(), "CUENTA_PEDIDA");
    }

    private ResponseEntity<String> pagar(Long cuenta, String usuario, String body) {
        return caso.post("/cuentas/" + cuenta + "/pago", caso.token(usuario), body);
    }

    private void assert409(ResponseEntity<String> respuesta, String codigo, String mensaje) {
        assertThat(respuesta.getStatusCode().value()).isEqualTo(409);
        if (codigo == null) {
            assertThat(respuesta.getBody()).doesNotContain("\"codigo\"");
        } else {
            assertThat(JsonPath.<String>read(respuesta.getBody(), "$.codigo")).isEqualTo(codigo);
        }
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje")).isEqualTo(mensaje);
    }

    private void assertSinPago(Long cuenta, String estado) {
        assertThat(caso.pagos(cuenta)).isZero();
        assertThat(caso.estadoCuenta(cuenta)).isEqualTo(estado);
    }
}
