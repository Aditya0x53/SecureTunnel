package com.securetunnel.server;

import com.securetunnel.server.config.ServerProperties;
import com.securetunnel.server.model.AuditEntry;
import com.securetunnel.server.model.ConnectionInfo;
import com.securetunnel.server.model.User;
import com.securetunnel.server.repository.AuditRepository;
import com.securetunnel.server.repository.UserRepository;
import com.securetunnel.server.rules.AccessRuleEngine;
import com.securetunnel.server.service.AuthenticationService;
import com.securetunnel.server.service.BandwidthAccountingService;
import com.securetunnel.server.service.SessionRegistry;
import com.securetunnel.shared.CertificateUtil;
import com.securetunnel.shared.MultiplexProtocol;
import com.securetunnel.shared.MultiplexProtocol.Frame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.SSLSocket;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
public class TunnelServer {

    private static final Logger log = LoggerFactory.getLogger(TunnelServer.class);

    private final ServerProperties properties;
    private final AuthenticationService authService;
    private final AccessRuleEngine ruleEngine;
    private final SessionRegistry sessionRegistry;
    private final BandwidthAccountingService bandwidthService;
    private final AuditRepository auditRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    private volatile SSLServerSocket serverSocket;
    private volatile boolean running = false;

    public TunnelServer(ServerProperties properties,
                        AuthenticationService authService,
                        AccessRuleEngine ruleEngine,
                        SessionRegistry sessionRegistry,
                        BandwidthAccountingService bandwidthService,
                        AuditRepository auditRepository,
                        UserRepository userRepository,
                        ApplicationEventPublisher eventPublisher) {
        this.properties = properties;
        this.authService = authService;
        this.ruleEngine = ruleEngine;
        this.sessionRegistry = sessionRegistry;
        this.bandwidthService = bandwidthService;
        this.auditRepository = auditRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
    }

