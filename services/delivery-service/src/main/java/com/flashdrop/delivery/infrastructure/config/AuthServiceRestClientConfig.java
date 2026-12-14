package com.flashdrop.delivery.infrastructure.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** {@link RestClient} hacia la API interna de auth-service ({@code X-Internal-Api-Key}). */
@Configuration
public class AuthServiceRestClientConfig {

    @Value("${auth.service.url:http://auth-service:8081}")
    private String authServiceUrl;

    @Value("${internal.api.key}")
    private String internalApiKey;

    @Bean
    public RestClient authServiceRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));

        return RestClient.builder()
                .baseUrl(authServiceUrl)
                .defaultHeader("X-Internal-Api-Key", internalApiKey)
                .requestFactory(factory)
                .build();
    }
}
