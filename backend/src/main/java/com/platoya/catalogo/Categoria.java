package com.platoya.catalogo;

import java.time.OffsetDateTime;

import com.platoya.common.error.NegocioException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "categorias")
public class Categoria {
    private static final String RN_BAJA_LOGICA = "RN-23";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 80)
    private String nombre;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Destino destino;

    @Column(name = "fecha_baja")
    private OffsetDateTime fechaBaja;

    protected Categoria() {}

    public Categoria(String nombre, Destino destino) {
        this.nombre = nombre;
        this.destino = destino;
    }

    public void modificar(String nombre, Destino destino) {
        exigirActiva();
        this.nombre = nombre;
        this.destino = destino;
    }

    public void darDeBaja(OffsetDateTime fecha) {
        exigirActiva();
        fechaBaja = fecha;
    }

    public void reactivar() {
        if (estaActiva()) throw new NegocioException(RN_BAJA_LOGICA, "La categoría ya está activa.");
        fechaBaja = null;
    }

    private void exigirActiva() {
        if (!estaActiva()) throw new NegocioException(RN_BAJA_LOGICA, "La categoría está dada de baja. Reactivala para modificarla.");
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public Destino getDestino() { return destino; }
    public OffsetDateTime getFechaBaja() { return fechaBaja; }
    public boolean estaActiva() { return fechaBaja == null; }
}
