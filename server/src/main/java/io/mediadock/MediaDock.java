package io.mediadock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@org.springframework.scheduling.annotation.EnableScheduling
@SpringBootApplication
@EnableConfigurationProperties(Settings.class)
public class MediaDock {
    public static void main(String[] args) {
        SpringApplication.run(MediaDock.class, args);
    }
}
