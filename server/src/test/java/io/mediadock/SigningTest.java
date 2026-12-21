package io.mediadock;

import io.mediadock.error.Failure;
import io.mediadock.source.Access;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import java.net.URI;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;

class SigningTest {
    @Test
    void bindsPathAndTransforms() {
        var access = new Access(null, Access.Mode.SIGNED, "s".repeat(32));
        URI link = URI.create(access.link("https://media.example/1.jpg", true));
        String encoded = link.getPath().substring("/v1/motion/".length());
        var request = new MockHttpServletRequest("GET", link.getPath());
        request.setQueryString(link.getQuery());
        Arrays.stream(link.getQuery().split("&")).forEach(field -> {
            String[] pair = field.split("=", 2);
            request.addParameter(pair[0], pair[1]);
        });
        assertEquals("media.example", access.resolve(encoded, request).uri().getHost());
        request.setQueryString("w=100&" + link.getQuery());
        assertThrows(Failure.class, () -> access.resolve(encoded, request));
    }
}
