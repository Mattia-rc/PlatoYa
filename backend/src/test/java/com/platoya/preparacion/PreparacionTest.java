package com.platoya.preparacion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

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
class PreparacionTest {

    private static final String COCINA = "(SELECT id FROM usuarios WHERE nombre_usuario = 'cocina')";
    private static final String MOZO = "(SELECT id FROM usuarios WHERE nombre_usuario = 'mozo')";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;

    @AfterEach
    void limpiar() {
        jdbc.update("DELETE FROM items_comanda");
        jdbc.update("DELETE FROM comandas");
        jdbc.update("DELETE FROM cuentas");
        jdbc.update("UPDATE mesas SET estado = 'LIBRE', fecha_baja = NULL WHERE numero BETWEEN 1 AND 8");
    }

    @Test
    void listar_cadaSectorVeSoloSuDestinoOrdenadoYConDatosHistoricos() {
        Datos datos = crearComandaMixta();

        ResponseEntity<String> cocina = get("/preparacion/items?destino=COCINA", token("cocina"));
        ResponseEntity<String> barra = get("/preparacion/items?destino=BARRA", token("barra"));

        assertThat(cocina.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(cocina.getBody(), "$[*].destino")).containsOnly("COCINA");
        assertThat(JsonPath.<Number>read(cocina.getBody(), "$[0].id").longValue()).isEqualTo(datos.itemCocina());
        assertThat(JsonPath.<String>read(cocina.getBody(), "$[0].nombreProducto")).isEqualTo("Hamburguesa completa");
        assertThat(JsonPath.<Number>read(cocina.getBody(), "$[0].precioUnitario").intValue()).isEqualTo(14000);
        assertThat(JsonPath.<Number>read(cocina.getBody(), "$[0].mesaNumero").intValue()).isEqualTo(7);
        assertThat(barra.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(barra.getBody(), "$[*].destino")).containsOnly("BARRA");
        assertThat(JsonPath.<Number>read(barra.getBody(), "$[0].id").longValue()).isEqualTo(datos.itemBarra());
    }

    @Test
    void cambiarEstado_recorridoValidoRegistraFechas() {
        Datos datos = crearComandaMixta();
        String cocina = token("cocina");

        ResponseEntity<String> empezado = patch(datos.itemCocina(), cocina, "EN_PREPARACION");
        ResponseEntity<String> listo = patch(datos.itemCocina(), cocina, "LISTO");

        assertThat(empezado.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(empezado.getBody(), "$.estado")).isEqualTo("EN_PREPARACION");
        assertThat(JsonPath.<String>read(empezado.getBody(), "$.fechaPreparacion")).isNotBlank();
        assertThat(listo.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(listo.getBody(), "$.estado")).isEqualTo("LISTO");
        assertThat(JsonPath.<String>read(listo.getBody(), "$.fechaListo")).isNotBlank();
        Map<String, Object> fila = responsables(datos.itemCocina());
        assertThat(fila.get("preparado_por_id")).isEqualTo(idUsuario("cocina"));
        assertThat(fila.get("listo_por_id")).isEqualTo(idUsuario("cocina"));
    }

    @Test
    void cambiarEstado_barraCompletaSuRecorrido() {
        Datos datos = crearComandaMixta();
        String barra = token("barra");

        assertThat(patch(datos.itemBarra(), barra, "EN_PREPARACION").getStatusCode().value()).isEqualTo(200);
        ResponseEntity<String> listo = patch(datos.itemBarra(), barra, "LISTO");

        assertThat(listo.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(listo.getBody(), "$.estado")).isEqualTo("LISTO");
        Map<String, Object> fila = responsables(datos.itemBarra());
        assertThat(fila.get("preparado_por_id")).isEqualTo(idUsuario("barra"));
        assertThat(fila.get("listo_por_id")).isEqualTo(idUsuario("barra"));
    }

