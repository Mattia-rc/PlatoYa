package com.platoya.comandas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.platoya.catalogo.Categoria;
import com.platoya.catalogo.Destino;
import com.platoya.catalogo.Producto;
import com.platoya.common.error.NegocioException;
import com.platoya.usuarios.Rol;
import com.platoya.usuarios.Usuario;

class ItemComandaTest {

    private static final OffsetDateTime PREPARACION = OffsetDateTime.parse("2026-12-08T21:42:00-03:00");
    private static final OffsetDateTime LISTO = OffsetDateTime.parse("2026-12-08T21:50:00-03:00");
    private static final OffsetDateTime ENTREGA = OffsetDateTime.parse("2026-12-08T21:52:00-03:00");
    private static final OffsetDateTime ANULACION = OffsetDateTime.parse("2026-12-08T21:55:00-03:00");

    private final Usuario mozo = new Usuario("Mozo de prueba", "mozo", "hash", Rol.MOZO);
    private final Usuario cocina = new Usuario("Cocina de prueba", "cocina", "hash", Rol.COCINA);

    @Test
    void transiciones_guardanResponsableYFecha() {
        Usuario barra = new Usuario("Barra de prueba", "barra", "hash", Rol.BARRA);
        ItemComanda item = itemEn(EstadoItem.PENDIENTE);

        item.iniciarPreparacion(cocina, PREPARACION);
        item.marcarListo(barra, LISTO);
        item.entregar(mozo, ENTREGA);

        assertThat(item.getEstado()).isEqualTo(EstadoItem.ENTREGADO);
        assertThat(item.getFechaPreparacion()).isEqualTo(PREPARACION);
        assertThat(item.getPreparadoPor()).isSameAs(cocina);
        assertThat(item.getFechaListo()).isEqualTo(LISTO);
        assertThat(item.getListoPor()).isSameAs(barra);
        assertThat(item.getFechaEntrega()).isEqualTo(ENTREGA);
        assertThat(item.getEntregadoPor()).isSameAs(mozo);
    }

    @Test
    void anular_conservaResponsablesPrevios() {
        ItemComanda item = itemEn(EstadoItem.LISTO);
        Usuario admin = new Usuario("Administrador", "admin", "hash", Rol.ADMIN);

        item.anular(admin, "se quemó al emplatar", ANULACION);

        assertThat(item.getEstado()).isEqualTo(EstadoItem.ANULADO);
        assertThat(item.getPreparadoPor()).isSameAs(cocina);
        assertThat(item.getListoPor()).isSameAs(cocina);
        assertThat(item.getEntregadoPor()).isNull();
        assertThat(item.getAnuladoPor()).isSameAs(admin);
    }

    @Test
    void anular_pendienteSinMotivoQuedaAnuladoSinMerma() {
        ItemComanda item = itemEn(EstadoItem.PENDIENTE);

        item.anular(mozo, null, ANULACION);

        assertThat(item.getEstado()).isEqualTo(EstadoItem.ANULADO);
        assertThat(item.getFechaAnulacion()).isEqualTo(ANULACION);
        assertThat(item.getAnuladoPor()).isSameAs(mozo);
        assertThat(item.getMotivoAnulacion()).isNull();
        assertThat(item.isMerma()).isFalse();
        assertThat(item.getFechaPreparacion()).isNull();
    }

    @Test
    void anular_pendienteConMotivoGuardaElMotivoSinMerma() {
        ItemComanda item = itemEn(EstadoItem.PENDIENTE);

        item.anular(mozo, "cliente desiste", ANULACION);

        assertThat(item.getEstado()).isEqualTo(EstadoItem.ANULADO);
        assertThat(item.getMotivoAnulacion()).isEqualTo("cliente desiste");
        assertThat(item.isMerma()).isFalse();
    }

