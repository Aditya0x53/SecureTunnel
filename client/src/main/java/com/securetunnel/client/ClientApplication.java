package com.securetunnel.client;

import com.securetunnel.client.config.ClientProperties;
import com.securetunnel.client.fx.ClientConsoleApp;
import javafx.application.Application;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;

import java.awt.GraphicsEnvironment;
import java.util.Arrays;

@SpringBootApplication(scanBasePackages = "com.securetunnel")
public class ClientApplication {

    private static final Logger log = LoggerFactory.getLogger(ClientApplication.class);

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "false");
        ConfigurableApplicationContext context = SpringApplication.run(ClientApplication.class, args);

        boolean isCli = Arrays.asList(args).contains("--cli") || GraphicsEnvironment.isHeadless();

        if (!isCli) {
            try {
                ClientConsoleApp.setSpringContext(context);
                Application.launch(ClientConsoleApp.class, args);
            } catch (Exception e) {
                log.warn("Could not launch Client JavaFX UI (running headless or display unavailable): {}", e.getMessage());
                try { Thread.currentThread().join(); } catch (InterruptedException ignored) {}
            }
        } else {
            // Keep main thread alive for CLI mode
            try {
                Thread.currentThread().join();
            } catch (InterruptedException ignored) {}
        }
    }

    @Bean
    public CommandLineRunner startProxy(Socks5Proxy proxy) {
        return args -> {
            boolean isCli = Arrays.asList(args).contains("--cli");
            if (isCli) {
                log.info("Starting proxy in CLI mode...");
                Thread.ofVirtual().name("socks5-proxy-cli").start(proxy::start);
            }
        };
    }
}
