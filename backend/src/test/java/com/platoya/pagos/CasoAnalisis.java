package com.platoya.pagos;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jayway.jsonpath.JsonPath;
import com.platoya.comandas.EstadoItem;

/**
 * Arma la cuenta del caso §5 en la Mesa 7: Comanda 1 con Cerveza (pinta) x2, Gaseosa x1, Hamburguesa completa x2 y
 * Hamburguesa completa x1 "sin cebolla"; Comanda 2 con Cerveza (pinta) x1 y Porción de papas x1. Las comandas se
 * envían por la API y los estados se llevan por SQL con fechas de la JVM.
 */
final class CasoAnalisis {

    private final TestRestTemplate rest;
    private final JdbcTemplate jdbc;
    private final Map<String, String> tokens = new HashMap<>();
    private final OffsetDateTime base = OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS).minusMinutes(30);

    CasoAnalisis(TestRestTemplate rest, JdbcTemplate jdbc) {
        this.rest = rest;
        this.jdbc = jdbc;
    }

    /**
     * Todos los ítems quedan ENTREGADO salvo las papas, que quedan en {@code estadoPapas}. Con ANULADO, las papas
     * pasan a EN_PREPARACION y el mozo las anula por la API con "cliente desiste" (merma): el total da $65.000.
     */
    Caso armar(EstadoItem estadoPapas, boolean pedir) {
        Long mesa = idMesa(7);
        Long cuenta = abrirCuenta(7);
        List<Long> c1 = enviarComanda(cuenta, List.of(
                linea("Cerveza (pinta)", 2, null), linea("Gaseosa", 1, null),
                linea("Hamburguesa completa", 2, null), linea("Hamburguesa completa", 1, "sin cebolla")));
        List<Long> c2 = enviarComanda(cuenta, List.of(linea("Cerveza (pinta)", 1, null),
                linea("Porción de papas", 1, null)));
        Caso caso = new Caso(cuenta, mesa, c1.get(0), c1.get(1), c1.get(2), c1.get(3), c2.get(0), c2.get(1));
        for (Long item : List.of(caso.cervezas(), caso.gaseosa(), caso.hamburguesas(), caso.sinCebolla(),
                caso.cerveza())) {
            llevarA(item, EstadoItem.ENTREGADO);
        }
        if (estadoPapas == EstadoItem.ANULADO) {
            llevarA(caso.papas(), EstadoItem.EN_PREPARACION);
            ResponseEntity<String> anulacion = post("/items/" + caso.papas() + "/anular", token("mozo"),
                    "{\"motivo\": \"cliente desiste\"}");
            assertThat(anulacion.getStatusCode().value()).isEqualTo(200);
        } else {
            llevarA(caso.papas(), estadoPapas);
        }
        if (pedir) {
            pedir(cuenta);
        }
        return caso;
    }

    Long abrirCuenta(int numeroMesa) {
        ResponseEntity<String> respuesta = post("/cuentas", token("mozo"), Map.of("mesaId", idMesa(numeroMesa)));
        assertThat(respuesta.getStatusCode().value()).isEqualTo(201);
        return JsonPath.<Number>read(respuesta.getBody(), "$.cuentaId").longValue();
    }

    void pedir(Long cuenta) {
        assertThat(post("/cuentas/" + cuenta + "/pedir", token("mozo"), null).getStatusCode().value())
                .isEqualTo(200);
    }

    List<Long> enviarComanda(Long cuenta, List<Map<String, Object>> lineas) {
        ResponseEntity<String> respuesta = post("/cuentas/" + cuenta + "/comandas", token("mozo"),
                Map.of("items", lineas));
        assertThat(respuesta.getStatusCode().value()).isEqualTo(201);
        List<Number> ids = JsonPath.read(respuesta.getBody(), "$.items[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    Map<String, Object> linea(String producto, int cantidad, String observacion) {
        Map<String, Object> linea = new HashMap<>();
        linea.put("productoId", jdbc.queryForObject("SELECT id FROM productos WHERE nombre = ?", Long.class,
                producto));
        linea.put("cantidad", cantidad);
        linea.put("observacion", observacion);
        return linea;
    }

    /**
     * Fija el estado, las tres fechas del ítem y sus usuarios (el de su sector y el mozo), respetando
     * ck_items_fechas_estado, ck_items_orden_fechas y los CHECK de responsables de V3.
     */
    void llevarA(Long item, EstadoItem estado) {
        if (estado == EstadoItem.ANULADO) {
            throw new IllegalArgumentException("Las anulaciones se hacen por la API.");
        }
        OffsetDateTime preparacion = estado == EstadoItem.PENDIENTE ? null : base.plusMinutes(1);
        OffsetDateTime listo = estado == EstadoItem.LISTO || estado == EstadoItem.ENTREGADO
                ? base.plusMinutes(2) : null;
        OffsetDateTime entrega = estado == EstadoItem.ENTREGADO ? base.plusMinutes(3) : null;
        String sector = jdbc.queryForObject("SELECT lower(destino) FROM items_comanda WHERE id = ?", String.class,
                item);
        jdbc.update("UPDATE items_comanda SET estado = ?, "
                + "fecha_preparacion = ?, preparado_por_id = (SELECT id FROM usuarios WHERE nombre_usuario = ?), "
                + "fecha_listo = ?, listo_por_id = (SELECT id FROM usuarios WHERE nombre_usuario = ?), "
                + "fecha_entrega = ?, entregado_por_id = (SELECT id FROM usuarios WHERE nombre_usuario = ?) "
                + "WHERE id = ?", estado.name(), preparacion, preparacion == null ? null : sector, listo,
                listo == null ? null : sector, entrega, entrega == null ? null : "mozo", item);
    }

    void limpiar() {
        jdbc.update("DELETE FROM pagos");
        jdbc.update("DELETE FROM items_comanda");
        jdbc.update("DELETE FROM comandas");
        jdbc.update("DELETE FROM cuentas");
        jdbc.update("UPDATE mesas SET estado = 'LIBRE', fecha_baja = NULL WHERE numero BETWEEN 1 AND 8");
        jdbc.update("UPDATE productos SET fecha_baja = NULL, destino = NULL, precio = CASE id WHEN 1 THEN 6500 "
                + "WHEN 2 THEN 3500 WHEN 3 THEN 14000 ELSE 7000 END WHERE id BETWEEN 1 AND 4");
    }

    Long idMesa(int numero) {
        return jdbc.queryForObject("SELECT id FROM mesas WHERE numero = ?", Long.class, numero);
    }

    Long idUsuario(String usuario) {
        return jdbc.queryForObject("SELECT id FROM usuarios WHERE nombre_usuario = ?", Long.class, usuario);
    }

    String estadoCuenta(Long cuenta) {
        return jdbc.queryForObject("SELECT estado FROM cuentas WHERE id = ?", String.class, cuenta);
    }

    int pagos(Long cuenta) {
        return jdbc.queryForObject("SELECT count(*) FROM pagos WHERE cuenta_id = ?", Integer.class, cuenta);
    }

    /** Lee un número del JSON como BigDecimal, para compararlo por valor. */
    static BigDecimal monto(String json, String ruta) {
        return new BigDecimal(String.valueOf(JsonPath.<Object>read(json, ruta)));
    }

    ResponseEntity<String> get(String url, String token) {
        return exchange(url, HttpMethod.GET, token, null);
    }

    ResponseEntity<String> post(String url, String token, Object body) {
        return exchange(url, HttpMethod.POST, token, body);
    }

    ResponseEntity<String> exchange(String url, HttpMethod method, String token, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        return rest.exchange(url, method, new HttpEntity<>(body, headers), String.class);
    }

    String token(String usuario) {
        return tokens.computeIfAbsent(usuario, u -> {
            ResponseEntity<String> respuesta = post("/auth/login", null, Map.of("usuario", u, "contrasena", "1234"));
            assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
            return JsonPath.read(respuesta.getBody(), "$.token");
        });
    }

    record Caso(Long cuenta, Long mesa, Long cervezas, Long gaseosa, Long hamburguesas, Long sinCebolla,
            Long cerveza, Long papas) {

        List<Long> items() {
            return List.of(cervezas, gaseosa, hamburguesas, sinCebolla, cerveza, papas);
        }
    }
}
