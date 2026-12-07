package com.platoya.pagos;

import static com.platoya.pagos.CasoAnalisis.monto;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ConsumoCuentaTest {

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
    void consumo_casoAnalisisMuestraMermaYTotal65000() {
        Caso datos = caso.armar(EstadoItem.ANULADO, false);

        ResponseEntity<String> respuesta = consumo(datos.cuenta(), "mozo");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        String json = respuesta.getBody();
        assertThat(JsonPath.<Number>read(json, "$.cuentaId").longValue()).isEqualTo(datos.cuenta());
        assertThat(JsonPath.<Number>read(json, "$.mesaId").longValue()).isEqualTo(datos.mesa());
        assertThat(JsonPath.<Integer>read(json, "$.mesaNumero")).isEqualTo(7);
        assertThat(JsonPath.<String>read(json, "$.estado")).isEqualTo("ABIERTA");
        assertThat(JsonPath.<String>read(json, "$.fechaApertura")).isNotNull();
        assertThat(JsonPath.<List<Number>>read(json, "$.lineas[*].itemId")).extracting(Number::longValue)
                .containsExactlyElementsOf(datos.items());
        assertThat(JsonPath.<List<String>>read(json, "$.lineas[*].nombreProducto")).containsExactly(
                "Cerveza (pinta)", "Gaseosa", "Hamburguesa completa", "Hamburguesa completa", "Cerveza (pinta)",
                "Porción de papas");
        assertThat(JsonPath.<List<Integer>>read(json, "$.lineas[*].numeroComanda")).containsExactly(1, 1, 1, 1, 2, 2);
        assertThat(JsonPath.<List<Integer>>read(json, "$.lineas[*].cantidad")).containsExactly(2, 1, 2, 1, 1, 1);
        assertThat(JsonPath.<String>read(json, "$.lineas[3].observacion")).isEqualTo("sin cebolla");
        assertThat(JsonPath.<List<String>>read(json, "$.lineas[*].estado")).containsExactly(
                "ENTREGADO", "ENTREGADO", "ENTREGADO", "ENTREGADO", "ENTREGADO", "ANULADO");
        assertThat(JsonPath.<List<Boolean>>read(json, "$.lineas[*].merma"))
                .containsExactly(false, false, false, false, false, true);
        String[] subtotales = {"13000", "3500", "28000", "14000", "6500", "0"};
        for (int i = 0; i < subtotales.length; i++) {
            assertThat(monto(json, "$.lineas[" + i + "].subtotal")).isEqualByComparingTo(subtotales[i]);
        }
        assertThat(monto(json, "$.lineas[5].precioUnitario")).isEqualByComparingTo("7000");
        assertThat(monto(json, "$.total")).isEqualByComparingTo(new BigDecimal("65000"));
        assertThat(json).contains("\"total\":65000.00").contains("\"subtotal\":0.00")
                .contains("\"precioUnitario\":7000.00");
        assertThat(JsonPath.<Integer>read(json, "$.itemsPendientes")).isZero();
        assertThat(JsonPath.<Object>read(json, "$.pago")).isNull();
    }

    @Test
    void consumo_usaPrecioHistorico() {
        Caso datos = caso.armar(EstadoItem.ENTREGADO, false);
        jdbc.update("UPDATE productos SET precio = 9000 WHERE nombre = 'Porción de papas'");

        ResponseEntity<String> respuesta = consumo(datos.cuenta(), "admin");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(monto(respuesta.getBody(), "$.lineas[5].precioUnitario")).isEqualByComparingTo("7000");
        assertThat(monto(respuesta.getBody(), "$.lineas[5].subtotal")).isEqualByComparingTo("7000");
        assertThat(monto(respuesta.getBody(), "$.total")).isEqualByComparingTo("72000");
    }

    @Test
    void consumo_informaItemsPendientes() {
        Caso datos = caso.armar(EstadoItem.LISTO, false);
        caso.llevarA(datos.hamburguesas(), EstadoItem.EN_PREPARACION);

        ResponseEntity<String> respuesta = consumo(datos.cuenta(), "mozo");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<Integer>read(respuesta.getBody(), "$.itemsPendientes")).isEqualTo(2);
        assertThat(monto(respuesta.getBody(), "$.total")).isEqualByComparingTo("72000");
    }

    @Test
    void consumo_cuentaPagadaMuestraElPago() {
        Caso datos = caso.armar(EstadoItem.ANULADO, true);
        assertThat(caso.post("/cuentas/" + datos.cuenta() + "/pago", caso.token("admin"),
                "{\"medioPago\": \"QR\", \"monto\": 65000.00}").getStatusCode().value()).isEqualTo(201);

        ResponseEntity<String> respuesta = consumo(datos.cuenta(), "mozo");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        String json = respuesta.getBody();
        assertThat(JsonPath.<String>read(json, "$.estado")).isEqualTo("PAGADA");
        assertThat(OffsetDateTime.parse(JsonPath.read(json, "$.fechaCierre")))
                .isAtSameInstantAs(OffsetDateTime.parse(JsonPath.read(json, "$.pago.fechaPago")));
        assertThat(monto(json, "$.pago.monto")).isEqualByComparingTo("65000");
        assertThat(json).contains("\"monto\":65000.00");
        assertThat(JsonPath.<String>read(json, "$.pago.medioPago")).isEqualTo("QR");
        assertThat(JsonPath.<String>read(json, "$.pago.registradoPorNombre")).isEqualTo("Ana Administración");
    }

    @Test
    void consumo_cuentaSinComandasYAnuladaSeConsulta() {
        Long cuenta = caso.abrirCuenta(3);

        ResponseEntity<String> abierta = consumo(cuenta, "mozo");

        assertThat(abierta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(abierta.getBody(), "$.estado")).isEqualTo("ABIERTA");
        assertThat(JsonPath.<List<?>>read(abierta.getBody(), "$.lineas")).isEmpty();
        assertThat(abierta.getBody()).contains("\"total\":0.00");
        assertThat(JsonPath.<Integer>read(abierta.getBody(), "$.itemsPendientes")).isZero();
        assertThat(JsonPath.<Object>read(abierta.getBody(), "$.fechaCierre")).isNull();

        assertThat(caso.post("/cuentas/" + cuenta + "/anular", caso.token("admin"),
                Map.of("motivo", "Apertura por error")).getStatusCode().value()).isEqualTo(200);
        ResponseEntity<String> anulada = consumo(cuenta, "admin");

        assertThat(anulada.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(anulada.getBody(), "$.estado")).isEqualTo("ANULADA");
        assertThat(JsonPath.<String>read(anulada.getBody(), "$.fechaCierre")).isNotNull();
        assertThat(JsonPath.<Object>read(anulada.getBody(), "$.pago")).isNull();
    }

    @Test
    void consumo_cuentaInexistenteDevuelve404() {
        ResponseEntity<String> respuesta = consumo(999999L, "mozo");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(404);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje")).isEqualTo("La cuenta no existe.");
    }

    static Stream<Arguments> consultantes() {
        return Stream.of(
                Arguments.of("mozo", true, 200),
                Arguments.of("admin", true, 200),
                Arguments.of("cocina", true, 403),
                Arguments.of("barra", true, 403),
                Arguments.of("cocina", false, 403),
                Arguments.of(null, true, 401));
    }

    @ParameterizedTest(name = "{0} sobre cuenta existente {1}: {2}")
    @MethodSource("consultantes")
    void seguridad_soloMozoYAdminConsultan(String usuario, boolean cuentaExistente, int esperado) {
        Long cuenta = cuentaExistente ? caso.abrirCuenta(7) : 999999L;

        ResponseEntity<String> respuesta = caso.get("/cuentas/" + cuenta + "/consumo",
                usuario == null ? null : caso.token(usuario));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(esperado);
    }

    private ResponseEntity<String> consumo(Long cuenta, String usuario) {
        return caso.get("/cuentas/" + cuenta + "/consumo", caso.token(usuario));
    }
}
