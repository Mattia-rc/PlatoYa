package com.platoya.cuentas;

import java.time.OffsetDateTime;

import com.platoya.common.error.NegocioException;
import com.platoya.mesas.Mesa;
import com.platoya.usuarios.Usuario;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "cuentas")
public class Cuenta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mesa_id", nullable = false)
    private Mesa mesa;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mozo_apertura_id", nullable = false)
    private Usuario mozoApertura;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private EstadoCuenta estado;

    @Column(name = "fecha_apertura", nullable = false)
    private OffsetDateTime fechaApertura;

    @Column(name = "fecha_cuenta_pedida")
    private OffsetDateTime fechaCuentaPedida;

    @Column(name = "fecha_cierre")
    private OffsetDateTime fechaCierre;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "anulada_por_id")
    private Usuario anuladaPor;

    @Column(name = "motivo_anulacion", length = 255)
    private String motivoAnulacion;

    protected Cuenta() {
    }

    public static Cuenta abrir(Mesa mesa, Usuario mozo, OffsetDateTime fecha) {
        Cuenta cuenta = new Cuenta();
        cuenta.mesa = mesa;
        cuenta.mozoApertura = mozo;
        cuenta.estado = EstadoCuenta.ABIERTA;
        cuenta.fechaApertura = fecha;
        return cuenta;
    }

    public void pedir(OffsetDateTime fecha) {
        if (estado != EstadoCuenta.ABIERTA) {
            throw new NegocioException(null, "Solo se puede solicitar una cuenta abierta.");
        }
        estado = EstadoCuenta.CUENTA_PEDIDA;
        fechaCuentaPedida = fecha;
    }

    public void registrarConsumo() {
        switch (estado) {
            case ABIERTA -> { }
            case CUENTA_PEDIDA -> estado = EstadoCuenta.ABIERTA;
            case PAGADA -> throw new NegocioException("RN-04",
                    "La cuenta ya está pagada. Abrí una cuenta nueva para la mesa.");
            case ANULADA -> throw new NegocioException(null, "No se pueden cargar comandas en una cuenta anulada.");
        }
    }

    public void pagar(OffsetDateTime fecha) {
        switch (estado) {
            case CUENTA_PEDIDA -> {
                estado = EstadoCuenta.PAGADA;
                fechaCierre = fecha;
            }
            case PAGADA -> throw new NegocioException("RN-26", "La cuenta ya tiene un pago registrado.");
            case ABIERTA -> throw new NegocioException(null, "Solo se puede registrar el pago de una cuenta pedida.");
            case ANULADA -> throw new NegocioException(null, "No se puede pagar una cuenta anulada.");
        }
    }

    public void anular(Usuario responsable, String motivo, OffsetDateTime fecha) {
        validarActivaParaAnular();
        estado = EstadoCuenta.ANULADA;
        anuladaPor = responsable;
        motivoAnulacion = motivo;
        fechaCierre = fecha;
    }

    public void validarActivaParaAnular() {
        if (!EstadoCuenta.ACTIVAS.contains(estado)) {
            throw new NegocioException(null, "Solo se puede anular una cuenta activa.");
        }
    }

    public Long getId() { return id; }
    public Mesa getMesa() { return mesa; }
    public Usuario getMozoApertura() { return mozoApertura; }
    public EstadoCuenta getEstado() { return estado; }
    public OffsetDateTime getFechaApertura() { return fechaApertura; }
    public OffsetDateTime getFechaCuentaPedida() { return fechaCuentaPedida; }
    public OffsetDateTime getFechaCierre() { return fechaCierre; }
    public Usuario getAnuladaPor() { return anuladaPor; }
    public String getMotivoAnulacion() { return motivoAnulacion; }
}