    public void start() {
        int port = properties.getPort();
        log.info("Starting SecureTunnel Server on port {} with TLS 1.3 and Multiplexing...", port);

        ensureCertificateExists();

        try {
            SSLContext sslContext = CertificateUtil.createSSLContext(
                    properties.getKeystorePath(),
                    properties.getKeystorePassword().toCharArray(),
                    properties.getKeystorePath(),
                    properties.getKeystorePassword().toCharArray()
            );

            SSLServerSocketFactory ssf = sslContext.getServerSocketFactory();
            serverSocket = (SSLServerSocket) ssf.createServerSocket(port);
            serverSocket.setEnabledProtocols(new String[]{"TLSv1.3"});
            serverSocket.setNeedClientAuth(false);
            running = true;

            log.info("SecureTunnel TLS Server successfully listening on port {}", port);

            try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                while (running && !serverSocket.isClosed()) {
                    try {
                        SSLSocket sslSocket = (SSLSocket) serverSocket.accept();
                        executor.submit(() -> handleClientConnection(sslSocket));
                    } catch (IOException e) {
                        if (!running) break;
                        log.error("Error accepting client connection: {}", e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            log.error("Fatal server exception: {}", e.getMessage(), e);
        }
    }

    public void stop() {
        running = false;
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                log.warn("Error closing server socket: {}", e.getMessage());
            }
        }
        log.info("SecureTunnel Server stopped.");
    }

    private void handleClientConnection(SSLSocket sslSocket) {
        String clientAddress = sslSocket.getRemoteSocketAddress().toString();
        log.info("[Server] New TLS connection from {}", clientAddress);

        final Object writeLock = new Object();
        final ConcurrentHashMap<Integer, Socket> targetSockets = new ConcurrentHashMap<>();
        final ConcurrentHashMap<Integer, OutputStream> targetOutputs = new ConcurrentHashMap<>();
        final ConcurrentHashMap<Integer, java.util.concurrent.CompletableFuture<OutputStream>> pendingStreams = new ConcurrentHashMap<>();

        try {
            sslSocket.startHandshake();
            InputStream clientIn = sslSocket.getInputStream();
            OutputStream clientOut = sslSocket.getOutputStream();

            // 1. Initial Handshake: Require AUTH frame
            Frame firstFrame = Frame.readFrom(clientIn);
            if (firstFrame == null || firstFrame.getType() != MultiplexProtocol.FRAME_TYPE_AUTH) {
                log.warn("[Server] Expected AUTH frame from {} but got {}", clientAddress, (firstFrame != null ? firstFrame.getType() : "EOF"));
                sendFrameSafe(clientOut, writeLock, Frame.createAuthResponseFrame(0, false, "Expected AUTH frame"));
                sslSocket.close();
                return;
            }

            String[] creds = Frame.parseAuthPayload(firstFrame.getPayload());
            String username = creds[0];
            String password = creds[1];

            boolean authenticated = authService.authenticate(username, password, clientAddress);
            if (!authenticated) {
                log.warn("[Server] Authentication rejected for user '{}' from {}", username, clientAddress);
                sendFrameSafe(clientOut, writeLock, Frame.createAuthResponseFrame(0, false, "Invalid credentials or account locked/disabled"));
                sslSocket.close();
                return;
            }

            sendFrameSafe(clientOut, writeLock, Frame.createAuthResponseFrame(0, true, "Authentication successful. Welcome " + username));
            log.info("[Server] User '{}' successfully authenticated from {}", username, clientAddress);

            // 2. Main multiplexed frame processing loop
            while (running && !sslSocket.isClosed()) {
                Frame frame = Frame.readFrom(clientIn);
                if (frame == null) {
                    log.info("[Server] Client {} (user '{}') disconnected", clientAddress, username);
                    break;
                }

                int streamId = frame.getStreamId();

                switch (frame.getType()) {
                    case MultiplexProtocol.FRAME_TYPE_OPEN:
                        final java.util.concurrent.CompletableFuture<OutputStream> openFuture = new java.util.concurrent.CompletableFuture<>();
                        pendingStreams.put(streamId, openFuture);
                        Thread.ofVirtual().name("server-open-" + streamId).start(() -> {
                            handleOpenFrame(frame, username, clientAddress, clientOut, writeLock, targetSockets, targetOutputs, openFuture, pendingStreams);
                        });
                        break;

                    case MultiplexProtocol.FRAME_TYPE_DATA:
                        Thread.ofVirtual().name("server-data-" + streamId).start(() -> {
                            handleDataFrame(frame, username, targetOutputs, pendingStreams);
                        });
                        break;

                    case MultiplexProtocol.FRAME_TYPE_CLOSE:
                        handleCloseFrame(streamId, username, targetSockets, targetOutputs);
                        pendingStreams.remove(streamId);
                        break;

                    case MultiplexProtocol.FRAME_TYPE_PING:
                        sendFrameSafe(clientOut, writeLock, Frame.createPingFrame(streamId));
                        break;

                    default:
                        log.warn("[Server] Unrecognized frame type 0x{} on stream {}", Integer.toHexString(frame.getType() & 0xFF), streamId);
                        break;
                }
            }

        } catch (Exception e) {
            log.debug("[Server] Client connection handler finished or error: {}", e.getMessage());
        } finally {
            // Clean up all open target sockets for this connection
            for (Integer sid : targetSockets.keySet()) {
                handleCloseFrame(sid, "client", targetSockets, targetOutputs);
            }
            pendingStreams.clear();
            try { sslSocket.close(); } catch (Exception ignored) {}
        }
    }

    private void handleOpenFrame(Frame frame,
                                 String username,
                                 String clientAddress,
                                 OutputStream clientOut,
                                 Object writeLock,
                                 ConcurrentHashMap<Integer, Socket> targetSockets,
                                 ConcurrentHashMap<Integer, OutputStream> targetOutputs,
                                 java.util.concurrent.CompletableFuture<OutputStream> openFuture,
                                 ConcurrentHashMap<Integer, java.util.concurrent.CompletableFuture<OutputStream>> pendingStreams) {
        int streamId = frame.getStreamId();
        try {
            Object[] parsed = Frame.parseOpenPayload(frame.getPayload());
            String host = (String) parsed[0];
            int port = (Integer) parsed[1];

            log.info("[Server] User '{}' requesting OPEN for stream {} to {}:{}", username, streamId, host, port);

            // Check user max connections limit
            Optional<User> userOpt = userRepository.findByUsername(username);
            int maxConn = userOpt.map(User::getMaxConnections).orElse(50);
            if (sessionRegistry.getUserConnectionCount(username) >= maxConn) {
                log.warn("[Server] User '{}' exceeded max connection limit ({})", username, maxConn);
                auditRepository.log(new AuditEntry(0, null, "CONN_LIMIT_EXCEEDED", username, clientAddress, host + ":" + port, "Max connections reached", 0, 0));
                openFuture.complete(null);
                pendingStreams.remove(streamId);
                sendFrameSafe(clientOut, writeLock, Frame.createCloseFrame(streamId));
                return;
            }

            // Check access rules
            boolean allowed = ruleEngine.isAllowed(username, host, port);
            if (!allowed) {
                log.warn("[Server] Access DENIED by policy for user '{}' to {}:{}", username, host, port);
                auditRepository.log(new AuditEntry(0, null, "ACCESS_DENIED", username, clientAddress, host + ":" + port, "Denied by access rule", 0, 0));
                openFuture.complete(null);
                pendingStreams.remove(streamId);
                sendFrameSafe(clientOut, writeLock, Frame.createCloseFrame(streamId));
                return;
            }

            // Connect to the target, trying every resolved address (IPv4 and
            // IPv6) in turn, so a network that refuses one address family does
            // not fail the whole stream.
            Socket targetSocket = null;
            IOException lastConnectError = null;
            for (InetAddress address : InetAddress.getAllByName(host)) {
                Socket candidate = new Socket();
                try {
                    candidate.connect(new InetSocketAddress(address, port), 5000);
                    targetSocket = candidate;
                    log.info("[Server] Stream {} connected via {} to {}:{}", streamId, address, host, port);
                    break;
                } catch (IOException e) {
                    lastConnectError = e;
                    log.warn("[Server] Stream {} connect to [{}]:{} failed: {}", streamId, address, port, e.getMessage());
                    try { candidate.close(); } catch (IOException ignored) {}
                }
            }
            if (targetSocket == null) {
                throw (lastConnectError != null ? lastConnectError
                        : new IOException("Host has no resolvable addresses: " + host));
            }
            targetSockets.put(streamId, targetSocket);
            OutputStream targetOut = targetSocket.getOutputStream();
            targetOutputs.put(streamId, targetOut);
            openFuture.complete(targetOut);

            final Socket connectedSocket = targetSocket;
            ConnectionInfo info = new ConnectionInfo(streamId, username, clientAddress, host, port);
            sessionRegistry.register(info);

            auditRepository.log(new AuditEntry(0, null, "STREAM_OPEN", username, clientAddress, host + ":" + port, "Stream established", 0, 0));

            // Start virtual thread to read target -> client
            Thread.ofVirtual().name("target-relay-" + streamId).start(() -> {
                try {
                    InputStream targetIn = connectedSocket.getInputStream();
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = targetIn.read(buffer)) != -1) {
                        byte[] chunk = Arrays.copyOf(buffer, read);

                        // Check rate limiting on incoming target data
                        if (!bandwidthService.checkRateLimit(username, read)) {
                            Thread.sleep(10);
                        }

                        sendFrameSafe(clientOut, writeLock, Frame.createDataFrame(streamId, chunk));
                        bandwidthService.recordBytesReceived(username, read);
                        info.addBytesReceived(read);
                    }
                } catch (Exception e) {
                    log.warn("[Server] Target relay stream {} ended: {} : {}", streamId, e.getClass().getName(), e.getMessage());
                } finally {
                    handleCloseFrame(streamId, username, targetSockets, targetOutputs);
                    pendingStreams.remove(streamId);
                    sendFrameSafe(clientOut, writeLock, Frame.createCloseFrame(streamId));
                }
            });

        } catch (Exception e) {
            log.error("[Server] Error handling OPEN frame for stream {}: {}", streamId, e.getMessage());
            auditRepository.log(new AuditEntry(0, null, "STREAM_FAILED", username, clientAddress, "stream=" + streamId, e.getMessage(), 0, 0));
            openFuture.complete(null);
            pendingStreams.remove(streamId);
            sendFrameSafe(clientOut, writeLock, Frame.createCloseFrame(streamId));
        }
    }

    private void handleDataFrame(Frame frame,
                                 String username,
                                 ConcurrentHashMap<Integer, OutputStream> targetOutputs,
                                 ConcurrentHashMap<Integer, java.util.concurrent.CompletableFuture<OutputStream>> pendingStreams) {
        int streamId = frame.getStreamId();
        OutputStream targetOut = targetOutputs.get(streamId);

        // If stream is still opening, wait briefly for connection to complete
        if (targetOut == null) {
            java.util.concurrent.CompletableFuture<OutputStream> future = pendingStreams.get(streamId);
            if (future != null) {
                try {
                    targetOut = future.get(6, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception ignored) {}
            }
        }

        if (targetOut == null) {
            log.debug("[Server] Target output for stream {} not found or failed, dropping data", streamId);
            return;
        }

        byte[] payload = frame.getPayload();
        try {
            // Apply bandwidth rate limiting
            if (!bandwidthService.checkRateLimit(username, payload.length)) {
                Thread.sleep(10);
            }

            targetOut.write(payload);
            targetOut.flush();

            bandwidthService.recordBytesSent(username, payload.length);
            ConnectionInfo info = sessionRegistry.get(streamId);
            if (info != null) {
                info.addBytesSent(payload.length);
            }
        } catch (Exception e) {
            log.warn("[Server] Error forwarding DATA for stream {}: {} : {}", streamId, e.getClass().getName(), e.getMessage());
        }
    }

    private void handleCloseFrame(int streamId, String username,
                                  ConcurrentHashMap<Integer, Socket> targetSockets,
                                  ConcurrentHashMap<Integer, OutputStream> targetOutputs) {
        targetOutputs.remove(streamId);
        Socket sock = targetSockets.remove(streamId);
        if (sock != null) {
            try { sock.close(); } catch (Exception ignored) {}
        }

        ConnectionInfo info = sessionRegistry.remove(streamId);
        if (info != null) {
            info.setStatus("CLOSED");
            auditRepository.log(new AuditEntry(0, null, "STREAM_CLOSE", username, info.getSourceAddress(), info.getDestination(), "Stream closed normally", info.getBytesSent(), info.getBytesReceived()));
            log.info("[Server] Stream {} closed for user '{}'", streamId, username);
        }
    }

    private void sendFrameSafe(OutputStream out, Object lock, Frame frame) {
        try {
            synchronized (lock) {
                frame.writeTo(out);
            }
        } catch (Exception e) {
            log.debug("[Server] Error sending frame {}: {}", frame.getType(), e.getMessage());
        }
    }

    private void ensureCertificateExists() {
        File keystore = new File(properties.getKeystorePath());
        if (!keystore.exists()) {
            log.error("Keystore file not found at: {}", keystore.getAbsolutePath());
        }
    }
}
