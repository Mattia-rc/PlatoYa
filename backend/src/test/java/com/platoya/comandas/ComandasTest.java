package com.platoya.comandas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ComandasTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper objectMapper;

    @AfterEach
    void limpiar() {
        jdbc.update("DELETE FROM items_comanda");
        jdbc.update("DELETE FROM comandas");
        jdbc.update("DELETE FROM cuentas");
        jdbc.update("DELETE FROM usuarios WHERE nombre_usuario = 'mozo2'");
        jdbc.update("DELETE FROM productos WHERE id > 4");
        jdbc.update("DELETE FROM categorias WHERE id > 2");
        jdbc.update("UPDATE mesas SET estado = 'LIBRE', fecha_baja = NULL WHERE numero BETWEEN 1 AND 8");
        jdbc.update("UPDATE categorias SET nombre = CASE id WHEN 1 THEN 'Bebidas' ELSE 'Comidas' END, destino = CASE id WHEN 1 THEN 'BARRA' ELSE 'COCINA' END, fecha_baja = NULL WHERE id IN (1,2)");
        jdbc.update("UPDATE productos SET fecha_baja = NULL, destino = NULL, precio = CASE id WHEN 1 THEN 6500 WHEN 2 THEN 3500 WHEN 3 THEN 14000 ELSE 7000 END WHERE id BETWEEN 1 AND 4");
    }

    @Test
    void enviar_primeraComandaMesa7_creaNumero1ConItemsPendientes() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        Long cerveza = idProducto("Cerveza (pinta)");
        Long gaseosa = idProducto("Gaseosa");
        Long hamburguesa = idProducto("Hamburguesa completa");

        String cuerpo = enviar(post(url(cuenta)), token("mozo"), comanda(
                        linea(cerveza, 2, null), linea(gaseosa, 1, null),
                        linea(hamburguesa, 2, null), linea(hamburguesa, 1, "sin cebolla")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cuentaId").value(cuenta))
                .andExpect(jsonPath("$.numero").value(1))
                .andExpect(jsonPath("$.estadoCuenta").value("ABIERTA"))
                .andExpect(jsonPath("$.items", hasSize(4)))
                .andExpect(jsonPath("$.items[*].estado").value(lista("PENDIENTE", "PENDIENTE", "PENDIENTE", "PENDIENTE")))
                .andExpect(jsonPath("$.items[*].nombreProducto").value(lista(
                        "Cerveza (pinta)", "Gaseosa", "Hamburguesa completa", "Hamburguesa completa")))
                .andExpect(jsonPath("$.items[*].destino").value(lista("BARRA", "BARRA", "COCINA", "COCINA")))
                .andExpect(jsonPath("$.items[*].precioUnitario").value(lista(6500.0, 3500.0, 14000.0, 14000.0)))
                .andExpect(jsonPath("$.items[*].cantidad").value(lista(2, 1, 2, 1)))
                .andExpect(jsonPath("$.items[0].observacion").value(nullValue()))
                .andExpect(jsonPath("$.items[3].observacion").value("sin cebolla"))
                .andReturn().getResponse().getContentAsString();

        assertThat(jdbc.queryForObject("SELECT u.nombre_usuario FROM comandas c JOIN usuarios u ON u.id = c.mozo_id",
                String.class)).isEqualTo("mozo");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM items_comanda WHERE estado = 'PENDIENTE'", Integer.class))
                .isEqualTo(4);
        assertThat(estadoCuenta(cuenta)).isEqualTo("ABIERTA");
        OffsetDateTime guardada = jdbc.queryForObject("SELECT fecha_envio FROM comandas", OffsetDateTime.class);
        assertThat(OffsetDateTime.parse(JsonPath.read(cuerpo, "$.fechaEnvio")).toInstant())
                .isEqualTo(guardada.toInstant());
    }

    @Test
    void enviar_agregado_creaComandaNumero2YNoCambiaLaPrimera() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        String mozo = token("mozo");
        enviar(post(url(cuenta)), mozo, comanda(linea(idProducto("Gaseosa"), 1, null)))
                .andExpect(status().isCreated());
        List<Map<String, Object>> antes = filasComandaUno();

        enviar(post(url(cuenta)), mozo, comanda(
                        linea(idProducto("Cerveza (pinta)"), 1, null), linea(idProducto("Porción de papas"), 1, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cuentaId").value(cuenta))
                .andExpect(jsonPath("$.numero").value(2))
                .andExpect(jsonPath("$.items", hasSize(2)));

        assertThat(filasComandaUno()).isEqualTo(antes);
        assertThat(jdbc.queryForList("SELECT numero FROM comandas WHERE cuenta_id = ? ORDER BY numero", Integer.class,
                cuenta)).containsExactly(1, 2);
    }

    @Test
    void enviar_mismoProductoDosLineasSinObservacion_noSeAgrupan() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        Long gaseosa = idProducto("Gaseosa");

        enviar(post(url(cuenta)), token("mozo"), comanda(linea(gaseosa, 1, null), linea(gaseosa, 1, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[*].nombreProducto").value(lista("Gaseosa", "Gaseosa")))
                .andExpect(jsonPath("$.items[*].cantidad").value(lista(1, 1)));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM items_comanda WHERE producto_id = ? AND cantidad = 1",
                Integer.class, gaseosa)).isEqualTo(2);
    }

    @Test
    void enviar_cambioDePrecioPosterior_noModificaElItem() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        Long gaseosa = idProducto("Gaseosa");
        enviar(post(url(cuenta)), token("mozo"), comanda(linea(gaseosa, 1, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].precioUnitario").value(3500.0));

        enviar(put("/productos/" + gaseosa), token("admin"),
                Map.of("categoriaId", 1, "nombre", "Gaseosa", "precio", 4000))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT precio_unitario FROM items_comanda", java.math.BigDecimal.class))
                .isEqualByComparingTo("3500.00");
    }

    @Test
    void enviar_destinoPropioOHeredado_seCopiaAlItem() throws Exception {
        jdbc.update("INSERT INTO productos (categoria_id, nombre, precio, destino) VALUES (1, 'Limonada', 4000, 'COCINA')");
        Long cuenta = abrir(idMesa(7), "mozo");

        enviar(post(url(cuenta)), token("mozo"), comanda(
                        linea(idProducto("Limonada"), 1, null), linea(idProducto("Gaseosa"), 1, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].nombreProducto").value("Limonada"))
                .andExpect(jsonPath("$.items[0].destino").value("COCINA"))
                .andExpect(jsonPath("$.items[1].nombreProducto").value("Gaseosa"))
                .andExpect(jsonPath("$.items[1].destino").value("BARRA"));
    }

    @Test
    void enviar_cuentaPedida_vuelveAAbiertaYConservaFecha() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        String mozo = token("mozo");
        enviar(post("/cuentas/" + cuenta + "/pedir"), mozo, null).andExpect(status().isOk());
        OffsetDateTime pedida = fechaCuentaPedida(cuenta);

        enviar(post(url(cuenta)), mozo, comanda(linea(idProducto("Cerveza (pinta)"), 1, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estadoCuenta").value("ABIERTA"));

        assertThat(estadoCuenta(cuenta)).isEqualTo("ABIERTA");
        assertThat(fechaCuentaPedida(cuenta)).isEqualTo(pedida);
    }

    @Test
    void enviar_cuentaPagada_devuelveRN04SinCrearComanda() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        jdbc.update("UPDATE cuentas SET estado = 'PAGADA', fecha_cierre = fecha_apertura + interval '1 hour' WHERE id = ?", cuenta);

        enviar(post(url(cuenta)), token("mozo"), comanda(linea(idProducto("Gaseosa"), 1, null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("RN-04"))
                .andExpect(jsonPath("$.mensaje").value("La cuenta ya está pagada. Abrí una cuenta nueva para la mesa."));

        assertThat(cantidadComandas()).isZero();
        assertThat(estadoCuenta(cuenta)).isEqualTo("PAGADA");
    }

    @Test
    void enviar_cuentaAnulada_devuelve409SinCodigoSinCrearComanda() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        enviar(post("/cuentas/" + cuenta + "/anular"), token("admin"), Map.of("motivo", "Apertura por error"))
                .andExpect(status().isOk());

        enviar(post(url(cuenta)), token("mozo"), comanda(linea(idProducto("Gaseosa"), 1, null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").doesNotExist())
                .andExpect(jsonPath("$.mensaje").value("No se pueden cargar comandas en una cuenta anulada."));

        assertThat(cantidadComandas()).isZero();
    }

    @Test
    void enviar_productoDadoDeBaja_devuelveRN23SinGuardarNada() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        Long papas = idProducto("Porción de papas");
        enviar(delete("/productos/" + papas), token("admin"), null).andExpect(status().is2xxSuccessful());
        enviar(post("/cuentas/" + cuenta + "/pedir"), token("mozo"), null).andExpect(status().isOk());

        enviar(post(url(cuenta)), token("mozo"), comanda(
                        linea(idProducto("Cerveza (pinta)"), 1, null), linea(papas, 1, null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("RN-23"))
                .andExpect(jsonPath("$.mensaje")
                        .value("Uno o más productos ya no están disponibles. Revisá la comanda y volvé a enviarla."));

        assertThat(cantidadComandas()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM items_comanda", Integer.class)).isZero();
        assertThat(estadoCuenta(cuenta)).isEqualTo("CUENTA_PEDIDA");
    }

    @Test
    void enviar_productoInexistente_devuelveRN23() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");

        enviar(post(url(cuenta)), token("mozo"), comanda(linea(idProducto("Gaseosa"), 1, null), linea(999999L, 1, null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("RN-23"));

        assertThat(cantidadComandas()).isZero();
    }

    @Test
    void enviar_categoriaDadaDeBaja_devuelveRN23() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        Long comidas = jdbc.queryForObject("SELECT id FROM categorias WHERE nombre = 'Comidas'", Long.class);
        enviar(delete("/categorias/" + comidas), token("admin"), null).andExpect(status().is2xxSuccessful());

        enviar(post(url(cuenta)), token("mozo"), comanda(linea(idProducto("Hamburguesa completa"), 1, null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("RN-23"));

        assertThat(cantidadComandas()).isZero();
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("requestsInvalidos")
    void enviar_requestInvalido_devuelve400ConDetalle(Map<String, Object> request, String campo) throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");

        enviar(post(url(cuenta)), token("mozo"), request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Los datos enviados no son válidos."))
                .andExpect(jsonPath("$.detalles['" + campo + "']").exists());

        assertThat(cantidadComandas()).isZero();
    }

    static Stream<Arguments> requestsInvalidos() {
        return Stream.of(
                Arguments.of(comanda(), "items"),
                Arguments.of(comanda(linea(null, 1, null)), "items[0].productoId"),
                Arguments.of(comanda(linea(1L, 0, null)), "items[0].cantidad"),
                Arguments.of(comanda(linea(1L, 1, "x".repeat(256))), "items[0].observacion"));
    }

    @Test
    void enviar_cuentaInexistente_devuelve404() throws Exception {
        enviar(post(url(9999L)), token("mozo"), comanda(linea(idProducto("Gaseosa"), 1, null)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("La cuenta no existe."));
    }

    @ParameterizedTest
    @CsvSource({ "admin, 403", "cocina, 403", "barra, 403", "sin token, 401" })
    void enviar_sinPermisoOSinToken_noCreaComanda(String usuario, int estado) throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        String jwt = "sin token".equals(usuario) ? null : token(usuario);

        enviar(post(url(cuenta)), jwt, comanda(linea(idProducto("Gaseosa"), 1, null)))
                .andExpect(status().is(estado));

        assertThat(cantidadComandas()).isZero();
    }

    @Test
    void enviar_otroMozo_registraAlQueEnvia() throws Exception {
        crearMozo2();
        Long cuenta = abrir(idMesa(7), "mozo");

        enviar(post(url(cuenta)), token("mozo2"), comanda(linea(idProducto("Gaseosa"), 1, null)))
                .andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("SELECT u.nombre_usuario FROM comandas c JOIN usuarios u ON u.id = c.mozo_id",
                String.class)).isEqualTo("mozo2");
        assertThat(jdbc.queryForObject("SELECT u.nombre_usuario FROM cuentas c JOIN usuarios u ON u.id = c.mozo_apertura_id",
                String.class)).isEqualTo("mozo");
    }

    @Test
    void enviar_observacionConEspaciosOVacia_seNormaliza() throws Exception {
        Long cuenta = abrir(idMesa(7), "mozo");
        Long hamburguesa = idProducto("Hamburguesa completa");

        enviar(post(url(cuenta)), token("mozo"), comanda(
                        linea(hamburguesa, 1, "  sin cebolla  "), linea(hamburguesa, 1, "   ")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].observacion").value("sin cebolla"))
                .andExpect(jsonPath("$.items[1].observacion").value(nullValue()))
                .andExpect(jsonPath("$.items[*].precioUnitario").value(lista(14000.0, 14000.0)));

        assertThat(jdbc.queryForList("SELECT observacion FROM items_comanda ORDER BY id", String.class))
                .containsExactly("sin cebolla", null);
    }

    private List<Map<String, Object>> filasComandaUno() {
        return jdbc.queryForList("SELECT c.id, c.numero, c.fecha_envio, i.id AS item, i.nombre_producto, "
                + "i.precio_unitario, i.cantidad, i.estado FROM comandas c JOIN items_comanda i ON i.comanda_id = c.id "
                + "WHERE c.numero = 1 ORDER BY i.id");
    }

    private void crearMozo2() {
        jdbc.update("INSERT INTO usuarios (nombre, nombre_usuario, password_hash, rol) "
                + "SELECT 'Mozo Dos', 'mozo2', password_hash, 'MOZO' FROM usuarios WHERE nombre_usuario = 'mozo'");
    }

    private int cantidadComandas() {
        return jdbc.queryForObject("SELECT count(*) FROM comandas", Integer.class);
    }

    private String estadoCuenta(Long cuenta) {
        return jdbc.queryForObject("SELECT estado FROM cuentas WHERE id = ?", String.class, cuenta);
    }

    private OffsetDateTime fechaCuentaPedida(Long cuenta) {
        return jdbc.queryForObject("SELECT fecha_cuenta_pedida FROM cuentas WHERE id = ?", OffsetDateTime.class, cuenta);
    }

    private static Map<String, Object> comanda(Map<?, ?>... lineas) {
        return Map.of("items", List.of(lineas));
    }

    private static Map<String, Object> linea(Long productoId, int cantidad, String observacion) {
        Map<String, Object> linea = new HashMap<>();
        linea.put("productoId", productoId);
        linea.put("cantidad", cantidad);
        linea.put("observacion", observacion);
        return linea;
    }

    // jsonPath compara contra el tipo del valor esperado: List.of() es inmutable y no se puede instanciar.
    private static List<Object> lista(Object... valores) {
        return new ArrayList<>(Arrays.asList(valores));
    }

    private static String url(Long cuenta) {
        return "/cuentas/" + cuenta + "/comandas";
    }

    private Long abrir(Long mesaId, String usuario) throws Exception {
        String cuerpo = enviar(post("/cuentas"), token(usuario), Map.of("mesaId", mesaId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(cuerpo, "$.cuentaId")).longValue();
    }

    private Long idMesa(int numero) {
        return jdbc.queryForObject("SELECT id FROM mesas WHERE numero = ?", Long.class, numero);
    }

    private Long idProducto(String nombre) {
        return jdbc.queryForObject("SELECT id FROM productos WHERE nombre = ?", Long.class, nombre);
    }

    private String token(String usuario) throws Exception {
        String respuesta = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("usuario", usuario, "contrasena", "1234"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(respuesta, "$.token");
    }

    private ResultActions enviar(MockHttpServletRequestBuilder pedido, String token, Map<String, ?> cuerpo)
            throws Exception {
        if (token != null) pedido.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (cuerpo != null) pedido.contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(cuerpo));
        return mvc.perform(pedido);
    }
}
