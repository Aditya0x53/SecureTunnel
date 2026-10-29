package com.securetunnel.server;

import com.securetunnel.server.config.ServerProperties;
import com.securetunnel.server.fx.ServerConsoleApp;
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

@SpringBootApplication
public class ServerApplication {

    private static final Logger log = LoggerFactory.getLogger(ServerApplication.class);

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "false");
        ConfigurableApplicationContext context = SpringApplication.run(ServerApplication.class, args);

        boolean isCli = Arrays.asList(args).contains("--cli") || GraphicsEnvironment.isHeadless();

        if (!isCli) {
            try {
                ServerConsoleApp.setSpringContext(context);
                Application.launch(ServerConsoleApp.class, args);
            } catch (Exception e) {
                log.warn("Could not launch JavaFX UI (running headless or display unavailable): {}", e.getMessage());
                try { Thread.currentThread().join(); } catch (InterruptedException ignored) {}
            }
        } else {
            // Keep main thread alive for virtual threads
            try {
                Thread.currentThread().join();
            } catch (InterruptedException ignored) {}
        }
    }

    @Bean
    public CommandLineRunner startTunnelServer(TunnelServer tunnelServer) {
        return args -> {
            Thread.ofVirtual().name("tunnel-server-main").start(tunnelServer::start);
        };
    }
}
