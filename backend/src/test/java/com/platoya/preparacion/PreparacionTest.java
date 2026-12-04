package com.platoya.preparacion;

import static org.assertj.core.api.Assertions.assertThat;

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
    }

    @Test
    void resumen_calculaCantidadesYPromedio() {
        Datos datos = crearComandaMixta();
        jdbc.update("UPDATE items_comanda SET estado = 'LISTO', "
                + "fecha_preparacion = TIMESTAMPTZ '2026-12-04 12:00:00-03', "
                + "fecha_listo = TIMESTAMPTZ '2026-12-04 12:08:00-03' WHERE id = ?", datos.itemCocina());

        ResponseEntity<String> respuesta = get("/preparacion/resumen?destino=COCINA", token("cocina"));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$.totalItems").intValue()).isEqualTo(1);
        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$.listos").intValue()).isEqualTo(1);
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
        return new Datos(JsonPath.<Number>read(respuesta.getBody(), "$.items[0].id").longValue(),
                JsonPath.<Number>read(respuesta.getBody(), "$.items[1].id").longValue());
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

    private record Datos(Long itemCocina, Long itemBarra) {}
}
