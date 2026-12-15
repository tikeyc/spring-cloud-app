package com.tikeyc.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

import com.tikeyc.gateway.controller.SSEController;

@WebFluxTest(SSEController.class)
public class SSETest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void sseShouldPushEvents() {
        webTestClient.get()
                .uri("/gate/sse?intervalSeconds=1")
                .accept(MediaType.TEXT_EVENT_STREAM)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
                .returnResult(String.class)
                .getResponseBody()
                .take(2)
                .doOnNext(event -> System.out.println("SSE event: " + event))
                .blockLast();
    }
}
