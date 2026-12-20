package io.mediadock.source;

import io.mediadock.Settings;
import io.mediadock.error.Failure;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.Semaphore;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.*;
import org.apache.hc.client5.http.impl.classic.*;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;
import org.springframework.stereotype.Component;
import static io.mediadock.error.Failure.Code.*;

@Component
final class HttpOriginClient implements OriginClient, Closeable {
    private final Semaphore slots;
    private final long limit;
    private final CloseableHttpClient client;

    HttpOriginClient(Settings settings) {
        slots = new Semaphore(settings.parallelism());
        limit = settings.limit().toBytes();
        var pool = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(new PublicDns())
                .setMaxConnPerRoute(settings.parallelism())
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(Timeout.ofSeconds(8)).build()).build();
        client = HttpClients.custom().setConnectionManager(pool)
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setResponseTimeout(Timeout.ofSeconds(30)).build())
                .disableAutomaticRetries().disableRedirectHandling()
                .disableContentCompression().disableCookieManagement().build();
    }

    @Override
    public void download(Origin origin, Path destination) {
        slots.acquireUninterruptibly();
        try {
            client.execute(new HttpGet(origin.uri()), response -> {
                var entity = response.getEntity();
                if (response.getCode() != 200 || entity == null || entity.getContentEncoding() != null) {
                    throw new Failure(UPSTREAM);
                }
                if (entity.getContentLength() > limit) throw new Failure(LIMIT);
                try (var input = entity.getContent(); var output = Files.newOutputStream(destination)) {
                    byte[] buffer = new byte[65536];
                    long size = 0;
                    for (int count; (count = input.read(buffer)) != -1;) {
                        size += count;
                        if (size > limit) throw new Failure(LIMIT);
                        output.write(buffer, 0, count);
                    }
                    if (size == 0) throw new Failure(UPSTREAM);
                }
                return null;
            });
        } catch (FileSystemException ex) {
            throw new Failure(STORAGE);
        } catch (IOException ex) {
            throw new Failure(UPSTREAM);
        } finally {
            slots.release();
        }
    }

    @Override
    public void close() throws IOException {
        client.close();
    }

    // Validate the actual addresses used by the connection pool.
    static final class PublicDns extends SystemDefaultDnsResolver {
        @Override
        public InetAddress[] resolve(String host) throws UnknownHostException {
            var addresses = super.resolve(host);
            for (var address : addresses) {
                byte[] bytes = address.getAddress();
                int first = Byte.toUnsignedInt(bytes[0]);
                int second = Byte.toUnsignedInt(bytes[1]);
                boolean reserved = bytes.length == 16 ? (first & 224) != 32
                        : first == 0 || first >= 224 || (first == 100 && second >= 64 && second <= 127)
                        || (first == 198 && (second == 18 || second == 19));
                if (reserved || address.isLoopbackAddress() || address.isLinkLocalAddress()
                        || address.isSiteLocalAddress() || address.isAnyLocalAddress()) {
                    throw new UnknownHostException();
                }
            }
            return addresses;
        }
    }
}
