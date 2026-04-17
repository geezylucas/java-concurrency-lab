package com.codigofacilito.lab.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.jpa.boot.spi.EntityManagerFactoryBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.data.r2dbc.repository.config.EnableR2dbcRepositories;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Configuración de beans para el Lab.
 * <p>
 * Define:
 * - RestClient (bloqueante) para llamadas externas en modo blocking/virtual
 * - WebClient (reactivo) para llamadas externas en modo reactive
 * - ExecutorService con Virtual Threads (para CompletableFuture demo)
 */
@Slf4j
@Configuration
@EnableJpaRepositories(basePackages = "com.codigofacilito.lab.repository.jpa",
        entityManagerFactoryRef = "entityManagerFactory",
        transactionManagerRef = "transactionManager")
@EnableR2dbcRepositories(basePackages = "com.codigofacilito.lab.repository.r2dbc")
public class AppConfig {

    @Value("${spring.datasource.url}")
    private String datasourceUrl;

    @Value("${spring.datasource.username}")
    private String datasourceUsername;

    @Value("${spring.datasource.password}")
    private String datasourcePassword;

    @Value("${spring.datasource.hikari.maximum-pool-size}")
    private int maximumPoolSize;

    @Value("${spring.datasource.hikari.minimum-idle}")
    private int minimumIdle;

    @Value("${spring.datasource.hikari.connection-timeout}")
    private int connectionTimeout;

    @Value("${spring.datasource.hikari.idle-timeout}")
    private int idleTimeout;

    @Value("${spring.datasource.hikari.max-lifetime}")
    private int maxLifetime;

    @Value("${external.api.base-url}")
    private String externalApiBaseUrl;

    @Value("${external.api.timeout-ms:5000}")
    private int timeoutMs;

    /**
     * RestClient bloqueante para llamadas a la API externa.
     * Usado en el modo blocking y virtual-threads.
     * <p>
     * Spring Boot 3.2+ recomienda RestClient sobre RestTemplate.
     */
    @Bean
    public RestClient restClient(RestClient.Builder builder) {
        // Configuramos el cliente nativo de Java
        var httpClient = java.net.http.HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutMs))
                .build();

        // Se lo pasamos a la fábrica de Spring
        var factory = new JdkClientHttpRequestFactory(httpClient);
        // El read timeout sí se puede configurar en la fábrica en versiones recientes
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));

        return builder
                .baseUrl(externalApiBaseUrl)
                .requestFactory(factory)
                .build();
    }

    /**
     * WebClient reactivo (non-blocking) para llamadas a la API externa.
     * Usado en el modo reactive.
     */
    @Bean
    public WebClient webClient(WebClient.Builder builder) {
        return builder
                .baseUrl(externalApiBaseUrl)
                .build();
    }

    /**
     * ExecutorService con Virtual Threads para CompletableFuture.
     * <p>
     * LAB NOTE: Este executor crea un nuevo Virtual Thread por tarea.
     * Es el patrón recomendado para I/O-bound tasks en Java 21.
     *
     * @see Executors#newVirtualThreadPerTaskExecutor()
     */
    @Bean(destroyMethod = "shutdown")
    public ExecutorService virtualThreadExecutor() {
        log.info("Creating Virtual Thread Executor (Java 21 — JEP 444)");
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Bean
    public DataSource dataSource() {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setJdbcUrl(datasourceUrl);
        hikariConfig.setUsername(datasourceUsername);
        hikariConfig.setPassword(datasourcePassword);

        hikariConfig.setDriverClassName("org.postgresql.Driver");

        // HikariCP specific properties
        hikariConfig.setMaximumPoolSize(maximumPoolSize);
        hikariConfig.setMinimumIdle(minimumIdle);
        hikariConfig.setConnectionTimeout(connectionTimeout);
        hikariConfig.setIdleTimeout(idleTimeout);
        hikariConfig.setMaxLifetime(maxLifetime);

        return new HikariDataSource(hikariConfig);
    }

    @Bean
    public LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
        LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("com.codigofacilito.lab.entity.jpa");
        return factory;
    }

    @Bean(name = "jpaTransactionManager")
    public PlatformTransactionManager jpaTransactionManager(EntityManagerFactory emf) {
        return new JpaTransactionManager(emf);
    }
}
