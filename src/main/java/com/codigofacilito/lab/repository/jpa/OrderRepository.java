package com.codigofacilito.lab.repository.jpa;

import com.codigofacilito.lab.entity.jpa.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio JPA (bloqueante) para Orders.
 * Usado por los endpoints /blocking y /virtual.
 *
 * Con Platform Threads: cada llamada bloquea el OS thread durante el I/O.
 * Con Virtual Threads (spring.threads.virtual.enabled=true): el mismo código,
 * pero la JVM desmonta el VT del carrier thread durante el bloqueo de JDBC.
 */
@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByCustomerId(Long customerId);

    List<Order> findByStatus(String status);

    /**
     * Llama a la función SQL con delay artificial para simular I/O lento.
     * Esto hace el efecto del bloqueo más observable en las métricas.
     */
    @Query(value = "SELECT * FROM get_order_with_delay(:id)", nativeQuery = true)
    Optional<Order> findByIdWithDelay(@Param("id") Long id);
}
