package com.codigofacilito.lab.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.micrometer.core.annotation.Timed;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * Cliente de API externa — simulada por WireMock con 300ms de delay.
 *
 * Tiene tres variantes para el lab:
 * 1. {@link #getCustomerBlocking(Long)} — bloqueante con RestClient
 * 2. {@link #getCustomerAsync(Long)} — asíncrono con CompletableFuture
 * 3. {@link #getCustomerReactive(Long)} — reactivo con WebClient
 *
 * El delay de 300ms es intencional: simula una API externa lenta
 * y hace visibles las diferencias de concurrencia en las métricas.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExternalApiClient {

    private final RestClient restClient;
    private final WebClient webClient;
    private final ExecutorService virtualThreadExecutor;

    @Value("${external.api.timeout-ms:5000}")
    private int timeoutMs;

    // ─── Modelo de respuesta de la API externa ────────────────────────────

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CustomerInfo {
        private Long id;
        private String name;
        private String email;
        private String plan;
    }

    // ─── 1. Bloqueante (RestClient) ───────────────────────────────────────

    /**
     * Llamada BLOQUEANTE a la API externa.
     * Cuando WireMock demora 300ms, este thread queda bloqueado 300ms.
     *
     * Con Platform Threads: el OS thread está idle 300ms.
     * Con Virtual Threads: la JVM desmonta el VT; el carrier thread queda libre.
     */
    @Timed(value = "external.api.blocking", description = "Tiempo de llamada bloqueante a external API")
    public CustomerInfo getCustomerBlocking(Long customerId) {
        log.debug("Calling external API [BLOCKING] for customer {} on thread [{}]",
                customerId, Thread.currentThread().getName());
        try {
            return restClient
                    .get()
                    .uri("/api/customers/{id}", customerId)
                    .retrieve()
                    .body(CustomerInfo.class);
        } catch (Exception ex) {
            log.warn("External API failed for customer {}: {}", customerId, ex.getMessage());
            return fallbackCustomer(customerId);
        }
    }

    // ─── 2. Asíncrono (CompletableFuture) ────────────────────────────────

    /**
     * Llamada asíncrona usando CompletableFuture.
     * El thread que inicia la llamada no bloquea — recibe el CF y continúa.
     */
    @Timed(value = "external.api.async", description = "Tiempo de llamada async a external API")
    public CompletableFuture<CustomerInfo> getCustomerAsync(Long customerId) {
        return CompletableFuture.supplyAsync(() -> getCustomerBlocking(customerId), virtualThreadExecutor);
    }

    // ─── 3. Reactivo (WebClient) ──────────────────────────────────────────

    /**
     * Llamada REACTIVA con WebClient — completamente non-blocking.
     * No bloquea ningún thread. Devuelve un Mono que se suscribe cuando sea necesario.
     */
    @Timed(value = "external.api.reactive", description = "Tiempo de llamada reactiva a external API")
    public Mono<CustomerInfo> getCustomerReactive(Long customerId) {
        log.debug("Calling external API [REACTIVE] for customer {} on thread [{}]",
                customerId, Thread.currentThread().getName());
        return webClient
                .get()
                .uri("/api/customers/{id}", customerId)
                .retrieve()
                .bodyToMono(CustomerInfo.class)
                .timeout(Duration.ofMillis(timeoutMs))
                .onErrorReturn(fallbackCustomer(customerId))
                .doOnNext(c -> log.debug("External API responded for customer {}", customerId));
    }

    // ─── Helpers ──────────────────────────────────────────────────────────

    private CustomerInfo fallbackCustomer(Long customerId) {
        CustomerInfo fallback = new CustomerInfo();
        fallback.setId(customerId);
        fallback.setName("Customer #" + customerId + " (fallback)");
        fallback.setEmail("customer" + customerId + "@example.com");
        fallback.setPlan("unknown");
        return fallback;
    }
}
