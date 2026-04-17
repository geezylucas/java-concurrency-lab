package com.codigofacilito.lab.controller;

import com.codigofacilito.lab.model.OrderSummary;
import com.codigofacilito.lab.entity.r2dbc.ReactiveOrder;
import com.codigofacilito.lab.service.OrderService;
import io.micrometer.core.annotation.Timed;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Controller principal del Lab.
 * <p>
 * Expone los tres endpoints para comparar:
 * <p>
 * GET /api/v1/orders/blocking/{id}          — Platform Threads / Virtual Threads (mismo código)
 * GET /api/v1/orders/completable-future/{id} — CompletableFuture pipeline
 * GET /api/v1/orders/structured/{id}         — Structured Concurrency (JEP 453)
 * GET /api/v1/orders/reactive/{id}           — WebFlux + R2DBC
 * GET /api/v1/orders/stream/{customerId}     — Flux streaming (SSE)
 * <p>
 * LAB STEP:
 * 1. Prueba /blocking con k6 → observa saturación en 200 threads
 * 2. Activa spring.threads.virtual.enabled=true → mismo endpoint, mejor resultado
 * 3. Prueba /reactive → compara con modo virtual
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    // ─── Health / Info ────────────────────────────────────────────────────

    @GetMapping("/info")
    public Map<String, Object> info() {
        Thread current = Thread.currentThread();
        return Map.of(
                "threadName", current.getName(),
                "isVirtual", current.isVirtual(),
                "threadId", current.threadId(),
                "message", current.isVirtual()
                        ? "✅ Running on Virtual Thread!"
                        : "⚠️  Running on Platform Thread"
        );
    }

    // ─── MODO 1: Bloqueante ───────────────────────────────────────────────

    /**
     * Endpoint bloqueante — el mismo código funciona con Platform y Virtual Threads.
     * <p>
     * Con spring.threads.virtual.enabled=false → Platform Threads (Tomcat pool = 200)
     * Con spring.threads.virtual.enabled=true  → Virtual Threads (sin límite artificial)
     * <p>
     * El processingMode en la respuesta indica qué estamos midiendo;
     * threadName muestra si es "VirtualThread-..." o "http-nio-8080-exec-..."
     */
    @GetMapping("/blocking/{id}")
    @Timed(value = "http.orders.blocking", description = "Latencia endpoint bloqueante")
    public ResponseEntity<OrderSummary> getOrderBlocking(@PathVariable Long id) {
        log.debug("Received request for order {} [BLOCKING] on thread [{}]",
                id, Thread.currentThread().getName());
        OrderSummary summary = orderService.getOrderSummaryBlocking(id);
        return ResponseEntity.ok(summary);
    }

    // ─── MODO 2: CompletableFuture ────────────────────────────────────────

    /**
     * Endpoint asíncrono con CompletableFuture.
     * Spring MVC puede manejar CompletableFuture como DeferredResult automáticamente.
     */
    @GetMapping("/completable-future/{id}")
    @Timed(value = "http.orders.completable-future", description = "Latencia endpoint CompletableFuture")
    public CompletableFuture<ResponseEntity<OrderSummary>> getOrderAsync(@PathVariable Long id) {
        return orderService.getOrderSummaryWithCompletableFuture(id)
                .thenApply(ResponseEntity::ok);
    }

    // ─── MODO 3: Structured Concurrency ───────────────────────────────────

    /**
     * Endpoint con Structured Concurrency (JEP 453 — Java 21 Preview).
     * Requiere --enable-preview para compilar con Java 21.
     */
    @GetMapping("/structured/{id}")
    @Timed(value = "http.orders.structured", description = "Latencia endpoint Structured Concurrency")
    public ResponseEntity<OrderSummary> getOrderStructured(@PathVariable Long id) throws Exception {
        OrderSummary summary = orderService.getOrderSummaryStructured(id);
        return ResponseEntity.ok(summary);
    }

    // ─── MODO 4: Reactivo (WebFlux) ───────────────────────────────────────

    /**
     * Endpoint reactivo — non-blocking de punta a punta.
     * Retorna Mono<ResponseEntity> — Spring WebFlux lo maneja de forma non-blocking.
     * <p>
     * Nota: Este endpoint puede coexistir con Spring MVC gracias a la configuración
     * de WebMvcConfigurer + WebFlux en modo mixed (experimental en Spring Boot 3.x).
     * En producción, preferir usar solo uno de los dos modelos.
     */
    @GetMapping("/reactive/{id}")
    @Timed(value = "http.orders.reactive", description = "Latencia endpoint reactivo")
    public Mono<ResponseEntity<OrderSummary>> getOrderReactive(@PathVariable Long id) {
        return orderService.getOrderSummaryReactive(id)
                .map(ResponseEntity::ok)
                .defaultIfEmpty(ResponseEntity.notFound().build());
    }

    // ─── MODO 5: Streaming (Server-Sent Events) ───────────────────────────

    /**
     * Streaming de todas las órdenes de un customer via Server-Sent Events.
     * Demuestra Flux con back-pressure en acción.
     * <p>
     * Prueba con: curl -N http://localhost:8080/api/v1/orders/stream/1
     * O abrir en el browser para ver los eventos llegar uno a uno.
     */
    @GetMapping(value = "/stream/{customerId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ReactiveOrder> streamOrders(@PathVariable Long customerId) {
        log.info("Starting SSE stream for customer {}", customerId);
        return orderService.streamOrdersByCustomer(customerId);
    }

    // ─── Error Handling ───────────────────────────────────────────────────

    @ExceptionHandler(OrderService.OrderNotFoundException.class)
    public ResponseEntity<Map<String, String>> handleNotFound(OrderService.OrderNotFoundException ex) {
        return ResponseEntity.notFound().build();
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleGeneric(Exception ex) {
        log.error("Unhandled error: {}", ex.getMessage(), ex);
        return ResponseEntity.internalServerError()
                .body(Map.of("error", ex.getMessage(), "trace", ex.getCause().getMessage()));
    }
}
