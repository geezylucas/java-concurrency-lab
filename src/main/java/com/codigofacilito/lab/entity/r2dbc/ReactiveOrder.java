package com.codigofacilito.lab.entity.r2dbc;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Entidad R2DBC Order para el endpoint reactivo.
 * R2DBC usa sus propias anotaciones (no JPA) para el mapeo non-blocking.
 *
 * @see <a href="https://spring.io/projects/spring-data-r2dbc">Spring Data R2DBC</a>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("orders")
public class ReactiveOrder {

    @Id
    private Long id;

    @Column("customer_id")
    private Long customerId;

    private String product;
    private BigDecimal amount;
    private String status;

    @Column("created_at")
    private LocalDateTime createdAt;
}
