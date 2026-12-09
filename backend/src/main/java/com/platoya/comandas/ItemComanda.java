package com.platoya.comandas;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.platoya.catalogo.Destino;
import com.platoya.catalogo.Producto;
import com.platoya.common.error.NegocioException;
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
@Table(name = "items_comanda")
public class ItemComanda {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "comanda_id", nullable = false)
    private Comanda comanda;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "producto_id", nullable = false)
    private Producto producto;

    @Column(name = "nombre_producto", nullable = false, length = 120)
    private String nombreProducto;

    @Column(name = "precio_unitario", nullable = false, precision = 12, scale = 2)
    private BigDecimal precioUnitario;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Destino destino;

    @Column(nullable = false)
    private Integer cantidad;

    @Column(length = 255)
    private String observacion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private EstadoItem estado;

    @Column(name = "fecha_preparacion")
    private OffsetDateTime fechaPreparacion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "preparado_por_id")
    private Usuario preparadoPor;

    @Column(name = "fecha_listo")
    private OffsetDateTime fechaListo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "listo_por_id")
    private Usuario listoPor;

    @Column(name = "fecha_entrega")
    private OffsetDateTime fechaEntrega;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "entregado_por_id")
    private Usuario entregadoPor;

    @Column(name = "fecha_anulacion")
    private OffsetDateTime fechaAnulacion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "anulado_por_id")
    private Usuario anuladoPor;

    @Column(name = "motivo_anulacion", length = 255)
    private String motivoAnulacion;

    @Column(nullable = false)
    private boolean merma;

    protected ItemComanda() {
    }

    public static ItemComanda pendiente(Comanda comanda, Producto producto, int cantidad, String observacion) {
        ItemComanda item = new ItemComanda();
        item.comanda = comanda;
        item.producto = producto;
        item.nombreProducto = producto.getNombre();
        item.precioUnitario = producto.getPrecio();
        item.destino = producto.getDestinoEfectivo();
        item.cantidad = cantidad;
        item.observacion = observacion;
        item.estado = EstadoItem.PENDIENTE;
        item.merma = false;
        return item;
    }

    public void iniciarPreparacion(Usuario responsable, OffsetDateTime fecha) {
        if (estado != EstadoItem.PENDIENTE) {
            throw new NegocioException(null, "Solo se puede comenzar un ítem pendiente.");
        }
        estado = EstadoItem.EN_PREPARACION;
        fechaPreparacion = fecha;
        preparadoPor = responsable;
    }

    public void marcarListo(Usuario responsable, OffsetDateTime fecha) {
        if (estado != EstadoItem.EN_PREPARACION) {
            throw new NegocioException(null, "Solo se puede marcar listo un ítem en preparación.");
        }
        estado = EstadoItem.LISTO;
        fechaListo = fecha;
        listoPor = responsable;
    }

    public void entregar(Usuario responsable, OffsetDateTime fecha) {
        if (estado != EstadoItem.LISTO) {
            throw new NegocioException(null, "Solo se puede entregar un ítem listo.");
        }
        estado = EstadoItem.ENTREGADO;
        fechaEntrega = fecha;
        entregadoPor = responsable;
    }

    public void anular(Usuario responsable, String motivo, OffsetDateTime fecha) {
        if (estado == EstadoItem.ANULADO) {
            throw new NegocioException(null, "El ítem ya está anulado.");
        }
        if (estado == EstadoItem.ENTREGADO) {
            throw new NegocioException("RN-20", "Un ítem entregado no se puede anular.");
        }
        // Se normaliza también acá y no solo en el DTO: un motivo en blanco violaría ck_items_motivo.
        String motivoNormalizado = motivo == null || motivo.isBlank() ? null : motivo.strip();
        boolean comenzado = fechaPreparacion != null;
        if (comenzado && motivoNormalizado == null) {
            throw new NegocioException("RN-17", "El motivo es obligatorio porque la preparación ya comenzó.");
        }
        estado = EstadoItem.ANULADO;
        fechaAnulacion = fecha;
        anuladoPor = responsable;
        motivoAnulacion = motivoNormalizado;
        merma = comenzado;
    }

    public Long getId() { return id; }
    public Comanda getComanda() { return comanda; }
    public Producto getProducto() { return producto; }
    public String getNombreProducto() { return nombreProducto; }
    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    public Destino getDestino() { return destino; }
    public Integer getCantidad() { return cantidad; }
    public String getObservacion() { return observacion; }
    public EstadoItem getEstado() { return estado; }
    public OffsetDateTime getFechaPreparacion() { return fechaPreparacion; }
    public Usuario getPreparadoPor() { return preparadoPor; }
    public OffsetDateTime getFechaListo() { return fechaListo; }
    public Usuario getListoPor() { return listoPor; }
    public OffsetDateTime getFechaEntrega() { return fechaEntrega; }
    public Usuario getEntregadoPor() { return entregadoPor; }
    public OffsetDateTime getFechaAnulacion() { return fechaAnulacion; }
    public Usuario getAnuladoPor() { return anuladoPor; }
    public String getMotivoAnulacion() { return motivoAnulacion; }
    public boolean isMerma() { return merma; }
}
