package com.platoya.cuentas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.platoya.common.error.NegocioException;

class CuentaTest {

    private static final OffsetDateTime APERTURA = OffsetDateTime.parse("2026-12-03T20:00:00-03:00");
    private static final OffsetDateTime PEDIDA = OffsetDateTime.parse("2026-12-03T21:00:00-03:00");
    private static final OffsetDateTime PAGO = OffsetDateTime.parse("2026-12-03T21:03:00-03:00");

    @Test
    void registrarConsumo_abierta_sigueAbierta() {
        Cuenta cuenta = Cuenta.abrir(null, null, APERTURA);

        cuenta.registrarConsumo();

        assertThat(cuenta.getEstado()).isEqualTo(EstadoCuenta.ABIERTA);
        assertThat(cuenta.getFechaCuentaPedida()).isNull();
    }

    @Test
    void registrarConsumo_cuentaPedida_vuelveAAbiertaYConservaFecha() {
        Cuenta cuenta = Cuenta.abrir(null, null, APERTURA);
        cuenta.pedir(PEDIDA);

        cuenta.registrarConsumo();

        assertThat(cuenta.getEstado()).isEqualTo(EstadoCuenta.ABIERTA);
        assertThat(cuenta.getFechaCuentaPedida()).isEqualTo(PEDIDA);
    }

    @Test
    void registrarConsumo_pagada_lanzaRN04() {
        Cuenta cuenta = Cuenta.abrir(null, null, APERTURA);
        ReflectionTestUtils.setField(cuenta, "estado", EstadoCuenta.PAGADA);

        assertThatThrownBy(cuenta::registrarConsumo)
                .isInstanceOf(NegocioException.class)
                .hasMessage("La cuenta ya está pagada. Abrí una cuenta nueva para la mesa.")
                .extracting("codigo").isEqualTo("RN-04");
        assertThat(cuenta.getEstado()).isEqualTo(EstadoCuenta.PAGADA);
    }

    @Test
    void registrarConsumo_anulada_lanza409SinCodigo() {
        Cuenta cuenta = Cuenta.abrir(null, null, APERTURA);
        cuenta.anular(null, "Apertura por error", PEDIDA);

        assertThatThrownBy(cuenta::registrarConsumo)
                .isInstanceOf(NegocioException.class)
                .hasMessage("No se pueden cargar comandas en una cuenta anulada.")
                .extracting("codigo").isNull();
        assertThat(cuenta.getEstado()).isEqualTo(EstadoCuenta.ANULADA);
    }

    @Test
    void pagar_cuentaPedida_pasaAPagadaConFechaCierre() {
        Cuenta cuenta = Cuenta.abrir(null, null, APERTURA);
        cuenta.pedir(PEDIDA);

        cuenta.pagar(PAGO);

        assertThat(cuenta.getEstado()).isEqualTo(EstadoCuenta.PAGADA);
        assertThat(cuenta.getFechaCierre()).isEqualTo(PAGO);
        assertThat(cuenta.getFechaCuentaPedida()).isEqualTo(PEDIDA);
    }

    @Test
    void pagar_pagada_lanzaRN26() {
        Cuenta cuenta = Cuenta.abrir(null, null, APERTURA);
        cuenta.pedir(PEDIDA);
        cuenta.pagar(PAGO);

        assertThatThrownBy(() -> cuenta.pagar(PAGO.plusMinutes(1)))
                .isInstanceOf(NegocioException.class)
                .hasMessage("La cuenta ya tiene un pago registrado.")
                .extracting("codigo").isEqualTo("RN-26");
        assertThat(cuenta.getEstado()).isEqualTo(EstadoCuenta.PAGADA);
        assertThat(cuenta.getFechaCierre()).isEqualTo(PAGO);
    }

    @Test
    void pagar_abierta_lanza409SinCodigo() {
        Cuenta cuenta = Cuenta.abrir(null, null, APERTURA);

        assertThatThrownBy(() -> cuenta.pagar(PAGO))
                .isInstanceOf(NegocioException.class)
                .hasMessage("Solo se puede registrar el pago de una cuenta pedida.")
                .extracting("codigo").isNull();
        assertThat(cuenta.getEstado()).isEqualTo(EstadoCuenta.ABIERTA);
        assertThat(cuenta.getFechaCierre()).isNull();
    }

    @Test
    void pagar_anulada_lanza409SinCodigo() {
        Cuenta cuenta = Cuenta.abrir(null, null, APERTURA);
        cuenta.anular(null, "Apertura por error", PEDIDA);

        assertThatThrownBy(() -> cuenta.pagar(PAGO))
                .isInstanceOf(NegocioException.class)
                .hasMessage("No se puede pagar una cuenta anulada.")
                .extracting("codigo").isNull();
        assertThat(cuenta.getEstado()).isEqualTo(EstadoCuenta.ANULADA);
        assertThat(cuenta.getFechaCierre()).isEqualTo(PEDIDA);
    }
}
