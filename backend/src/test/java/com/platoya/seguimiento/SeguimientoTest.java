package com.platoya.seguimiento;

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
class SeguimientoTest {

    private static final String COCINA = "(SELECT id FROM usuarios WHERE nombre_usuario = 'cocina')";

    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;

    @AfterEach
    void limpiar() {
        jdbc.update("DELETE FROM items_comanda");
        jdbc.update("DELETE FROM comandas");
        jdbc.update("DELETE FROM cuentas");
        jdbc.update("DELETE FROM usuarios WHERE nombre_usuario IN ('mozo2', 'mozo3')");
        jdbc.update("UPDATE mesas SET estado = 'LIBRE', fecha_baja = NULL WHERE numero BETWEEN 1 AND 8");
    }

    @Test
    void listar_devuelveTodosLosEstadosOrdenadosPorComanda() {
        Datos datos = crearCuentaConComanda();
        prepararListo(datos.itemCocina());
        Long gaseosa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Gaseosa'", Long.class);
        ResponseEntity<String> segunda = post("/cuentas/" + datos.cuenta() + "/comandas", token("mozo"),
                Map.of("items", List.of(Map.of("productoId", gaseosa, "cantidad", 1))));
        Long segundaComanda = JsonPath.<Number>read(segunda.getBody(), "$.id").longValue();

        ResponseEntity<String> respuesta = get("/cuentas/" + datos.cuenta() + "/items", token("mozo"));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<List<Number>>read(respuesta.getBody(), "$[*].comandaId"))
                .extracting(Number::longValue).containsExactly(datos.comanda(), datos.comanda(), segundaComanda);
        assertThat(JsonPath.<List<String>>read(respuesta.getBody(), "$[*].estado"))
                .containsExactly("LISTO", "PENDIENTE", "PENDIENTE");
        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$[0].cuentaId").longValue()).isEqualTo(datos.cuenta());
        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$[0].mesaNumero").intValue()).isEqualTo(7);
    }

    @Test
    void listar_muestraTrazabilidadDelItemAnuladoSinCambiarElOrden() {
        Datos datos = crearCuentaConComanda();
        Long gaseosa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Gaseosa'", Long.class);
        ResponseEntity<String> segunda = post("/cuentas/" + datos.cuenta() + "/comandas", token("mozo"),
                Map.of("items", List.of(Map.of("productoId", gaseosa, "cantidad", 1))));
        Long segundaComanda = JsonPath.<Number>read(segunda.getBody(), "$.id").longValue();
        OffsetDateTime base = OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS).minusMinutes(10);
        jdbc.update("UPDATE items_comanda SET estado = 'ANULADO', fecha_preparacion = ?, preparado_por_id = "
                + COCINA + ", fecha_anulacion = ?, anulado_por_id = (SELECT id FROM usuarios WHERE nombre_usuario = 'mozo'), "
                + "motivo_anulacion = 'cliente desiste', merma = true WHERE id = ?",
                base.plusMinutes(1), base.plusMinutes(2), datos.itemCocina());

        ResponseEntity<String> respuesta = get("/cuentas/" + datos.cuenta() + "/items", token("admin"));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<List<Number>>read(respuesta.getBody(), "$[*].comandaId"))
                .extracting(Number::longValue).containsExactly(datos.comanda(), datos.comanda(), segundaComanda);
        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$[0].id").longValue()).isEqualTo(datos.itemCocina());
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[0].estado")).isEqualTo("ANULADO");
        assertThat(OffsetDateTime.parse(JsonPath.read(respuesta.getBody(), "$[0].fechaAnulacion")))
                .isAtSameInstantAs(base.plusMinutes(2));
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[0].anuladoPorNombre")).isEqualTo("Martín Mozo");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[0].motivoAnulacion")).isEqualTo("cliente desiste");
        assertThat(JsonPath.<Boolean>read(respuesta.getBody(), "$[0].merma")).isTrue();
        for (int i = 1; i <= 2; i++) {
            assertThat(JsonPath.<Object>read(respuesta.getBody(), "$[" + i + "].fechaAnulacion")).isNull();
            assertThat(JsonPath.<Object>read(respuesta.getBody(), "$[" + i + "].anuladoPorNombre")).isNull();
            assertThat(JsonPath.<Object>read(respuesta.getBody(), "$[" + i + "].motivoAnulacion")).isNull();
            assertThat(JsonPath.<Boolean>read(respuesta.getBody(), "$[" + i + "].merma")).isFalse();
        }
    }

    @Test
    void listar_cuentaSinComandasDevuelveListaVaciaEInexistente404() {
        Long cuenta = abrirCuenta();

        assertThat(get("/cuentas/" + cuenta + "/items", token("mozo")).getBody()).isEqualTo("[]");
        assertThat(get("/cuentas/999999/items", token("mozo")).getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void entregar_itemListoRegistraFecha() {
        Datos datos = crearCuentaConComanda();
        prepararListo(datos.itemCocina());

        ResponseEntity<String> respuesta = post("/items/" + datos.itemCocina() + "/entregar", token("mozo"), Map.of());

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.estado")).isEqualTo("ENTREGADO");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.fechaEntrega")).isNotBlank();
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$.entregadoPorNombre")).isEqualTo("Martín Mozo");
        assertThat(jdbc.queryForObject("SELECT entregado_por_id FROM items_comanda WHERE id = ?", Long.class,
                datos.itemCocina())).isEqualTo(jdbc.queryForObject(
                        "SELECT id FROM usuarios WHERE nombre_usuario = 'mozo'", Long.class));
    }

    @Test
    void listar_devuelveLosResponsablesDeCadaTransicion() {
        Long cuenta = abrirCuenta();
        Long hamburguesa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Hamburguesa completa'", Long.class);
        Long cerveza = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Cerveza (pinta)'", Long.class);
        String mozo = token("mozo");
        ResponseEntity<String> comanda = post("/cuentas/" + cuenta + "/comandas", mozo,
                Map.of("items", List.of(Map.of("productoId", hamburguesa, "cantidad", 1),
                        Map.of("productoId", cerveza, "cantidad", 1))));
        Long itemHamburguesa = JsonPath.<Number>read(comanda.getBody(), "$.items[0].id").longValue();
        Long itemCerveza = JsonPath.<Number>read(comanda.getBody(), "$.items[1].id").longValue();
        String cocina = token("cocina");
        String barra = token("barra");
        for (String estado : List.of("EN_PREPARACION", "LISTO")) {
            assertThat(patch(itemHamburguesa, cocina, estado).getStatusCode().value()).isEqualTo(200);
            assertThat(patch(itemCerveza, barra, estado).getStatusCode().value()).isEqualTo(200);
        }
        assertThat(post("/items/" + itemCerveza + "/entregar", mozo, Map.of()).getStatusCode().value())
                .isEqualTo(200);

        ResponseEntity<String> respuesta = get("/cuentas/" + cuenta + "/items", token("admin"));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[0].nombreProducto")).isEqualTo("Hamburguesa completa");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[0].preparadoPorNombre")).isEqualTo("Carla Cocina");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[0].listoPorNombre")).isEqualTo("Carla Cocina");
        assertThat(JsonPath.<Object>read(respuesta.getBody(), "$[0].entregadoPorNombre")).isNull();
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[1].nombreProducto")).isEqualTo("Cerveza (pinta)");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[1].preparadoPorNombre")).isEqualTo("Bruno Barra");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[1].listoPorNombre")).isEqualTo("Bruno Barra");
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[1].entregadoPorNombre")).isEqualTo("Martín Mozo");
        assertThat(JsonPath.<Object>read(respuesta.getBody(), "$[1].anuladoPorNombre")).isNull();
    }

    @Test
    void entregar_estadosNoPermitidosDevuelven409SinCodigo() {
        Datos datos = crearCuentaConComanda();
        String mozo = token("mozo");

        assert409SinCodigo(post("/items/" + datos.itemCocina() + "/entregar", mozo, Map.of()));
        jdbc.update("UPDATE items_comanda SET estado = 'EN_PREPARACION', fecha_preparacion = now(), "
                + "preparado_por_id = " + COCINA + " WHERE id = ?", datos.itemCocina());
        assert409SinCodigo(post("/items/" + datos.itemCocina() + "/entregar", mozo, Map.of()));
        prepararListo(datos.itemCocina());
        assertThat(post("/items/" + datos.itemCocina() + "/entregar", mozo, Map.of()).getStatusCode().value()).isEqualTo(200);
        assert409SinCodigo(post("/items/" + datos.itemCocina() + "/entregar", mozo, Map.of()));
        jdbc.update("UPDATE items_comanda SET estado = 'ANULADO', fecha_anulacion = fecha_entrega + interval '1 second', anulado_por_id = "
                + "(SELECT id FROM usuarios WHERE nombre_usuario = 'admin'), motivo_anulacion = 'Prueba', merma = true "
                + "WHERE id = ?", datos.itemCocina());
        assert409SinCodigo(post("/items/" + datos.itemCocina() + "/entregar", mozo, Map.of()));
    }

    @Test
    void entregar_itemInexistente404() {
        Datos datos = crearCuentaConComanda();
        prepararListo(datos.itemCocina());
        String mozo = token("mozo");

        assertThat(post("/items/999999/entregar", mozo, Map.of()).getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void entregar_cuentaPedidaPermiteEntregar() {
        Datos datos = crearCuentaConComanda();
        prepararListo(datos.itemCocina());
        jdbc.update("UPDATE cuentas SET estado = 'CUENTA_PEDIDA', fecha_cuenta_pedida = now() WHERE id = ?", datos.cuenta());

        assertThat(post("/items/" + datos.itemCocina() + "/entregar", token("mozo"), Map.of())
                .getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void seguridad_cocinaYBarraNoConsultanNiEntregan() {
        Datos datos = crearCuentaConComanda();
        prepararListo(datos.itemCocina());
        for (String usuario : List.of("cocina", "barra")) {
            String token = token(usuario);
            assertThat(get("/cuentas/" + datos.cuenta() + "/items", token).getStatusCode().value()).isEqualTo(403);
            assertThat(post("/items/" + datos.itemCocina() + "/entregar", token, Map.of()).getStatusCode().value())
                    .isEqualTo(403);
        }
        assertThat(get("/cuentas/" + datos.cuenta() + "/items", null).getStatusCode().value()).isEqualTo(401);
        assertThat(post("/items/" + datos.itemCocina() + "/entregar", null, Map.of()).getStatusCode().value())
                .isEqualTo(401);
    }

    @Test
    void seguridad_adminConsultaPeroNoEntrega() {
        Datos datos = crearCuentaConComanda();
        prepararListo(datos.itemCocina());
        String admin = token("admin");

        ResponseEntity<String> respuesta = get("/cuentas/" + datos.cuenta() + "/items", admin);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<Number>read(respuesta.getBody(), "$[0].id").longValue()).isEqualTo(datos.itemCocina());
        assertThat(JsonPath.<String>read(respuesta.getBody(), "$[0].estado")).isEqualTo("LISTO");
        assertThat(post("/items/" + datos.itemCocina() + "/entregar", admin, Map.of()).getStatusCode().value())
                .isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT estado FROM items_comanda WHERE id = ?", String.class,
                datos.itemCocina())).isEqualTo("LISTO");
    }

    @Test
    void entregar_cualquierMozoPuedeOperarLaCuenta() {
        crearMozo("Mozo Dos", "mozo2");
        crearMozo("Mozo Tres", "mozo3");
        Long cuenta = abrirCuenta();
        Long hamburguesa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Hamburguesa completa'", Long.class);
        ResponseEntity<String> comanda = post("/cuentas/" + cuenta + "/comandas", token("mozo2"),
                Map.of("items", List.of(Map.of("productoId", hamburguesa, "cantidad", 1))));
        Long item = JsonPath.<Number>read(comanda.getBody(), "$.items[0].id").longValue();
        prepararListo(item);

        assertThat(post("/items/" + item + "/entregar", token("mozo3"), Map.of())
                .getStatusCode().value()).isEqualTo(200);
    }

    private void crearMozo(String nombre, String usuario) {
        jdbc.update("INSERT INTO usuarios (nombre, nombre_usuario, password_hash, rol) "
                + "SELECT ?, ?, password_hash, 'MOZO' FROM usuarios WHERE nombre_usuario = 'mozo'", nombre, usuario);
    }

    private Datos crearCuentaConComanda() {
        Long cuenta = abrirCuenta();
        Long hamburguesa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Hamburguesa completa'", Long.class);
        Long gaseosa = jdbc.queryForObject("SELECT id FROM productos WHERE nombre = 'Gaseosa'", Long.class);
        ResponseEntity<String> respuesta = post("/cuentas/" + cuenta + "/comandas", token("mozo"),
                Map.of("items", List.of(Map.of("productoId", hamburguesa, "cantidad", 2, "observacion", "sin cebolla"),
                        Map.of("productoId", gaseosa, "cantidad", 1))));
        assertThat(respuesta.getStatusCode().value()).isEqualTo(201);
        return new Datos(cuenta, JsonPath.<Number>read(respuesta.getBody(), "$.id").longValue(),
                JsonPath.<Number>read(respuesta.getBody(), "$.items[0].id").longValue());
    }

    private Long abrirCuenta() {
        Long mesa = jdbc.queryForObject("SELECT id FROM mesas WHERE numero = 7", Long.class);
        ResponseEntity<String> respuesta = post("/cuentas", token("mozo"), Map.of("mesaId", mesa));
        return JsonPath.<Number>read(respuesta.getBody(), "$.cuentaId").longValue();
    }

    private void prepararListo(Long itemId) {
        jdbc.update("UPDATE items_comanda SET estado = 'LISTO', fecha_preparacion = now() - interval '5 minutes', "
                + "preparado_por_id = " + COCINA + ", fecha_listo = now(), listo_por_id = " + COCINA
                + " WHERE id = ?", itemId);
    }

    private ResponseEntity<String> patch(Long itemId, String token, String estado) {
        return exchange("/preparacion/items/" + itemId + "/estado", HttpMethod.PATCH, token, Map.of("estado", estado));
    }

    private void assert409SinCodigo(ResponseEntity<String> respuesta) {
        assertThat(respuesta.getStatusCode().value()).isEqualTo(409);
        assertThat(respuesta.getBody()).doesNotContain("\"codigo\"");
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

    private record Datos(Long cuenta, Long comanda, Long itemCocina) {}
}
