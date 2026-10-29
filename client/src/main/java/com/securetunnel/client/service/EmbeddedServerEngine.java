package com.securetunnel.client.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;
import java.util.List;

@Service
public class EmbeddedServerEngine {

    private static final Logger log = LoggerFactory.getLogger(EmbeddedServerEngine.class);

    private Process serverProcess;
    private volatile boolean isRunning = false;

    public EmbeddedServerEngine() {
        Runtime.getRuntime().addShutdownHook(new Thread(this::stopServer, "embedded-server-cleanup"));
    }

    public synchronized void startServerIfNotRunning(int port) {
        if (isPortInUse("127.0.0.1", port)) {
            log.info("SecureTunnel Gateway Server is already active on port {}.", port);
            isRunning = true;
            return;
        }

        File jarFile = findServerJar();
        if (jarFile == null || !jarFile.exists()) {
            log.warn("Server jar not found on disk. Expected at server/target/server-1.0-SNAPSHOT.jar");
            return;
        }

        log.info("Spawning background SecureTunnel Engine from: {}", jarFile.getAbsolutePath());
        try {
            ProcessBuilder pb = new ProcessBuilder("java", "-jar", jarFile.getAbsolutePath(), "--cli");
            // Set working directory to project root or server dir where server.p12 exists
            File rootDir = new File("d:\\SecureTunnel");
            if (rootDir.exists()) {
                pb.directory(rootDir);
            }
            pb.redirectErrorStream(true);
            // CRITICAL: capture the child's output into a real file. If stdout
            // stays connected to an unread OS pipe, logging blocks once the
            // pipe buffer fills, which froze the tunnel's frame loops.
            File logDir = new File(pb.directory() != null ? pb.directory() : new File("."), "logs");
            logDir.mkdirs();
            File engineLog = new File(logDir, "embedded-server-stdout.log");
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(engineLog));
            serverProcess = pb.start();
            isRunning = true;

            // Wait for port to open
            long deadline = System.currentTimeMillis() + 8000;
            while (System.currentTimeMillis() < deadline) {
                if (isPortInUse("127.0.0.1", port)) {
                    log.info("Background SecureTunnel Gateway Server successfully bound to port {}!", port);
                    break;
                }
                Thread.sleep(300);
            }

        } catch (Exception e) {
            log.error("Failed to start background tunnel engine: {}", e.getMessage());
        }
    }

    public synchronized void stopServer() {
        if (serverProcess != null && serverProcess.isAlive()) {
            log.info("Stopping background SecureTunnel Engine process...");
            serverProcess.destroy();
            try {
                if (!serverProcess.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                    serverProcess.destroyForcibly();
                }
            } catch (Exception ignored) {}
            serverProcess = null;
        }
        isRunning = false;
    }

    public boolean isRunning() {
        return isRunning;
    }

    private File findServerJar() {
        List<String> candidatePaths = Arrays.asList(
                "server/target/server-1.0-SNAPSHOT.jar",
                "../server/target/server-1.0-SNAPSHOT.jar",
                "d:\\SecureTunnel\\server\\target\\server-1.0-SNAPSHOT.jar",
                "server-1.0-SNAPSHOT.jar"
        );

        for (String p : candidatePaths) {
            File f = new File(p);
            if (f.exists()) return f;
        }
        return null;
    }

    private boolean isPortInUse(String host, int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 250);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
