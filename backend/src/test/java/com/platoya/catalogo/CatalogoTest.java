package com.platoya.catalogo;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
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
class CatalogoTest {
    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper objectMapper;

    @AfterEach
    void restaurar() {
        jdbc.update("DELETE FROM productos WHERE id > 4");
        jdbc.update("DELETE FROM categorias WHERE id > 2");
        jdbc.update("UPDATE categorias SET nombre = CASE id WHEN 1 THEN 'Bebidas' ELSE 'Comidas' END, destino = CASE id WHEN 1 THEN 'BARRA' ELSE 'COCINA' END, fecha_baja = NULL WHERE id IN (1,2)");
        jdbc.update("UPDATE productos SET fecha_baja = NULL, destino = NULL WHERE id BETWEEN 1 AND 4");
    }

    @Test
    void categoria_abmCompletoYBajaLogica() throws Exception {
        String admin = token("admin");
        String respuesta = enviar(post("/categorias"), admin, Map.of("nombre", "Postres", "destino", "COCINA"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.nombre").value("Postres"))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(respuesta, "$.id")).longValue();
        enviar(put("/categorias/" + id), admin, Map.of("nombre", "Dulces", "destino", "BARRA"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.destino").value("BARRA"));
        enviar(delete("/categorias/" + id), admin, null).andExpect(status().isNoContent());
        enviar(get("/categorias?incluirBajas=true"), admin, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + id + ")].fechaBaja[0]").value(notNullValue()));
        enviar(post("/categorias/" + id + "/reactivar"), admin, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.fechaBaja").value(nullValue()));
    }

    @Test
    void categoria_repetidaEInvalidos() throws Exception {
        enviar(post("/categorias"), token("admin"), Map.of("nombre", "Bebidas", "destino", "BARRA"))
                .andExpect(status().isConflict());
        enviar(post("/categorias"), token("admin"), Map.of("nombre", " "))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detalles.nombre").exists())
                .andExpect(jsonPath("$.detalles.destino").exists());
    }

    @Test
    void producto_destinoEfectivoYAbm() throws Exception {
        String admin = token("admin");
        String respuesta = enviar(post("/productos"), admin, producto("Agua", 1200, null, 1))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.destino").value("BARRA"))
                .andExpect(jsonPath("$.destinoPropio").value(nullValue())).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(respuesta, "$.id")).longValue();
        enviar(put("/productos/" + id), admin, producto("Agua saborizada", 1500, "COCINA", 1))
                .andExpect(status().isOk()).andExpect(jsonPath("$.destino").value("COCINA"));
        enviar(delete("/productos/" + id), admin, null).andExpect(status().isNoContent());
        enviar(post("/productos/" + id + "/reactivar"), admin, null).andExpect(status().isOk());
    }

    @Test
    void mozo_soloVeProductosDisponiblesDeCategoriasActivas() throws Exception {
        enviar(delete("/productos/1"), token("admin"), null).andExpect(status().isNoContent());
        enviar(delete("/categorias/2"), token("admin"), null).andExpect(status().isNoContent());
        enviar(get("/productos?incluirBajas=true"), token("mozo"), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].nombre").value("Gaseosa"));
        enviar(get("/productos?incluirBajas=true"), token("admin"), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(4)));
    }

    @Test
    void producto_categoriaInexistenteODadaDeBaja() throws Exception {
        String admin = token("admin");
        enviar(post("/productos"), admin, producto("Agua", 1000, null, 999999))
                .andExpect(status().isNotFound());
        enviar(delete("/categorias/1"), admin, null).andExpect(status().isNoContent());
        enviar(post("/productos"), admin, producto("Agua", 1000, null, 1))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RN-23"));
    }

    @Test
    void registrosDadosDeBajaNoSeModificanYProductoNoSeReactivaSinCategoriaActiva() throws Exception {
        String admin = token("admin");

        enviar(delete("/categorias/1"), admin, null).andExpect(status().isNoContent());
        enviar(put("/categorias/1"), admin, Map.of("nombre", "Bebidas frías", "destino", "BARRA"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RN-23"));

        enviar(delete("/productos/1"), admin, null).andExpect(status().isNoContent());
        enviar(put("/productos/1"), admin, producto("Cerveza", 7000, null, 2))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RN-23"));
        enviar(post("/productos/1/reactivar"), admin, null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RN-23"));
    }

    @Test
    void validacionesProducto() throws Exception {
        enviar(post("/productos"), token("admin"), Map.of("categoriaId", 1, "nombre", " ", "precio", -1))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detalles.nombre").exists())
                .andExpect(jsonPath("$.detalles.precio").exists());
    }

    @Test
    void permisos() throws Exception {
        String mozo = token("mozo");
        enviar(get("/productos"), mozo, null).andExpect(status().isOk());
        enviar(get("/categorias"), mozo, null).andExpect(status().isForbidden());
        for (ResultActions resultado : List.of(
                enviar(post("/productos"), mozo, producto("Agua", 1000, null, 1)),
                enviar(delete("/productos/1"), mozo, null))) resultado.andExpect(status().isForbidden());
        enviar(get("/productos"), null, null).andExpect(status().isUnauthorized());
    }

    private String token(String usuario) throws Exception {
        String respuesta = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("usuario", usuario, "contrasena", "1234"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(respuesta, "$.token");
    }

    private ResultActions enviar(MockHttpServletRequestBuilder pedido, String token, Map<String, ?> cuerpo) throws Exception {
        if (token != null) pedido.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (cuerpo != null) pedido.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(cuerpo));
        return mvc.perform(pedido);
    }

    private static Map<String, Object> producto(String nombre, double precio, String destino, long categoriaId) {
        Map<String, Object> cuerpo = new java.util.HashMap<>();
        cuerpo.put("nombre", nombre); cuerpo.put("precio", precio); cuerpo.put("categoriaId", categoriaId); cuerpo.put("destino", destino);
        return cuerpo;
    }
}
