package pe.edu.utp.Grupo04.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pe.edu.utp.Grupo04.model.Orden;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Collection;
import java.util.Optional;

public interface OrdenRepository extends JpaRepository<Orden, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Orden> findLockedById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Orden> findLockedByIdAndSocioId(Long id, Long socioId);

    boolean existsByReservaIdAndEstadoPagoIn(Long reservaId, Collection<String> estados);

    List<Orden> findByReservaIdAndEstadoPago(Long reservaId, String estadoPago);


    @EntityGraph(attributePaths = "detalles")
    Optional<Orden> findByReferencia(String referencia);

    @EntityGraph(attributePaths = "detalles")
    Optional<Orden> findByIdAndSocioId(Long id, Long socioId);

    @EntityGraph(attributePaths = "detalles")
    List<Orden> findBySocioIdOrderByFechaDesc(Long socioId);

    @Query("""
            select o from Orden o
            where o.socio.id = :socioId and o.tipoConcepto = 'MEMBRESIA' and o.estadoPago = 'PAGADO'
            order by coalesce(o.fechaConfirmacionPago, o.fecha) desc, o.id desc
            """)
    List<Orden> findPaidMembershipOrders(@Param("socioId") Long socioId, org.springframework.data.domain.Pageable page);

    @Query("""
            select o from Orden o
            where (:filtro = '' or locate(:filtro, lower(o.compradorEmail)) > 0
                or locate(:filtro, lower(o.compradorDocNum)) > 0
                or locate(:filtro, lower(o.compradorNombre)) > 0)
            order by o.fecha desc, o.id desc
            """)
    Page<Orden> buscarHistorialPorCliente(@Param("filtro") String filtro, Pageable pageable);

    @Query("select coalesce(max(o.id), 0) from Orden o")
    Long maxId();

    @Query("""
            select coalesce(sum(o.total), 0.0) from Orden o
            where o.estadoPago = 'PAGADO'
              and coalesce(o.fechaConfirmacionPago, o.fecha) >= :inicio
              and coalesce(o.fechaConfirmacionPago, o.fecha) < :fin
            """)
    Double sumarTotalPagadoEnPeriodo(@Param("inicio") LocalDateTime inicio, @Param("fin") LocalDateTime fin);

    @Query("""
            select count(o) from Orden o
            where o.estadoPago = 'PAGADO'
              and coalesce(o.fechaConfirmacionPago, o.fecha) >= :inicio
              and coalesce(o.fechaConfirmacionPago, o.fecha) < :fin
            """)
    long contarPagadasEnPeriodo(@Param("inicio") LocalDateTime inicio, @Param("fin") LocalDateTime fin);

    @Query("""
            select cast(coalesce(o.fechaConfirmacionPago, o.fecha) as LocalDate), coalesce(sum(o.total), 0.0), count(o)
            from Orden o where o.estadoPago = 'PAGADO'
              and coalesce(o.fechaConfirmacionPago, o.fecha) >= :inicio
              and coalesce(o.fechaConfirmacionPago, o.fecha) < :fin
            group by cast(coalesce(o.fechaConfirmacionPago, o.fecha) as LocalDate)
            """)
    List<Object[]> resumirPagadasPorFecha(@Param("inicio") LocalDateTime inicio, @Param("fin") LocalDateTime fin);
}
