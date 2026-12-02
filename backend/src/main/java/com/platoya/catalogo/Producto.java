package com.platoya.catalogo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.platoya.common.error.NegocioException;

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
@Table(name = "productos")
public class Producto {
    private static final String RN_BAJA_LOGICA = "RN-23";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "categoria_id", nullable = false)
    private Categoria categoria;

    @Column(nullable = false, length = 120)
    private String nombre;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal precio;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Destino destino;

    @Column(name = "fecha_baja")
    private OffsetDateTime fechaBaja;

    protected Producto() {}

    public Producto(Categoria categoria, String nombre, BigDecimal precio, Destino destino) {
        this.categoria = categoria;
        this.nombre = nombre;
        this.precio = precio;
        this.destino = destino;
    }

    public void modificar(Categoria categoria, String nombre, BigDecimal precio, Destino destino) {
        exigirActivo();
        this.categoria = categoria;
        this.nombre = nombre;
        this.precio = precio;
        this.destino = destino;
    }

    public void darDeBaja(OffsetDateTime fecha) {
        exigirActivo();
        fechaBaja = fecha;
    }

    public void reactivar() {
        if (estaActivo()) throw new NegocioException(RN_BAJA_LOGICA, "El producto ya está activo.");
        fechaBaja = null;
    }

    private void exigirActivo() {
        if (!estaActivo()) throw new NegocioException(RN_BAJA_LOGICA, "El producto está dado de baja. Reactivalo para modificarlo.");
    }

    public Long getId() { return id; }
    public Categoria getCategoria() { return categoria; }
    public String getNombre() { return nombre; }
    public BigDecimal getPrecio() { return precio; }
    public Destino getDestino() { return destino; }
    public Destino getDestinoEfectivo() { return destino == null ? categoria.getDestino() : destino; }
    public OffsetDateTime getFechaBaja() { return fechaBaja; }
    public boolean estaActivo() { return fechaBaja == null; }
}
