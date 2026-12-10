package com.platoya.cuentas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
class CuentasTest {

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
        jdbc.update("UPDATE mesas SET estado = 'LIBRE', fecha_baja = NULL WHERE numero BETWEEN 1 AND 8");
    }

    @Test
    void listar_agregaCuentaActivaYRespetaBajasSegunRol() throws Exception {
        Long mesa1 = idMesa(1);
        Long cuenta = abrir(mesa1, "mozo");
        Long mesa8 = idMesa(8);
        jdbc.update("UPDATE mesas SET fecha_baja = now() WHERE id = ?", mesa8);

        enviar(get("/mesas?incluirBajas=true"), token("admin"), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(8)))
                .andExpect(jsonPath("$[0].cuentaId").value(cuenta))
                .andExpect(jsonPath("$[0].estadoCuenta").value("ABIERTA"))
                .andExpect(jsonPath("$[7].fechaBaja").value(notNullValue()));
        enviar(get("/mesas?incluirBajas=true"), token("mozo"), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(7)));
    }

    @Test
    void abrirCuenta_ocupaMesaYRegistraMozo() throws Exception {
        Long mesa = idMesa(1);
        enviar(post("/cuentas"), token("mozo"), Map.of("mesaId", mesa))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("OCUPADA"))
                .andExpect(jsonPath("$.cuentaId").value(notNullValue()))
                .andExpect(jsonPath("$.estadoCuenta").value("ABIERTA"));

        assertThat(jdbc.queryForObject("select u.nombre_usuario from cuentas c join usuarios u on u.id=c.mozo_apertura_id",
                String.class)).isEqualTo("mozo");
    }

    @Test
    void abrirCuentaEnMesaOcupadaSinCuenta_creaNuevaCuenta() throws Exception {
        Long mesa = idMesa(1);
        jdbc.update("UPDATE mesas SET estado='OCUPADA' WHERE id=?", mesa);
        enviar(post("/cuentas"), token("mozo"), Map.of("mesaId", mesa))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("OCUPADA"));
    }

    @Test
    void abrirCuentaConActiva_devuelveRN01() throws Exception {
        Long mesa = idMesa(1);
        abrir(mesa, "mozo");
        enviar(post("/cuentas"), token("admin"), Map.of("mesaId", mesa))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RN-01"));
    }

    @Test
    void abrirCuentaEnMesaDadaDeBaja_devuelveRN23() throws Exception {
        Long mesa = idMesa(1);
        jdbc.update("UPDATE mesas SET fecha_baja=now() WHERE id=?", mesa);
        enviar(post("/cuentas"), token("mozo"), Map.of("mesaId", mesa))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RN-23"));
    }

    @Test
    void abrirConMesaAusenteOInexistente_devuelve400O404() throws Exception {
        enviar(post("/cuentas"), token("mozo"), Map.of())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detalles.mesaId").exists());
        enviar(post("/cuentas"), token("mozo"), Map.of("mesaId", 999999))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.mensaje").value("La mesa no existe."));
    }

    @Test
    void pedirCuenta_cambiaEstadoYSegundaSolicitudFalla() throws Exception {
        Long cuenta = abrir(idMesa(1), "mozo");
        enviar(post("/cuentas/" + cuenta + "/pedir"), token("mozo"), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.estadoCuenta").value("CUENTA_PEDIDA"));
        assertThat(jdbc.queryForObject("SELECT fecha_cuenta_pedida IS NOT NULL FROM cuentas WHERE id=?",
                Boolean.class, cuenta)).isTrue();
        enviar(post("/cuentas/" + cuenta + "/pedir"), token("mozo"), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").doesNotExist());
    }

    @Test
    void anularCuenta_guardaAuditoriaYNoLiberaMesa() throws Exception {
        Long mesa = idMesa(1);
        Long cuenta = abrir(mesa, "mozo");
        enviar(post("/cuentas/" + cuenta + "/anular"), token("admin"), Map.of("motivo", "Apertura por error"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("OCUPADA"))
                .andExpect(jsonPath("$.cuentaId").value(nullValue()))
                .andExpect(jsonPath("$.estadoCuenta").value(nullValue()));

        Map<String, Object> fila = jdbc.queryForMap(
                "SELECT estado, motivo_anulacion, fecha_cierre, anulada_por_id FROM cuentas WHERE id=?", cuenta);
        assertThat(fila.get("estado")).isEqualTo("ANULADA");
        assertThat(fila.get("motivo_anulacion")).isEqualTo("Apertura por error");
        assertThat(fila.get("fecha_cierre")).isNotNull();
        assertThat(fila.get("anulada_por_id")).isNotNull();
    }

    @Test
    void anularValidaMotivoPermisoYConsumos() throws Exception {
        Long cuenta = abrir(idMesa(1), "mozo");
        enviar(post("/cuentas/" + cuenta + "/anular"), token("admin"), Map.of("motivo", " "))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detalles.motivo").exists());
        enviar(post("/cuentas/" + cuenta + "/anular"), token("mozo"), Map.of("motivo", "Error"))
                .andExpect(status().isForbidden());

        enviarComanda(cuenta, "Gaseosa");
        enviar(post("/cuentas/" + cuenta + "/anular"), token("admin"), Map.of("motivo", "Error"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RN-08"));
    }

    @Test
    void anularCuenta_conTodosLosItemsAnuladosQuedaAnulada() throws Exception {
        Long mesa = idMesa(1);
        Long cuenta = abrir(mesa, "mozo");
        List<Long> items = enviarComanda(cuenta, "Gaseosa", "Porción de papas");
        for (Long item : items) {
            enviar(post("/items/" + item + "/anular"), token("mozo"), Map.of()).andExpect(status().isOk());
        }

        enviar(post("/cuentas/" + cuenta + "/anular"), token("admin"), Map.of("motivo", "cliente se retiró"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("OCUPADA"))
                .andExpect(jsonPath("$.cuentaId").value(nullValue()));

        Map<String, Object> fila = jdbc.queryForMap(
                "SELECT estado, motivo_anulacion, fecha_cierre FROM cuentas WHERE id=?", cuenta);
        assertThat(fila.get("estado")).isEqualTo("ANULADA");
        assertThat(fila.get("motivo_anulacion")).isEqualTo("cliente se retiró");
        assertThat(fila.get("fecha_cierre")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT estado FROM mesas WHERE id=?", String.class, mesa))
                .isEqualTo("OCUPADA");
    }

    @Test
    void anularCuenta_conItemNoAnuladoDevuelveRN08() throws Exception {
        Long cuenta = abrir(idMesa(1), "mozo");
        List<Long> items = enviarComanda(cuenta, "Gaseosa", "Porción de papas");
        enviar(post("/items/" + items.get(1) + "/anular"), token("mozo"), Map.of()).andExpect(status().isOk());
        OffsetDateTime base = OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS).minusMinutes(10);
        jdbc.update("UPDATE items_comanda SET estado='ENTREGADO', "
                + "fecha_preparacion=?, preparado_por_id=(SELECT id FROM usuarios WHERE nombre_usuario='barra'), "
                + "fecha_listo=?, listo_por_id=(SELECT id FROM usuarios WHERE nombre_usuario='barra'), "
                + "fecha_entrega=?, entregado_por_id=(SELECT id FROM usuarios WHERE nombre_usuario='mozo') WHERE id=?",
                base.plusMinutes(1), base.plusMinutes(2), base.plusMinutes(3), items.get(0));
        Map<String, Object> antes = jdbc.queryForMap("SELECT * FROM cuentas WHERE id=?", cuenta);

        enviar(post("/cuentas/" + cuenta + "/anular"), token("admin"), Map.of("motivo", "error"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("RN-08"))
                .andExpect(jsonPath("$.mensaje").value("No se puede anular una cuenta con consumos sin anular."));

        assertThat(jdbc.queryForMap("SELECT * FROM cuentas WHERE id=?", cuenta)).isEqualTo(antes);
    }

    @Test
    void anularCuentaPagadaConComandas_priorizaValidacionDeEstado() throws Exception {
        Long cuenta = abrir(idMesa(1), "mozo");
        Long mozo = jdbc.queryForObject("SELECT id FROM usuarios WHERE nombre_usuario='mozo'", Long.class);
        jdbc.update("INSERT INTO comandas(cuenta_id, mozo_id, numero) VALUES (?, ?, 1)", cuenta, mozo);
        jdbc.update("UPDATE cuentas SET estado='PAGADA', fecha_cierre=now() WHERE id=?", cuenta);

        enviar(post("/cuentas/" + cuenta + "/anular"), token("admin"), Map.of("motivo", "Error"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value("Solo se puede anular una cuenta activa."))
                .andExpect(jsonPath("$.codigo").doesNotExist());
    }

    @Test
    void liberarMesaSinCuentaActiva_laDejaLibre() throws Exception {
        Long mesa = idMesa(1);
        Long cuenta = abrir(mesa, "mozo");
        enviar(post("/cuentas/" + cuenta + "/anular"), token("admin"), Map.of("motivo", "Error"))
                .andExpect(status().isOk());
        enviar(post("/mesas/" + mesa + "/liberar"), token("mozo"), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("LIBRE"));
    }

    @Test
    void liberarConCuentaActiva_devuelveRN06YLibreDevuelve409() throws Exception {
        Long mesa1 = idMesa(1);
        abrir(mesa1, "mozo");
        enviar(post("/mesas/" + mesa1 + "/liberar"), token("mozo"), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RN-06"));
        enviar(post("/mesas/" + idMesa(2) + "/liberar"), token("mozo"), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").doesNotExist());
    }

    @Test
    void resumen_calculaKpisSobreMesasActivas() throws Exception {
        abrir(idMesa(1), "mozo");
        Long pedida = abrir(idMesa(2), "mozo");
        enviar(post("/cuentas/" + pedida + "/pedir"), token("mozo"), null).andExpect(status().isOk());
        jdbc.update("UPDATE mesas SET fecha_baja=now() WHERE numero=8");

        enviar(get("/mesas/resumen"), token("mozo"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMesas").value(7))
                .andExpect(jsonPath("$.mesasLibres").value(5))
                .andExpect(jsonPath("$.mesasOcupadas").value(2))
                .andExpect(jsonPath("$.cuentasAbiertas").value(1))
                .andExpect(jsonPath("$.cuentasPedidas").value(1))
                .andExpect(jsonPath("$.ocupacionPorcentaje").value(29));
    }

    @ParameterizedTest
    @ValueSource(strings = { "cocina", "barra" })
    void rolesSinPermiso_reciben403(String usuario) throws Exception {
        String jwt = token(usuario);
        for (ResultActions resultado : List.of(
                enviar(get("/mesas"), jwt, null),
                enviar(get("/mesas/resumen"), jwt, null),
                enviar(post("/cuentas"), jwt, Map.of("mesaId", idMesa(1))),
                enviar(post("/mesas/1/liberar"), jwt, null))) {
            resultado.andExpect(status().isForbidden());
        }
    }

    @Test
    void sinToken_recibe401() throws Exception {
        for (ResultActions resultado : List.of(
                enviar(get("/mesas"), null, null),
                enviar(get("/mesas/resumen"), null, null),
                enviar(post("/cuentas"), null, Map.of("mesaId", idMesa(1))))) {
            resultado.andExpect(status().isUnauthorized());
        }
    }

    private Long abrir(Long mesaId, String usuario) throws Exception {
        String cuerpo = enviar(post("/cuentas"), token(usuario), Map.of("mesaId", mesaId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(cuerpo, "$.cuentaId")).longValue();
    }

    private List<Long> enviarComanda(Long cuenta, String... productos) throws Exception {
        List<Map<String, Object>> lineas = Arrays.stream(productos)
                .<Map<String, Object>>map(nombre -> Map.of("productoId",
                        jdbc.queryForObject("SELECT id FROM productos WHERE nombre=?", Long.class, nombre),
                        "cantidad", 1))
                .toList();
        String cuerpo = enviar(post("/cuentas/" + cuenta + "/comandas"), token("mozo"), Map.of("items", lineas))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(cuerpo, "$.items[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    private Long idMesa(int numero) {
        return jdbc.queryForObject("SELECT id FROM mesas WHERE numero=?", Long.class, numero);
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
