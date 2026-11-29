package com.platoya.catalogo;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.platoya.common.error.NegocioException;
import com.platoya.common.error.RecursoNoEncontradoException;

@Service
@Transactional
public class CategoriaService {
    private static final String RESTRICCION_NOMBRE = "uq_categorias_nombre";
    private final CategoriaRepository categorias;

    public CategoriaService(CategoriaRepository categorias) { this.categorias = categorias; }

    @Transactional(readOnly = true)
    public List<CategoriaResponse> listar(boolean incluirBajas) {
        return (incluirBajas ? categorias.findAllByOrderByNombreAsc() : categorias.findByFechaBajaIsNullOrderByNombreAsc())
                .stream().map(CategoriaResponse::de).toList();
    }

    public CategoriaResponse crear(CategoriaRequest request) {
        return guardar(new Categoria(request.nombre(), request.destino()));
    }

    public CategoriaResponse modificar(Long id, CategoriaRequest request) {
        Categoria categoria = buscar(id);
        categoria.modificar(request.nombre(), request.destino());
        return guardar(categoria);
    }

    public void darDeBaja(Long id) { buscar(id).darDeBaja(ahora()); }

    public CategoriaResponse reactivar(Long id) {
        Categoria categoria = buscar(id);
        categoria.reactivar();
        return CategoriaResponse.de(categoria);
    }

    private CategoriaResponse guardar(Categoria categoria) {
        try {
            return CategoriaResponse.de(categorias.saveAndFlush(categoria));
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violacion
                    && RESTRICCION_NOMBRE.equals(violacion.getConstraintName())) {
                throw new NegocioException(null, "Ya existe una categoría con ese nombre. Si está dada de baja, podés reactivarla.");
            }
            throw ex;
        }
    }

    private Categoria buscar(Long id) {
        return categorias.findByIdParaActualizar(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("La categoría no existe."));
    }

    private static OffsetDateTime ahora() { return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS); }
}
