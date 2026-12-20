package io.mediadock;

import java.nio.file.Path;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("dock")
public record Settings(Path root, Set<String> hosts, String token, DataSize limit, int parallelism) {
    public Settings {
        if (parallelism < 1 || limit.toBytes() < 1) throw new IllegalArgumentException("dock.parallelism / dock.limit");
    }
}
