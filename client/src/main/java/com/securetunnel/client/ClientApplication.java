package com.securetunnel.client;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class ClientApplication {

    public static void main(String[] args) {
        // Disable headless mode so JavaFX can run later
        System.setProperty("java.awt.headless", "false");
        SpringApplication.run(ClientApplication.class, args);
    }

    @Bean
    public CommandLineRunner runProxy() {
        return args -> {
            // Run the proxy synchronously on the main thread so the application stays alive
            // (Virtual threads are daemon threads and won't keep the JVM running).
            Socks5Proxy proxy = new Socks5Proxy();
            proxy.start();
        };
    }
}