    @Test
    void anular_pendienteConMotivoEnBlancoGuardaNull() {
        ItemComanda item = itemEn(EstadoItem.PENDIENTE);

        item.anular(mozo, "   ", ANULACION);

        assertThat(item.getEstado()).isEqualTo(EstadoItem.ANULADO);
        assertThat(item.getMotivoAnulacion()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = EstadoItem.class, names = {"EN_PREPARACION", "LISTO"})
    void anular_comenzadoConMotivoEnBlancoLanzaRN17YNoCambia(EstadoItem estado) {
        ItemComanda item = itemEn(estado);

        assertThatThrownBy(() -> item.anular(mozo, "   ", ANULACION))
                .isInstanceOf(NegocioException.class)
                .extracting("codigo").isEqualTo("RN-17");
        assertThat(item.getEstado()).isEqualTo(estado);
        assertThat(item.getMotivoAnulacion()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = EstadoItem.class, names = {"EN_PREPARACION", "LISTO"})
    void anular_comenzadoSinMotivoLanzaRN17YNoCambia(EstadoItem estado) {
        ItemComanda item = itemEn(estado);

        assertThatThrownBy(() -> item.anular(mozo, null, ANULACION))
                .isInstanceOf(NegocioException.class)
                .hasMessage("El motivo es obligatorio porque la preparación ya comenzó.")
                .extracting("codigo").isEqualTo("RN-17");
        assertThat(item.getEstado()).isEqualTo(estado);
        assertThat(item.getFechaAnulacion()).isNull();
        assertThat(item.getAnuladoPor()).isNull();
        assertThat(item.isMerma()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = EstadoItem.class, names = {"EN_PREPARACION", "LISTO"})
    void anular_comenzadoConMotivoRegistraMermaYConservaFechas(EstadoItem estado) {
        ItemComanda item = itemEn(estado);
        OffsetDateTime listo = item.getFechaListo();
        OffsetDateTime entrega = item.getFechaEntrega();

        item.anular(mozo, "plato devuelto", ANULACION);

        assertThat(item.getEstado()).isEqualTo(EstadoItem.ANULADO);
        assertThat(item.isMerma()).isTrue();
        assertThat(item.getMotivoAnulacion()).isEqualTo("plato devuelto");
        assertThat(item.getFechaPreparacion()).isEqualTo(PREPARACION);
        assertThat(item.getFechaListo()).isEqualTo(listo);
        assertThat(item.getFechaEntrega()).isEqualTo(entrega);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "reclamo del cliente")
    void anular_entregadoLanzaRN20YNoCambia(String motivo) {
        ItemComanda item = itemEn(EstadoItem.ENTREGADO);
        Usuario admin = new Usuario("Administrador", "admin", "hash", Rol.ADMIN);

        assertThatThrownBy(() -> item.anular(admin, motivo, ANULACION))
                .isInstanceOf(NegocioException.class)
                .hasMessage("Un ítem entregado no se puede anular.")
                .extracting("codigo").isEqualTo("RN-20");
        assertThat(item.getEstado()).isEqualTo(EstadoItem.ENTREGADO);
        assertThat(item.getFechaAnulacion()).isNull();
        assertThat(item.getAnuladoPor()).isNull();
        assertThat(item.getMotivoAnulacion()).isNull();
        assertThat(item.isMerma()).isFalse();
    }

    @Test
    void anular_anuladoLanza409SinCodigoYConservaLaPrimeraAnulacion() {
        ItemComanda item = itemEn(EstadoItem.PENDIENTE);
        item.anular(mozo, "cliente desiste", ANULACION);
        Usuario admin = new Usuario("Administrador", "admin", "hash", Rol.ADMIN);

        assertThatThrownBy(() -> item.anular(admin, "otra vez", ANULACION.plusMinutes(1)))
                .isInstanceOf(NegocioException.class)
                .hasMessage("El ítem ya está anulado.")
                .extracting("codigo").isNull();
        assertThat(item.getAnuladoPor()).isSameAs(mozo);
        assertThat(item.getFechaAnulacion()).isEqualTo(ANULACION);
        assertThat(item.getMotivoAnulacion()).isEqualTo("cliente desiste");
    }

    private ItemComanda itemEn(EstadoItem estado) {
        Producto papas = new Producto(new Categoria("Minutas", Destino.COCINA), "Porción de papas",
                new BigDecimal("7000.00"), Destino.COCINA);
        ItemComanda item = ItemComanda.pendiente(null, papas, 1, null);
        if (estado == EstadoItem.PENDIENTE) return item;
        item.iniciarPreparacion(cocina, PREPARACION);
        if (estado == EstadoItem.EN_PREPARACION) return item;
        item.marcarListo(cocina, LISTO);
        if (estado == EstadoItem.LISTO) return item;
        item.entregar(mozo, ENTREGA);
        return item;
    }
}
