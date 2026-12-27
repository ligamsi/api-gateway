package com.example.apigateway;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiGatewayRoutingTest {

    private static final HttpServer USER_SERVICE_STUB = createUserServiceStub();

    @LocalServerPort
    private int gatewayPort;

    @DynamicPropertySource
    static void gatewayProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.cloud.discovery.client.simple.instances.user-service[0].uri",
                () -> "http://localhost:" + USER_SERVICE_STUB.getAddress().getPort()
        );
        configureUserServiceRoute(registry);
    }

    static void configureUserServiceRoute(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.gateway.server.webflux.routes[0].id",
                () -> "user-service");
        registry.add("spring.cloud.gateway.server.webflux.routes[0].uri",
                () -> "lb://user-service");
        registry.add("spring.cloud.gateway.server.webflux.routes[0].predicates[0]",
                () -> "Path=/api/users/**");
        registry.add("spring.cloud.gateway.server.webflux.routes[0].filters[0]",
                () -> "PreserveHostHeader");
        registry.add("spring.cloud.gateway.server.webflux.routes[0].filters[1].name",
                () -> "CircuitBreaker");
        registry.add("spring.cloud.gateway.server.webflux.routes[0].filters[1].args.name",
                () -> "userServiceCircuitBreaker");
        registry.add("spring.cloud.gateway.server.webflux.routes[0].filters[1].args.fallbackUri",
                () -> "forward:/fallback/users");
    }

    private static HttpServer createUserServiceStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/api/users", exchange -> {
                String path = exchange.getRequestURI().getPath();
                boolean isPost = "POST".equals(exchange.getRequestMethod());
                int status = isPost ? 201 : 200;
                String json = isPost
                        ? """
                          {"id":1,"name":"Ivan","_links":{"self":{"href":"http://localhost/api/users/1"}}}
                          """
                        : """
                          {"_embedded":{"userResponseList":[]},"_links":{"self":{"href":"http://localhost/api/users"}}}
                          """;

                if (path.endsWith("/400")) {
                    status = 400;
                    json = """
                            {"error":"Name cannot be empty"}
                            """;
                } else if (path.endsWith("/404")) {
                    status = 404;
                    json = """
                            {"error":"User not found"}
                            """;
                } else if (path.endsWith("/409")) {
                    status = 409;
                    json = """
                            {"error":"Email is already in use"}
                            """;
                }

                byte[] response = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.getResponseHeaders().add(
                        "X-Observed-Host",
                        exchange.getRequestHeaders().getFirst("Host")
                );
                exchange.sendResponseHeaders(status, response.length);
                try (OutputStream output = exchange.getResponseBody()) {
                    output.write(response);
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @AfterAll
    static void stopStub() {
        USER_SERVICE_STUB.stop(0);
    }

    private WebTestClient webTestClient() {
        return WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + gatewayPort)
                .build();
    }

    @Test
    void shouldRouteGetRequestToUserService() {
        webTestClient()
                .get()
                .uri("/api/users")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$._links.self.href")
                .isEqualTo("http://localhost/api/users");
    }

    @Test
    void shouldRoutePostRequestToUserService() {
        webTestClient()
                .post()
                .uri("/api/users")
                .bodyValue("""
                        {"name":"Ivan","email":"ivan@example.com","age":25}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.name")
                .isEqualTo("Ivan");
    }

    @Test
    void shouldPreserveHostHeaderForHateoasLinks() {
        webTestClient()
                .get()
                .uri("/api/users")
                .exchange()
                .expectStatus().isOk()
                .expectHeader()
                .valueEquals("X-Observed-Host", "localhost:" + gatewayPort);
    }

    @Test
    void shouldPassThroughBadRequest() {
        webTestClient()
                .get()
                .uri("/api/users/400")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.error")
                .isEqualTo("Name cannot be empty");
    }

    @Test
    void shouldPassThroughNotFound() {
        webTestClient()
                .get()
                .uri("/api/users/404")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.error")
                .isEqualTo("User not found");
    }

    @Test
    void shouldPassThroughConflict() {
        webTestClient()
                .get()
                .uri("/api/users/409")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.CONFLICT)
                .expectBody()
                .jsonPath("$.error")
                .isEqualTo("Email is already in use");
    }

    @Test
    void shouldNotOpenCircuitBreakerAfterClientErrors() {
        WebTestClient client = webTestClient();

        client.get().uri("/api/users/400").exchange().expectStatus().isBadRequest();
        client.get().uri("/api/users/404").exchange().expectStatus().isNotFound();
        client.get().uri("/api/users/409").exchange().expectStatus().isEqualTo(HttpStatus.CONFLICT);

        client.get()
                .uri("/api/users")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void shouldNotReturnServiceUnavailableForNormalRequests() {
        WebTestClient client = webTestClient();

        for (int i = 0; i < 5; i++) {
            client.get()
                    .uri("/api/users")
                    .exchange()
                    .expectStatus().isOk();
        }
    }
}
