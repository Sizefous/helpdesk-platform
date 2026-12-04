package com.rashid.helpdesk.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
public abstract class AbstractIntegrationTest {

    @LocalServerPort
    private int port;

    protected RestClient http;

    protected TestApi api;

    @BeforeEach
    void createHttpClient() {
        HttpClient jdkClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .build();

        http = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                // The JDK client supports PATCH, which the older built-in client does not.
                .requestFactory(new JdkClientHttpRequestFactory(jdkClient))
                // Return 4xx and 5xx responses to the test instead of throwing, so tests can assert on them.
                .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> { })
                .build();
                
        api = new TestApi(http);
    }
}