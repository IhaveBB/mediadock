package io.mediadock;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "dock.token=")
class ApiTest {
    @LocalServerPort int port;

    @Test
    void localizedErrorsAndClosedAdmin() throws Exception {
        var http = HttpClient.newHttpClient();
        var base = "http://localhost:" + port;
        for (String language : List.of("zh-CN", "en", "fr")) {
            var request = HttpRequest.newBuilder(URI.create(base + "/admin/stats"))
                    .header("Accept-Language", language).build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(401, response.statusCode());
            assertTrue(response.body().contains("UNAUTHORIZED"), response.body());
            assertTrue(response.body().contains(language.startsWith("zh") ? "管理令牌" : "token"), response.body());
        }
    }
}
