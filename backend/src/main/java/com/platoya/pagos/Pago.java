package com.platoya.pagos;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.platoya.cuentas.Cuenta;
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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "pagos")
public class Pago {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cuenta_id", nullable = false)
    private Cuenta cuenta;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "registrado_por_id", nullable = false)
    private Usuario registradoPor;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal monto;

    @Enumerated(EnumType.STRING)
    @Column(name = "medio_pago", nullable = false, length = 15)
    private MedioPago medioPago;

    @Column(name = "fecha_pago", nullable = false)
    private OffsetDateTime fechaPago;

    protected Pago() {
    }

    public static Pago registrar(Cuenta cuenta, Usuario registradoPor, BigDecimal monto, MedioPago medioPago,
            OffsetDateTime fecha) {
        Pago pago = new Pago();
        pago.cuenta = cuenta;
        pago.registradoPor = registradoPor;
        pago.monto = monto;
        pago.medioPago = medioPago;
        pago.fechaPago = fecha;
        return pago;
    }

    public Long getId() { return id; }
    public Cuenta getCuenta() { return cuenta; }
    public Usuario getRegistradoPor() { return registradoPor; }
    public BigDecimal getMonto() { return monto; }
    public MedioPago getMedioPago() { return medioPago; }
    public OffsetDateTime getFechaPago() { return fechaPago; }
}
