package com.platoya.seguimiento;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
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
import com.platoya.comandas.EstadoItem;
import com.platoya.common.error.GlobalExceptionHandler;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AnulacionTest {

    private static final String COCINA = "(SELECT id FROM usuarios WHERE nombre_usuario = 'cocina')";
    private static final String MOZO = "(SELECT id FROM usuarios WHERE nombre_usuario = 'mozo')";

    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;

    private final OffsetDateTime base = OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS).minusMinutes(10);

    @AfterEach
    void limpiar() {
        jdbc.update("DELETE FROM items_comanda");
        jdbc.update("DELETE FROM comandas");
        jdbc.update("DELETE FROM cuentas");
        jdbc.update("DELETE FROM usuarios WHERE nombre_usuario = 'mozo2'");
        jdbc.update("UPDATE mesas SET estado = 'LIBRE', fecha_baja = NULL WHERE numero BETWEEN 1 AND 8");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"motivo\": null}"})
    void anular_mozoPendienteSinMotivoSinMerma(String body) {
        Datos datos = crearCuentaConPapas();

        ResponseEntity<String> respuesta = anular(datos.item(), token("mozo"), body);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.estado")).isEqualTo("ANULADO");
        assertThat(JsonPath.<Boolean>read(respuesta.getBody(), "$.merma")).isFalse();
        assertThat(JsonPath.<Object>read(respuesta.getBody(), "$.motivoAnulacion")).isNull();
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.anuladoPorNombre")).isEqualTo("Martín Mozo");
        Map<String, Object> fila = fila(datos.item());
        assertThat(fila.get("estado")).isEqualTo("ANULADO");
        assertThat(fila.get("fecha_anulacion")).isNotNull();
        assertThat(fila.get("anulado_por_id")).isEqualTo(idUsuario("mozo"));
        assertThat(fila.get("motivo_anulacion")).isNull();
        assertThat(fila.get("merma")).isEqualTo(false);
    }

    @Test
    void anular_sinBodyDevuelve400() {
        Datos datos = crearCuentaConPapas();
        Map<String, Object> antes = fila(datos.item());

        ResponseEntity<String> respuesta = anular(datos.item(), token("mozo"), null);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(400);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje"))
                .isEqualTo("El cuerpo de la solicitud no es válido.");
        assertThat(fila(datos.item())).isEqualTo(antes);
    }

    @Test
    void anular_mozoEnPreparacionConMotivoRegistraMerma() {
        Datos datos = crearCuentaConPapas();
        llevarA(datos.item(), EstadoItem.EN_PREPARACION);

        ResponseEntity<String> respuesta = anular(datos.item(), token("mozo"), "{\"motivo\": \"cliente desiste\"}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.estado")).isEqualTo("ANULADO");
        assertThat(JsonPath.<Boolean>read(respuesta.getBody(), "$.merma")).isTrue();
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.motivoAnulacion")).isEqualTo("cliente desiste");
        Map<String, Object> fila = fila(datos.item());
        assertThat(instante(fila.get("fecha_preparacion"))).isAtSameInstantAs(base.plusMinutes(1));
        assertThat(fila.get("motivo_anulacion")).isEqualTo("cliente desiste");
        assertThat(fila.get("merma")).isEqualTo(true);
    }

    @ParameterizedTest
    @EnumSource(value = EstadoItem.class, names = {"EN_PREPARACION", "LISTO"})
    void anular_adminComenzadoConMotivoRegistraMermaYConservaFechas(EstadoItem estado) {
        Datos datos = crearCuentaConPapas();
        llevarA(datos.item(), estado);
        Map<String, Object> antes = fila(datos.item());

        ResponseEntity<String> respuesta = anular(datos.item(), token("admin"), "{\"motivo\": \"plato devuelto\"}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.estado")).isEqualTo("ANULADO");
        assertThat(JsonPath.<Boolean>read(respuesta.getBody(), "$.merma")).isTrue();
        Map<String, Object> fila = fila(datos.item());
        assertThat(fila.get("fecha_preparacion")).isEqualTo(antes.get("fecha_preparacion"));
        assertThat(fila.get("fecha_listo")).isEqualTo(antes.get("fecha_listo"));
        assertThat(fila.get("fecha_entrega")).isEqualTo(antes.get("fecha_entrega"));
        assertThat(fila.get("anulado_por_id")).isEqualTo(idUsuario("admin"));
        assertThat(fila.get("motivo_anulacion")).isEqualTo("plato devuelto");
        assertThat(fila.get("merma")).isEqualTo(true);
    }

    @Test
    void anular_adminPendienteSinMotivoSinMerma() {
        Datos datos = crearCuentaConPapas();

        ResponseEntity<String> respuesta = anular(datos.item(), token("admin"), "{}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.estado")).isEqualTo("ANULADO");
        assertThat(JsonPath.<Boolean>read(respuesta.getBody(), "$.merma")).isFalse();
        assertThat(fila(datos.item()).get("anulado_por_id")).isEqualTo(idUsuario("admin"));
    }

    @Test
    void anular_motivoEnBlancoEnPendienteSeGuardaNull() {
        Datos datos = crearCuentaConPapas();

        ResponseEntity<String> respuesta = anular(datos.item(), token("mozo"), "{\"motivo\": \"   \"}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<Object>read(respuesta.getBody(), "$.motivoAnulacion")).isNull();
        assertThat(fila(datos.item()).get("motivo_anulacion")).isNull();
    }

    @Test
    void anular_cuentaPedidaPermiteAnular() {
        Datos datos = crearCuentaConPapas();
        assertThat(post("/cuentas/" + datos.cuenta() + "/pedir", token("mozo"), Map.of()).getStatusCode().value())
                .isEqualTo(200);
        llevarA(datos.item(), EstadoItem.EN_PREPARACION);

        ResponseEntity<String> respuesta = anular(datos.item(), token("mozo"), "{\"motivo\": \"cliente desiste\"}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.estado")).isEqualTo("ANULADO");
        assertThat(JsonPath.<Boolean>read(respuesta.getBody(), "$.merma")).isTrue();
    }

    @Test
    void anular_cualquierMozoPuedeAnular() {
        crearMozo("Mozo Dos", "mozo2");
        Datos datos = crearCuentaConPapas();

        ResponseEntity<String> respuesta = anular(datos.item(), token("mozo2"), "{}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.anuladoPorNombre")).isEqualTo("Mozo Dos");
        assertThat(fila(datos.item()).get("anulado_por_id")).isEqualTo(idUsuario("mozo2"));
    }

    static Stream<Arguments> sinMotivoConPreparacionComenzada() {
        return Stream.of(
                Arguments.of(EstadoItem.EN_PREPARACION, "mozo", "{}"),
                Arguments.of(EstadoItem.EN_PREPARACION, "mozo", "{\"motivo\": \"   \"}"),
                Arguments.of(EstadoItem.LISTO, "admin", "{}"));
    }

    @ParameterizedTest
    @MethodSource("sinMotivoConPreparacionComenzada")
    void anular_sinMotivoConPreparacionComenzadaDevuelve409RN17(EstadoItem estado, String usuario, String body) {
        Datos datos = crearCuentaConPapas();
        llevarA(datos.item(), estado);
        Map<String, Object> antes = fila(datos.item());

        ResponseEntity<String> respuesta = anular(datos.item(), token(usuario), body);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(409);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.codigo")).isEqualTo("RN-17");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje"))
                .isEqualTo("El motivo es obligatorio porque la preparación ya comenzó.");
        assertThat(fila(datos.item())).isEqualTo(antes);
    }

    @Test
    void anular_motivoDe256CaracteresDevuelve400() {
        Datos datos = crearCuentaConPapas();
        llevarA(datos.item(), EstadoItem.EN_PREPARACION);
        Map<String, Object> antes = fila(datos.item());

        ResponseEntity<String> respuesta = anular(datos.item(), token("mozo"),
                "{\"motivo\": \"" + "x".repeat(256) + "\"}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(400);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.detalles.motivo"))
                .isEqualTo("El motivo puede tener como máximo 255 caracteres.");
        assertThat(fila(datos.item())).isEqualTo(antes);
    }

    @Test
    void anular_mozoListoDevuelve403() {
        Datos datos = crearCuentaConPapas();
        llevarA(datos.item(), EstadoItem.LISTO);
        Map<String, Object> antes = fila(datos.item());

        ResponseEntity<String> respuesta = anular(datos.item(), token("mozo"), "{\"motivo\": \"cliente desiste\"}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(403);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje"))
                .isEqualTo(GlobalExceptionHandler.MENSAJE_SIN_PERMISO);
        assertThat(fila(datos.item())).isEqualTo(antes);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "admin | {\"motivo\": \"Reclamo del cliente\"}",
            "admin | {}",
            "mozo  | {}"})
    void anular_entregadoDevuelve409RN20(String usuario, String body) {
        Datos datos = crearCuentaConPapas();
        llevarA(datos.item(), EstadoItem.ENTREGADO);
        Map<String, Object> antes = fila(datos.item());

        ResponseEntity<String> respuesta = anular(datos.item(), token(usuario), body);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(409);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.codigo")).isEqualTo("RN-20");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje"))
                .isEqualTo("Un ítem entregado no se puede anular.");
        assertThat(fila(datos.item())).isEqualTo(antes);
        assertThat(antes.get("estado")).isEqualTo("ENTREGADO");
        assertThat(antes.get("merma")).isEqualTo(false);
    }

    @Test
    void anular_itemAnuladoDevuelve409SinCodigo() {
        Datos datos = crearCuentaConPapas();
        assertThat(anular(datos.item(), token("mozo"), "{\"motivo\": \"cliente desiste\"}").getStatusCode().value())
                .isEqualTo(200);
        Map<String, Object> antes = fila(datos.item());

        ResponseEntity<String> respuesta = anular(datos.item(), token("admin"), "{\"motivo\": \"otra vez\"}");

        assert409SinCodigo(respuesta, "El ítem ya está anulado.");
        assertThat(fila(datos.item())).isEqualTo(antes);
        assertThat(antes.get("anulado_por_id")).isEqualTo(idUsuario("mozo"));
        assertThat(antes.get("motivo_anulacion")).isEqualTo("cliente desiste");
    }

    @Test
    void anular_cuentaPagadaDevuelve409SinCodigo() {
        Datos datos = crearCuentaConPapas();
        llevarA(datos.item(), EstadoItem.ENTREGADO);
        jdbc.update("UPDATE cuentas SET estado = 'PAGADA', fecha_cierre = ? WHERE id = ?",
                OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS), datos.cuenta());
        Map<String, Object> antes = fila(datos.item());

        ResponseEntity<String> respuesta = anular(datos.item(), token("admin"), "{\"motivo\": \"plato devuelto\"}");

        assert409SinCodigo(respuesta, "No se puede anular un ítem de una cuenta pagada.");
        assertThat(fila(datos.item())).isEqualTo(antes);
        assertThat(antes.get("estado")).isEqualTo("ENTREGADO");
    }

    @Test
    void anular_itemInexistenteDevuelve404() {
        ResponseEntity<String> respuesta = anular(999999L, token("mozo"), "{}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(404);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje")).isEqualTo("El ítem no existe.");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "SIN_TOKEN", value = {
            "cocina, true, 403",
            "barra, true, 403",
            "cocina, false, 403",
            "SIN_TOKEN, true, 401"})
    void seguridad_soloMozoYAdminAnulan(String usuario, boolean itemExistente, int esperado) {
        Datos datos = crearCuentaConPapas();
        Map<String, Object> antes = fila(datos.item());
        Long item = itemExistente ? datos.item() : 999999L;

        ResponseEntity<String> respuesta = anular(item, usuario == null ? null : token(usuario), "{}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(esperado);
        assertThat(fila(datos.item())).isEqualTo(antes);
    }

    @Test
    void anular_conservaLosResponsablesPrevios() {
        Datos datos = crearCuentaConPapas();
        assertThat(exchange("/preparacion/items/" + datos.item() + "/estado", HttpMethod.PATCH, token("cocina"),
                Map.of("estado", "EN_PREPARACION")).getStatusCode().value()).isEqualTo(200);

        ResponseEntity<String> respuesta = anular(datos.item(), token("mozo"),
                "{\"motivo\": \"El cliente cambió el pedido\"}");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.estado")).isEqualTo("ANULADO");
        assertThat(JsonPath.<Boolean>read(respuesta.getBody(), "$.merma")).isTrue();
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.preparadoPorNombre")).isEqualTo("Carla Cocina");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.anuladoPorNombre")).isEqualTo("Martín Mozo");
        assertThat(fila(datos.item()).get("preparado_por_id")).isEqualTo(idUsuario("cocina"));
    }

    @Test
    void listar_muestraTrazabilidadDeLaAnulacion() {
        Datos datos = crearCuentaConPapas();
        llevarA(datos.item(), EstadoItem.EN_PREPARACION);
        assertThat(anular(datos.item(), token("mozo"), "{\"motivo\": \"cliente desiste\"}").getStatusCode().value())
                .isEqualTo(200);

        ResponseEntity<String> respuesta = get("/cuentas/" + datos.cuenta() + "/items", token("admin"));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[0].estado")).isEqualTo("ANULADO");
        assertThat(OffsetDateTime.parse(JsonPath.read(respuesta.getBody(), "$[0].fechaAnulacion")))
                .isAtSameInstantAs(instante(fila(datos.item()).get("fecha_anulacion")));
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[0].anuladoPorNombre")).isEqualTo("Martín Mozo");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[0].motivoAnulacion")).isEqualTo("cliente desiste");
        assertThat(JsonPath.<Boolean>read(respuesta.getBody(), "$[0].merma")).isTrue();
    }

    private void llevarA(Long item, EstadoItem estado) {
        OffsetDateTime preparacion = base.plusMinutes(1);
        OffsetDateTime listo = base.plusMinutes(2);
        OffsetDateTime entrega = base.plusMinutes(3);
        switch (estado) {
            case EN_PREPARACION -> jdbc.update("UPDATE items_comanda SET estado = 'EN_PREPARACION', "
                    + "fecha_preparacion = ?, preparado_por_id = " + COCINA + " WHERE id = ?", preparacion, item);
            case LISTO -> jdbc.update("UPDATE items_comanda SET estado = 'LISTO', fecha_preparacion = ?, "
                    + "preparado_por_id = " + COCINA + ", fecha_listo = ?, listo_por_id = " + COCINA
                    + " WHERE id = ?", preparacion, listo, item);
            case ENTREGADO -> jdbc.update("UPDATE items_comanda SET estado = 'ENTREGADO', fecha_preparacion = ?, "
                    + "preparado_por_id = " + COCINA + ", fecha_listo = ?, listo_por_id = " + COCINA
                    + ", fecha_entrega = ?, entregado_por_id = " + MOZO + " WHERE id = ?",
                    preparacion, listo, entrega, item);
            default -> throw new IllegalArgumentException(estado.name());
        }
    }

    private Map<String, Object> fila(Long item) {
        return jdbc.queryForMap("SELECT estado, fecha_preparacion, preparado_por_id, fecha_listo, listo_por_id, "
                + "fecha_entrega, entregado_por_id, fecha_anulacion, anulado_por_id, motivo_anulacion, merma "
                + "FROM items_comanda WHERE id = ?", item);
    }

    private static OffsetDateTime instante(Object valor) {
        return ((Timestamp) valor).toInstant().atOffset(ZoneOffset.UTC);
    }

    private Long idUsuario(String usuario) {
        return jdbc.queryForObject("SELECT id FROM usuarios WHERE nombre_usuario = ?", Long.class, usuario);
    }

    private void crearMozo(String nombre, String usuario) {
        jdbc.update("INSERT INTO usuarios (nombre, nombre_usuario, password_hash, rol) "
                + "SELECT ?, ?, password_hash, 'MOZO' FROM usuarios WHERE nombre_usuario = 'mozo'", nombre, usuario);
    }

    private Datos crearCuentaConPapas() {
        String mozo = token("mozo");
        Long mesa = jdbc.queryForObject("SELECT id FROM mesas WHERE numero = 7", Long.class);
        Long cuenta = JsonPath.<Number>read(post("/cuentas", mozo, Map.of("mesaId", mesa)).getBody(), "$.cuentaId")
                .longValue();
        Long papas = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Porción de papas'", Long.class);
        ResponseEntity<String> respuesta = post("/cuentas/" + cuenta + "/comandas", mozo,
                Map.of("items", List.of(Map.of("productoId", papas, "cantidad", 1))));
        assertThat(respuesta.getStatusCode().value()).isEqualTo(201);
        return new Datos(cuenta, JsonPath.<Number>read(respuesta.getBody(), "$.items[0].id").longValue());
    }

    private void assert409SinCodigo(ResponseEntity<String> respuesta, String mensaje) {
        assertThat(respuesta.getStatusCode().value()).isEqualTo(409);
        assertThat(respuesta.getBody()).doesNotContain("\"codigo\"");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.mensaje")).isEqualTo(mensaje);
    }

    private ResponseEntity<String> anular(Long item, String token, String body) {
        return post("/items/" + item + "/anular", token, body);
    }

    private ResponseEntity<String> get(String url, String token) {
        return exchange(url, HttpMethod.GET, token, null);
    }

    private ResponseEntity<String> post(String url, String token, Object body) {
        return exchange(url, HttpMethod.POST, token, body);
    }

    private ResponseEntity<String> exchange(String url, HttpMethod method, String token, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        return rest.exchange(url, method, new HttpEntity<>(body, headers), String.class);
    }

    private String token(String usuario) {
        ResponseEntity<String> respuesta = post("/auth/login", null,
                Map.of("usuario", usuario, "contrasena", "1234"));
        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        return JsonPath.read(respuesta.getBody(), "$.token");
    }

    private record Datos(Long cuenta, Long item) {}
}
