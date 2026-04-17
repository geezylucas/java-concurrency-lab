package com.codigofacilito.lab.model;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * DTO que representa la respuesta enriquecida de una orden.
 * Combina datos de BD + datos de external API (WireMock).
 */
@Data
@Builder
public class OrderSummary {

    private Long orderId;
    private Long customerId;
    private String product;
    private BigDecimal amount;
    private String status;
    private LocalDateTime createdAt;

    // Datos enriquecidos desde la external API
    private String customerName;
    private String customerEmail;
    private String enrichmentSource; // "external-api" | "fallback"

    // Metadata del procesamiento
    private String processingMode;   // "blocking" | "virtual-threads" | "reactive"
    private String threadName;       // nombre del thread que procesó el request
    private long processingTimeMs;   // tiempo total de procesamiento

    public static OrderSummary fallback(Long orderId, String mode) {
        return OrderSummary.builder()
                .orderId(orderId)
                .customerName("Unknown (fallback)")
                .customerEmail("unknown@example.com")
                .enrichmentSource("fallback")
                .processingMode(mode)
                .threadName(Thread.currentThread().getName())
                .build();
    }
}
