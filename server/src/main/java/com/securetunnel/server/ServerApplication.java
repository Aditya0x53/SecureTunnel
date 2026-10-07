package com.securetunnel.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ServerApplication {

    public static void main(String[] args) {
        // Disable headless mode so JavaFX can run later
        System.setProperty("java.awt.headless", "false");
        SpringApplication.run(ServerApplication.class, args);
    }
}
