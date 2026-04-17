package com.codigofacilito.lab.repository.r2dbc;

import com.codigofacilito.lab.entity.r2dbc.ReactiveOrder;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.r2dbc.repository.R2dbcRepository;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Repositorio R2DBC (reactivo, non-blocking) para Orders.
 * Usado por el endpoint /reactive.
 *
 * R2DBC es la alternativa non-blocking a JDBC.
 * Retorna Mono/Flux — no bloquea ningún thread.
 *
 * @see <a href="https://spring.io/projects/spring-data-r2dbc">Spring Data R2DBC</a>
 */
@Repository
public interface ReactiveOrderRepository extends R2dbcRepository<ReactiveOrder, Long> {

    Flux<ReactiveOrder> findByCustomerId(Long customerId);

    Flux<ReactiveOrder> findByStatus(String status);

    /**
     * Versión reactiva de la query con delay — para comparar en el lab.
     * Nota: pg_sleep en R2DBC no bloquea el thread, solo suspende el Mono.
     */
    @Query("SELECT * FROM orders WHERE id = :id")
    Mono<ReactiveOrder> findByIdReactive(Long id);
}