    @Test
    void cambiarEstado_saltoRepeticionYRetrocesoDevuelven409() {
        Datos datos = crearComandaMixta();
        String cocina = token("cocina");

        assertThat(patch(datos.itemCocina(), cocina, "LISTO").getStatusCode().value()).isEqualTo(409);
        assertThat(patch(datos.itemCocina(), cocina, "EN_PREPARACION").getStatusCode().value()).isEqualTo(200);
        assertThat(patch(datos.itemCocina(), cocina, "EN_PREPARACION").getStatusCode().value()).isEqualTo(409);
        assertThat(patch(datos.itemCocina(), cocina, "LISTO").getStatusCode().value()).isEqualTo(200);
        assertThat(patch(datos.itemCocina(), cocina, "EN_PREPARACION").getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void seguridad_impideConsultarUOperarElOtroSector() {
        Datos datos = crearComandaMixta();

        assertThat(get("/preparacion/items?destino=BARRA", token("cocina")).getStatusCode().value()).isEqualTo(403);
        assertThat(patch(datos.itemBarra(), token("cocina"), "EN_PREPARACION").getStatusCode().value()).isEqualTo(403);
        assertThat(get("/preparacion/items?destino=COCINA", token("admin")).getStatusCode().value()).isEqualTo(403);
        assertThat(get("/preparacion/items?destino=COCINA", token("mozo")).getStatusCode().value()).isEqualTo(403);
        assertThat(get("/preparacion/resumen?destino=COCINA", token("admin")).getStatusCode().value()).isEqualTo(403);
        assertThat(get("/preparacion/resumen?destino=COCINA", token("mozo")).getStatusCode().value()).isEqualTo(403);
        assertThat(patch(datos.itemCocina(), token("admin"), "EN_PREPARACION").getStatusCode().value()).isEqualTo(403);
        assertThat(patch(datos.itemCocina(), token("mozo"), "EN_PREPARACION").getStatusCode().value()).isEqualTo(403);
        assertThat(get("/preparacion/items?destino=COCINA", null).getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void cambiarEstado_validaCuerpoEIdInexistente() {
        crearComandaMixta();
        String cocina = token("cocina");

        assertThat(patch(999999L, cocina, "EN_PREPARACION").getStatusCode().value()).isEqualTo(404);
        ResponseEntity<String> invalido = exchange("/preparacion/items/1/estado", HttpMethod.PATCH, cocina,
                Map.of("estado", "ENTREGADO"));
        assertThat(invalido.getStatusCode().value()).isEqualTo(400);
        assertThat(JsonPath.<String>read(invalido.getBody(), "$.detalles.estado"))
                .isEqualTo("El valor no tiene el formato esperado.");
        ResponseEntity<String> destinoInvalido = get("/preparacion/items?destino=HORNO", cocina);
        assertThat(destinoInvalido.getStatusCode().value()).isEqualTo(400);
        assertThat(JsonPath.<String>read(destinoInvalido.getBody(), "$.detalles.destino"))
                .isEqualTo("El valor no tiene el formato esperado.");
    }

    @Test
    void resumen_calculaCantidadesYPromedio() {
        Datos datos = crearComandaMixta();
        jdbc.update("UPDATE items_comanda SET estado = 'LISTO', "
                + "fecha_preparacion = TIMESTAMPTZ '2026-12-04 12:00:00-03', preparado_por_id = " + COCINA + ", "
                + "fecha_listo = TIMESTAMPTZ '2026-12-04 12:08:00-03', listo_por_id = " + COCINA + " WHERE id = ?",
                datos.itemCocina());

        ResponseEntity<String> respuesta = get("/preparacion/resumen?destino=COCINA", token("cocina"));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$.totalItems").intValue()).isEqualTo(1);
        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$.listos").intValue()).isEqualTo(1);
        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$.tiempoPromedioMinutos").intValue()).isEqualTo(8);
    }

    @Test
    void listado_excluyeEntregadoYConservaAnuladoSoloMientrasLaCuentaEstaActiva() {
        Datos datos = crearComandaMixta();
        String cocina = token("cocina");
        entregarPorSql(datos.itemCocina(), 7);

        assertThat(JsonPath.<List<Number>>read(get("/preparacion/items?destino=COCINA", cocina).getBody(), "$[*].id"))
                .isEmpty();

        jdbc.update("UPDATE items_comanda SET estado = 'ANULADO', fecha_preparacion = NULL, preparado_por_id = NULL, "
                + "fecha_listo = NULL, listo_por_id = NULL, fecha_entrega = NULL, entregado_por_id = NULL, "
                + "fecha_anulacion = ?, anulado_por_id = (SELECT id FROM usuarios WHERE nombre_usuario = 'admin'), "
                + "merma = false WHERE id = ?", ahora(), datos.itemCocina());
        assertThat(JsonPath.<List<Number>>read(get("/preparacion/items?destino=COCINA", cocina).getBody(), "$[*].id"))
                .extracting(Number::longValue).containsExactly(datos.itemCocina());

        jdbc.update("UPDATE cuentas SET estado = 'ANULADA', fecha_cierre = now(), anulada_por_id = "
                + "(SELECT id FROM usuarios WHERE nombre_usuario = 'admin'), motivo_anulacion = 'Prueba' WHERE id = ?",
                datos.cuenta());
        assertThat(JsonPath.<List<Number>>read(get("/preparacion/items?destino=COCINA", cocina).getBody(), "$[*].id"))
                .isEmpty();
    }

    @Test
    void cambiarEstado_itemAnuladoDevuelve409() {
        Datos datos = crearComandaMixta();
        jdbc.update("UPDATE items_comanda SET estado = 'ANULADO', fecha_anulacion = ?, anulado_por_id = "
                + "(SELECT id FROM usuarios WHERE nombre_usuario = 'admin') WHERE id = ?", ahora(), datos.itemCocina());

        ResponseEntity<String> respuesta = patch(datos.itemCocina(), token("cocina"), "EN_PREPARACION");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(409);
        assertThat(respuesta.getBody()).doesNotContain("\"codigo\"");
    }

    @Test
    void listado_ordenaDosComandasPorEnvioYComandaId() {
        Datos datos = crearComandaMixta();
        Long hamburguesa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Hamburguesa completa'", Long.class);
        ResponseEntity<String> segunda = post("/cuentas/" + datos.cuenta() + "/comandas", token("mozo"),
                Map.of("items", List.of(Map.of("productoId", hamburguesa, "cantidad", 1))));
        Long segundaComanda = JsonPath.<Number>read(segunda.getBody(), "$.id").longValue();

        List<Number> ids = JsonPath.read(get("/preparacion/items?destino=COCINA", token("cocina")).getBody(),
                "$[*].comandaId");

        assertThat(ids).extracting(Number::longValue).containsExactly(datos.comanda(), segundaComanda);
    }

    @Test
    void resumen_excluyeAnuladosDelTotalYPromediaHistorialIncluyendoEntregadosConRedondeo() {
        Datos datos = crearComandaMixta();
        Long hamburguesa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Hamburguesa completa'", Long.class);
        ResponseEntity<String> segunda = post("/cuentas/" + datos.cuenta() + "/comandas", token("mozo"),
                Map.of("items", List.of(Map.of("productoId", hamburguesa, "cantidad", 1))));
        Long segundoItem = JsonPath.<Number>read(segunda.getBody(), "$.items[0].id").longValue();
        entregarPorSql(datos.itemCocina(), 7);
        entregarPorSql(segundoItem, 8);

        ResponseEntity<String> respuesta = get("/preparacion/resumen?destino=COCINA", token("cocina"));

        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$.totalItems").intValue()).isZero();
        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$.tiempoPromedioMinutos").intValue()).isEqualTo(8);
    }

    private Datos crearComandaMixta() {
        String mozo = token("mozo");
        Long mesa = jdbc.queryForObject("SELECT id FROM mesas WHERE numero = 7", Long.class);
        Long cuenta = JsonPath.<Number>read(post("/cuentas", mozo, Map.of("mesaId", mesa)).getBody(), "$.cuentaId").longValue();
        Long hamburguesa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Hamburguesa completa'", Long.class);
        Long gaseosa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Gaseosa'", Long.class);
        ResponseEntity<String> respuesta = post("/cuentas/" + cuenta + "/comandas", mozo,
                Map.of("items", List.of(Map.of("productoId", hamburguesa, "cantidad", 2, "observacion", "sin cebolla"),
                        Map.of("productoId", gaseosa, "cantidad", 1))));
        assertThat(respuesta.getStatusCode().value()).isEqualTo(201);
        return new Datos(cuenta, JsonPath.<Number>read(respuesta.getBody(), "$.id").longValue(),
                JsonPath.<Number>read(respuesta.getBody(), "$.items[0].id").longValue(),
                JsonPath.<Number>read(respuesta.getBody(), "$.items[1].id").longValue());
    }

    private void entregarPorSql(Long itemId, int minutos) {
        jdbc.update("UPDATE items_comanda SET estado = 'ENTREGADO', "
                + "fecha_preparacion = TIMESTAMPTZ '2026-12-04 12:00:00-03', preparado_por_id = " + COCINA + ", "
                + "fecha_listo = TIMESTAMPTZ '2026-12-04 12:00:00-03' + (? * interval '1 minute'), "
                + "listo_por_id = " + COCINA + ", "
                + "fecha_entrega = TIMESTAMPTZ '2026-12-04 12:20:00-03', entregado_por_id = " + MOZO
                + " WHERE id = ?", minutos, itemId);
    }

    private static OffsetDateTime ahora() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }

    private Map<String, Object> responsables(Long itemId) {
        return jdbc.queryForMap("SELECT preparado_por_id, listo_por_id FROM items_comanda WHERE id = ?", itemId);
    }

    private Long idUsuario(String usuario) {
        return jdbc.queryForObject("SELECT id FROM usuarios WHERE nombre_usuario = ?", Long.class, usuario);
    }

    private ResponseEntity<String> patch(Long id, String token, String estado) {
        return exchange("/preparacion/items/" + id + "/estado", HttpMethod.PATCH, token, Map.of("estado", estado));
    }

    private ResponseEntity<String> get(String url, String token) {
        return exchange(url, HttpMethod.GET, token, null);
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

    private record Datos(Long cuenta, Long comanda, Long itemCocina, Long itemBarra) {}
}
