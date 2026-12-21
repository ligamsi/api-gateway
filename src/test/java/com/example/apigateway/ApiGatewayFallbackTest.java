package com.example.apigateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.net.ServerSocket;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiGatewayFallbackTest {

    private static final int UNAVAILABLE_PORT = findUnavailablePort();

    @LocalServerPort
    private int gatewayPort;

    @DynamicPropertySource
    static void gatewayProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.cloud.discovery.client.simple.instances.user-service[0].uri",
                () -> "http://localhost:" + UNAVAILABLE_PORT
        );
        ApiGatewayRoutingTest.configureUserServiceRoute(registry);
    }

    private static int findUnavailablePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Test
    void shouldReturnFallbackWhenUserServiceIsUnavailable() {
        WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + gatewayPort)
                .build()
                .get()
                .uri("/api/users")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                .expectBody()
                .jsonPath("$.error")
                .isEqualTo("user-service is temporarily unavailable");
    }
}
