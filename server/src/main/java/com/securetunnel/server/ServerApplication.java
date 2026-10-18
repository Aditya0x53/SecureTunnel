package com.securetunnel.server;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ServerApplication implements CommandLineRunner {

    public static void main(String[] args) {
        // Disable headless mode so JavaFX can run later
        System.setProperty("java.awt.headless", "false");
        SpringApplication.run(ServerApplication.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        // Start the TLS-enabled tunnel server
        System.out.println("Starting SecureTunnel TLS Server...");
        TunnelServer tunnelServer = new TunnelServer();
        tunnelServer.start();
    }
}