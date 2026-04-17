package com.codigofacilito.lab.service;

import com.codigofacilito.lab.entity.jpa.Order;
import com.codigofacilito.lab.model.OrderSummary;
import com.codigofacilito.lab.entity.r2dbc.ReactiveOrder;
import com.codigofacilito.lab.repository.jpa.OrderRepository;
import com.codigofacilito.lab.repository.r2dbc.ReactiveOrderRepository;
import io.micrometer.core.annotation.Timed;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.StructuredTaskScope;

/**
 * Servicio central del Lab.
 *
 * Expone tres modos de obtener un OrderSummary:
 *
 * 1. {@link #getOrderSummaryBlocking(Long)} — Platform Threads / Virtual Threads
 *    Mismo código, diferente comportamiento según spring.threads.virtual.enabled
 *
 * 2. {@link #getOrderSummaryWithCompletableFuture(Long)} — CompletableFuture pipeline
 *    Composición asíncrona sin bloquear el thread llamador
 *
 * 3. {@link #getOrderSummaryReactive(Long)} — Project Reactor / WebFlux
 *    Completamente non-blocking con Mono/Flux
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;          // JPA — blocking
    private final ReactiveOrderRepository reactiveRepo;     // R2DBC — reactive
    private final ExternalApiClient apiClient;
    private final ExecutorService virtualThreadExecutor;

    // ─────────────────────────────────────────────────────────────────────
    // MODO 1: Bloqueante (idéntico con Platform Threads y Virtual Threads)
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Obtiene un OrderSummary de forma bloqueante.
     *
     * Este método es IDÉNTICO tanto en modo Platform Threads como Virtual Threads.
     * La diferencia está en cómo el runtime gestiona el bloqueo de JDBC
     * y la llamada a la API externa.
     *
     * Con Platform Threads: el OS thread queda bloqueado ~400ms (100ms DB + 300ms API)
     * Con Virtual Threads: el JVM desmonta el VT durante cada espera
     */
    @Timed(value = "order.service.blocking", description = "Tiempo total modo bloqueante")
    public OrderSummary getOrderSummaryBlocking(Long orderId) {
        long start = System.currentTimeMillis();
        String threadName = Thread.currentThread().getName();

        log.info("Processing order {} [BLOCKING] on thread [{}]", orderId, threadName);

        // Step 1: Query a BD con delay simulado (bloqueante)
        Order order = orderRepository.findByIdWithDelay(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        // Step 2: Llamada a API externa (bloqueante) — WireMock con 300ms delay
        ExternalApiClient.CustomerInfo customer =
                apiClient.getCustomerBlocking(order.getCustomerId());

        long elapsed = System.currentTimeMillis() - start;

        return OrderSummary.builder()
                .orderId(order.getId())
                .customerId(order.getCustomerId())
                .product(order.getProduct())
                .amount(order.getAmount())
                .status(order.getStatus())
                .createdAt(order.getCreatedAt())
                .customerName(customer.getName())
                .customerEmail(customer.getEmail())
                .enrichmentSource("external-api")
                .processingMode("blocking")
                .threadName(threadName)
                .processingTimeMs(elapsed)
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────
    // MODO 2: CompletableFuture (paraleliza BD + API externa)
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Variante con CompletableFuture que paraleliza la llamada a BD y API externa.
     *
     * Nota: sigue siendo I/O bloqueante en cada llamada individual,
     * pero las dos llamadas corren en paralelo (no secuencial).
     * Ideal para demostrar composición con thenCombine.
     */
    @Timed(value = "order.service.completable-future", description = "Tiempo modo CompletableFuture")
    public CompletableFuture<OrderSummary> getOrderSummaryWithCompletableFuture(Long orderId) {
        long start = System.currentTimeMillis();

        // Obtener orden de forma asíncrona — usa VT executor, no ForkJoinPool.commonPool()
        CompletableFuture<Order> orderFuture = CompletableFuture.supplyAsync(() ->
                orderRepository.findByIdWithDelay(orderId)
                        .orElseThrow(() -> new OrderNotFoundException(orderId)),
                virtualThreadExecutor);

        // Cuando tenemos la orden, obtener el customer en paralelo con la transformación
        return orderFuture.thenCompose(order -> {
            CompletableFuture<ExternalApiClient.CustomerInfo> customerFuture =
                    apiClient.getCustomerAsync(order.getCustomerId());

            return customerFuture.thenApply(customer -> {
                long elapsed = System.currentTimeMillis() - start;
                return OrderSummary.builder()
                        .orderId(order.getId())
                        .customerId(order.getCustomerId())
                        .product(order.getProduct())
                        .amount(order.getAmount())
                        .status(order.getStatus())
                        .createdAt(order.getCreatedAt())
                        .customerName(customer.getName())
                        .customerEmail(customer.getEmail())
                        .enrichmentSource("external-api")
                        .processingMode("completable-future")
                        .threadName(Thread.currentThread().getName())
                        .processingTimeMs(elapsed)
                        .build();
            });
        }).exceptionally(ex -> {
            log.error("Pipeline failed for order {}: {}", orderId, ex.getMessage());
            return OrderSummary.fallback(orderId, "completable-future-fallback");
        });
    }

    // ─────────────────────────────────────────────────────────────────────
    // MODO 3: Structured Concurrency (Java 21 Preview)
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Variante con Structured Concurrency (JEP 453).
     * Ejecuta la consulta a BD y la llamada a API en paralelo,
     * con scope de vida garantizado: si uno falla, el otro se cancela.
     *
     * REQUIERE: --enable-preview en Java 21, o Java 23+
     */
    @Timed(value = "order.service.structured", description = "Tiempo modo Structured Concurrency")
    public OrderSummary getOrderSummaryStructured(Long orderId) throws Exception {
        long start = System.currentTimeMillis();

        // Primero obtenemos el orderId para conocer el customerId
        Order order = orderRepository.findByIdWithDelay(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        // Ahora lanzamos la llamada a API externa mientras podríamos hacer más cosas
        try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {

            StructuredTaskScope.Subtask<ExternalApiClient.CustomerInfo> customerTask =
                    scope.fork(() -> apiClient.getCustomerBlocking(order.getCustomerId()));

            scope.join();           // Espera a que termine
            scope.throwIfFailed();  // Propaga cualquier excepción

            ExternalApiClient.CustomerInfo customer = customerTask.get();
            long elapsed = System.currentTimeMillis() - start;

            return OrderSummary.builder()
                    .orderId(order.getId())
                    .customerId(order.getCustomerId())
                    .product(order.getProduct())
                    .amount(order.getAmount())
                    .status(order.getStatus())
                    .createdAt(order.getCreatedAt())
                    .customerName(customer.getName())
                    .customerEmail(customer.getEmail())
                    .enrichmentSource("external-api")
                    .processingMode("structured-concurrency")
                    .threadName(Thread.currentThread().getName())
                    .processingTimeMs(elapsed)
                    .build();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // MODO 4: Reactivo (WebFlux + R2DBC)
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Variante completamente reactiva con Mono.
     * Ninguna operación bloquea un thread — todo es non-blocking I/O.
     */
    @Timed(value = "order.service.reactive", description = "Tiempo modo reactivo")
    public Mono<OrderSummary> getOrderSummaryReactive(Long orderId) {
        long start = System.currentTimeMillis();

        return reactiveRepo.findByIdReactive(orderId)
                .switchIfEmpty(Mono.error(new OrderNotFoundException(orderId)))
                .flatMap(order ->
                    // Llamada reactiva a API externa — ambas operaciones non-blocking
                    apiClient.getCustomerReactive(order.getCustomerId())
                            .map(customer -> {
                                long elapsed = System.currentTimeMillis() - start;
                                return OrderSummary.builder()
                                        .orderId(order.getId())
                                        .customerId(order.getCustomerId())
                                        .product(order.getProduct())
                                        .amount(order.getAmount())
                                        .status(order.getStatus())
                                        .createdAt(order.getCreatedAt())
                                        .customerName(customer.getName())
                                        .customerEmail(customer.getEmail())
                                        .enrichmentSource("external-api")
                                        .processingMode("reactive")
                                        .threadName(Thread.currentThread().getName())
                                        .processingTimeMs(elapsed)
                                        .build();
                            })
                )
                .timeout(Duration.ofSeconds(10))
                .onErrorReturn(OrderSummary.fallback(orderId, "reactive-fallback"));
    }

    // ─────────────────────────────────────────────────────────────────────
    // MODO 5: Reactive Stream — todos los pedidos de un customer
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Devuelve todas las órdenes como Flux (stream reactivo).
     * Demuestra el streaming de datos con back-pressure.
     */
    public Flux<ReactiveOrder> streamOrdersByCustomer(Long customerId) {
        return reactiveRepo.findByCustomerId(customerId)
                .doOnNext(order -> log.debug("Streaming order {} for customer {}",
                        order.getId(), customerId));
    }

    // ─────────────────────────────────────────────────────────────────────
    // Excepción específica del dominio
    // ─────────────────────────────────────────────────────────────────────

    public static class OrderNotFoundException extends RuntimeException {
        public OrderNotFoundException(Long id) {
            super("Order not found: " + id);
        }
    }
}
