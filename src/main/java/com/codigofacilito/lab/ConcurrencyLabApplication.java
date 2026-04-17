package com.codigofacilito.lab;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.data.r2dbc.repository.config.EnableR2dbcRepositories;

/**
 * Módulo 2 — Concurrencia y Procesamiento Asíncrono en Java
 * Bootcamp Arquitecturas Backend a Gran Escala · Código Facilito
 *
 * <p>Este proyecto demuestra las diferencias de rendimiento entre:
 * <ul>
 *   <li>Modelo bloqueante (Platform Threads + JDBC)</li>
 *   <li>Virtual Threads (Java 21) con el mismo código bloqueante</li>
 *   <li>Modelo reactivo (WebFlux + R2DBC)</li>
 * </ul>
 *
 * <p>Lab: activar spring.threads.virtual.enabled=true en application.properties
 * y comparar métricas en Grafana (localhost:3000).
 *
 * @see <a href="https://openjdk.org/jeps/444">JEP 444 — Virtual Threads</a>
 */
@SpringBootApplication
public class ConcurrencyLabApplication {

    public static void main(String[] args) {
        SpringApplication.run(ConcurrencyLabApplication.class, args);
    }
}
