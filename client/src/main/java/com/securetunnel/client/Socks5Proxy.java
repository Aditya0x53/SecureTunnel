package com.securetunnel.client;

import com.securetunnel.client.config.ClientProperties;
import com.securetunnel.client.model.ProxiedConnection;
import com.securetunnel.client.service.EmbeddedServerEngine;
import com.securetunnel.client.service.WindowsProxyManager;
import com.securetunnel.shared.CertificateUtil;
import com.securetunnel.shared.MultiplexProtocol;
import com.securetunnel.shared.MultiplexProtocol.Frame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.*;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class Socks5Proxy {

    private static final Logger log = LoggerFactory.getLogger(Socks5Proxy.class);

    private final ClientProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    private final EmbeddedServerEngine embeddedEngine;
    private final WindowsProxyManager proxyManager;

    // SOCKS5 protocol constants
    private static final byte SOCKS_VERSION = 0x05;
    private static final byte METHOD_NO_AUTH = 0x00;
    private static final byte METHOD_USER_PASS = 0x02;
    private static final byte CMD_CONNECT = 0x01;
    private static final byte ATYP_IPV4 = 0x01;
    private static final byte ATYP_DOMAINNAME = 0x03;
    private static final byte ATYP_IPV6 = 0x04;
    private static final byte REP_SUCCESS = 0x00;
    private static final byte REP_SERVER_FAILURE = 0x01;
    private static final byte REP_CMD_NOT_SUPPORTED = 0x07;

    // Multiplexed TLS Tunnel state
    private volatile SSLSocket tunnelSocket;
    private volatile OutputStream tunnelOut;
    private volatile InputStream tunnelIn;
    private final Object tunnelWriteLock = new Object();

    private volatile ServerSocket proxyServerSocket;
    private volatile boolean running = false;
    private volatile boolean connected = false;
    private volatile boolean authenticated = false;
    private volatile long latencyMs = 0;
    private volatile boolean autoSystemProxy = true;

    // Streams mapping
    private final ConcurrentHashMap<Integer, OutputStream> streamToClientOut = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, Socket> streamToClientSocket = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, ProxiedConnection> activeConnections = new ConcurrentHashMap<>();
    private final AtomicInteger nextStreamId = new AtomicInteger(1);

    // Per-stream outbound queues: the tunnel reader must never block writing to
    // a local app socket, or one slow app would freeze every other stream.
    private static final int STREAM_QUEUE_CHUNKS = 4096; // x streamsToClientOut max 8 KB ≈ 32 MB cap
    private final ConcurrentHashMap<Integer, BlockingQueue<byte[]>> streamWriteQueues = new ConcurrentHashMap<>();

    // Bandwidth accounting
    private final AtomicLong totalBytesSent = new AtomicLong(0);
    private final AtomicLong totalBytesReceived = new AtomicLong(0);
    private final AtomicLong lastSentSnapshot = new AtomicLong(0);
    private final AtomicLong lastRecvSnapshot = new AtomicLong(0);
    private volatile long currentDownloadBps = 0;
    private volatile long currentUploadBps = 0;

    public Socks5Proxy(ClientProperties properties,
                       ApplicationEventPublisher eventPublisher,
                       EmbeddedServerEngine embeddedEngine,
                       WindowsProxyManager proxyManager) {
        this.properties = properties;
        this.eventPublisher = eventPublisher;
        this.embeddedEngine = embeddedEngine;
        this.proxyManager = proxyManager;
    }

    public synchronized void start() {
        if (running) return;
        running = true;

        log.info("Starting SecureTunnel Universal Proxy on port {}...", properties.getLocalPort());

        ensureTruststoreExists();

        // 1. If connecting to localhost / 127.0.0.1, auto-spin up embedded tunnel server
        if ("127.0.0.1".equals(properties.getServerHost()) || "localhost".equalsIgnoreCase(properties.getServerHost())) {
            embeddedEngine.startServerIfNotRunning(properties.getServerPort());
        }

        // 2. Maintain tunnel connection in a background virtual thread
        Thread.ofVirtual().name("tunnel-connector").start(this::tunnelConnectionLoop);

        // 3. Start universal proxy listener (SOCKS5 + HTTP CONNECT)
        Thread.ofVirtual().name("universal-proxy-listener").start(this::proxyListenerLoop);

        // 4. Optionally activate Windows system proxy
        if (autoSystemProxy) {
            proxyManager.enableSystemProxy("127.0.0.1", properties.getLocalPort());
        }
    }

    public synchronized void stop() {
        running = false;
        if (autoSystemProxy) {
            proxyManager.disableSystemProxy();
        }
        closeTunnel();
        if (proxyServerSocket != null && !proxyServerSocket.isClosed()) {
            try { proxyServerSocket.close(); } catch (IOException ignored) {}
        }
        log.info("SecureTunnel Universal Proxy stopped.");
    }

    public void updateSpeedMetrics() {
        long nowSent = totalBytesSent.get();
        long nowRecv = totalBytesReceived.get();

        long prevSent = lastSentSnapshot.getAndSet(nowSent);
        long prevRecv = lastRecvSnapshot.getAndSet(nowRecv);

        currentUploadBps = Math.max(0, nowSent - prevSent);
        currentDownloadBps = Math.max(0, nowRecv - prevRecv);
    }

    private void tunnelConnectionLoop() {
        while (running) {
            try {
                connectAndAuthenticateTunnel();
                readTunnelFramesLoop();
            } catch (Exception e) {
                log.warn("[VPN Client] Tunnel disconnected: {}", e.getMessage());
                closeTunnel();
            }

            if (running && properties.isAutoReconnect()) {
                try {
                    Thread.sleep(properties.getReconnectDelaySeconds() * 1000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            } else {
                break;
            }
        }
    }

    private void connectAndAuthenticateTunnel() throws Exception {
        log.info("[VPN Client] Establishing TLS 1.3 tunnel to {}:{}", properties.getServerHost(), properties.getServerPort());

        SSLContext sslContext = CertificateUtil.createSSLContext(
                properties.getTruststorePath(),
                properties.getTruststorePassword().toCharArray(),
                properties.getTruststorePath(),
                properties.getTruststorePassword().toCharArray()
        );

        SSLSocketFactory factory = sslContext.getSocketFactory();
        long t0 = System.currentTimeMillis();
        tunnelSocket = (SSLSocket) factory.createSocket(properties.getServerHost(), properties.getServerPort());
        tunnelSocket.setEnabledProtocols(new String[]{"TLSv1.3"});
        tunnelSocket.startHandshake();

        tunnelOut = tunnelSocket.getOutputStream();
        tunnelIn = tunnelSocket.getInputStream();
        connected = true;

        // Perform authentication
        Frame authFrame = Frame.createAuthFrame(0, properties.getUsername(), properties.getPassword());
        sendTunnelFrame(authFrame);

        Frame resp = Frame.readFrom(tunnelIn);
        if (resp == null || resp.getType() != MultiplexProtocol.FRAME_TYPE_AUTH_RESPONSE) {
            throw new IOException("Server did not send AUTH_RESPONSE");
        }

        Object[] authResult = Frame.parseAuthResponsePayload(resp.getPayload());
        boolean success = (Boolean) authResult[0];
        String message = (String) authResult[1];

        if (!success) {
            authenticated = false;
            throw new IOException("Authentication rejected: " + message);
        }

        authenticated = true;
        latencyMs = Math.max(1, System.currentTimeMillis() - t0);
        log.info("[VPN Client] SecureTunnel established & authenticated! RTT: {}ms", latencyMs);
    }

    private void readTunnelFramesLoop() throws IOException {
        while (running && connected && tunnelIn != null) {
            Frame frame = Frame.readFrom(tunnelIn);
            if (frame == null) {
                throw new IOException("Tunnel server closed connection (EOF)");
            }

            int streamId = frame.getStreamId();
            switch (frame.getType()) {
                case MultiplexProtocol.FRAME_TYPE_DATA:
                    handleIncomingDataFrame(streamId, frame.getPayload());
                    break;

                case MultiplexProtocol.FRAME_TYPE_CLOSE:
                    closeStream(streamId);
                    break;

                case MultiplexProtocol.FRAME_TYPE_PING:
                    sendTunnelFrame(Frame.createPingFrame(streamId));
                    break;

                default:
                    break;
            }
        }
    }

    private void handleIncomingDataFrame(int streamId, byte[] payload) {
        if (!streamToClientOut.containsKey(streamId)) {
            return; // late data for an already-closed stream
        }
        BlockingQueue<byte[]> queue = streamWriteQueues.computeIfAbsent(streamId, id -> {
            LinkedBlockingQueue<byte[]> newQueue = new LinkedBlockingQueue<>(STREAM_QUEUE_CHUNKS);
            Thread.ofVirtual().name("client-writer-" + id).start(() -> drainStreamQueue(id, newQueue));
            return newQueue;
        });
        if (!queue.offer(payload)) {
            // The local app stopped consuming: drop just this stream instead of
            // blocking the shared tunnel reader.
            log.warn("[VPN Client] Stream {} write queue full (local app not reading), closing stream", streamId);
            disconnectLocalStream(streamId, "write queue full");
            return;
        }
        totalBytesReceived.addAndGet(payload.length);
        ProxiedConnection conn = activeConnections.get(streamId);
        if (conn != null) {
            conn.addBytesReceived(payload.length);
        }
    }

    /** Pumps queued tunnel data into one local app socket; only this stream can block on it. */
    private void drainStreamQueue(int streamId, BlockingQueue<byte[]> queue) {
        try {
            byte[] chunk;
            while ((chunk = queue.poll(1, TimeUnit.SECONDS)) != null) {
                OutputStream out = streamToClientOut.get(streamId);
                if (out == null) {
                    return; // stream closed while data was pending
                }
                out.write(chunk);
                out.flush();
            }
        } catch (Exception e) {
            log.info("[VPN Client] Stream {}: local writer ended: {}", streamId, e.getMessage());
            disconnectLocalStream(streamId, "local write failed");
        }
    }

    /** Closes one local stream locally and asks the server to stop its relay. */
    private void disconnectLocalStream(int streamId, String reason) {
        closeStream(streamId);
        log.info("Dropping stream {}: {}", streamId, reason);
        sendTunnelFrame(Frame.createCloseFrame(streamId));
    }

    private void proxyListenerLoop() {
        try {
            proxyServerSocket = new ServerSocket(properties.getLocalPort());
            log.info("[VPN Client] Local Universal Proxy listening on 127.0.0.1:{}", properties.getLocalPort());

            try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                while (running && !proxyServerSocket.isClosed()) {
                    try {
                        Socket clientSocket = proxyServerSocket.accept();
                        executor.submit(() -> handleIncomingProxyClient(clientSocket));
                    } catch (IOException e) {
                        if (!running) break;
                    }
                }
            }
        } catch (IOException e) {
            log.error("[VPN Client] Failed to bind local proxy port {}: {}", properties.getLocalPort(), e.getMessage());
        }
    }

    /**
     * Auto-detects protocol:
     * - SOCKS5: byte 0x05
     * - HTTP CONNECT (HTTPS tunneling): 'C'
     * - Plain HTTP proxy: 'G', 'P', 'H', etc.
     */
    private void handleIncomingProxyClient(Socket clientSocket) {
        try {
            BufferedInputStream bis = new BufferedInputStream(clientSocket.getInputStream());
            bis.mark(1024);
            int firstByte = bis.read();

            if (firstByte == -1) {
                clientSocket.close();
                return;
            }

            bis.reset();

            if (firstByte == SOCKS_VERSION) {
                // SOCKS5 Protocol
                handleSocksFlow(clientSocket, bis, clientSocket.getOutputStream());
            } else {
                // HTTP / HTTPS Proxy Protocol (Used by Chrome, Edge, and Windows system proxy)
                handleHttpProxyFlow(clientSocket, bis, clientSocket.getOutputStream());
            }

        } catch (Exception e) {
            try { clientSocket.close(); } catch (Exception ignored) {}
        }
    }

    // --- SOCKS5 HANDLER ---
    private void handleSocksFlow(Socket clientSocket, InputStream in, OutputStream out) throws IOException {
        int ver = in.read();
        if (ver != SOCKS_VERSION) return;

        int nMethods = in.read();
        if (nMethods <= 0) return;

        byte[] methods = new byte[nMethods];
        in.read(methods);

        boolean hasNoAuth = false;
        boolean hasUserPass = false;
        for (byte m : methods) {
            if (m == METHOD_NO_AUTH) hasNoAuth = true;
            if (m == METHOD_USER_PASS) hasUserPass = true;
        }

        if (hasNoAuth) {
            out.write(new byte[]{SOCKS_VERSION, METHOD_NO_AUTH});
            out.flush();
        } else if (hasUserPass) {
            out.write(new byte[]{SOCKS_VERSION, METHOD_USER_PASS});
            out.flush();
            in.read(); // ver
            int ulen = in.read();
            in.read(new byte[ulen]);
            int plen = in.read();
            in.read(new byte[plen]);
            out.write(new byte[]{0x01, 0x00});
            out.flush();
        } else {
            out.write(new byte[]{SOCKS_VERSION, (byte) 0xFF});
            out.flush();
            clientSocket.close();
            return;
        }

        int sVer = in.read();
        int cmd = in.read();
        int rsv = in.read();
        int atyp = in.read();

        if (sVer != SOCKS_VERSION || cmd != CMD_CONNECT) {
            sendSocksReply(out, REP_CMD_NOT_SUPPORTED, null, 0);
            clientSocket.close();
            return;
        }

        String targetHost;
        byte[] addressBytes = new byte[4];

        if (atyp == ATYP_IPV4) {
            in.read(addressBytes);
            targetHost = InetAddress.getByAddress(addressBytes).getHostAddress();
        } else if (atyp == ATYP_DOMAINNAME) {
            int len = in.read();
            byte[] dBytes = new byte[len];
            in.read(dBytes);
            targetHost = new String(dBytes, StandardCharsets.UTF_8);
        } else if (atyp == ATYP_IPV6) {
            byte[] ip6 = new byte[16];
            in.read(ip6);
            targetHost = InetAddress.getByAddress(ip6).getHostAddress();
        } else {
            sendSocksReply(out, REP_SERVER_FAILURE, null, 0);
            clientSocket.close();
            return;
        }

        int pHigh = in.read();
        int pLow = in.read();
        int targetPort = ((pHigh & 0xFF) << 8) | (pLow & 0xFF);

        if (!waitForTunnelReady(3000)) {
            sendSocksReply(out, REP_SERVER_FAILURE, null, 0);
            clientSocket.close();
            return;
        }

        int streamId = nextStreamId.getAndIncrement();
        streamToClientOut.put(streamId, out);
        streamToClientSocket.put(streamId, clientSocket);

        ProxiedConnection conn = new ProxiedConnection(streamId, targetHost + ":" + targetPort, "SOCKS5");
        activeConnections.put(streamId, conn);

        // Tunnel OPEN
        sendTunnelFrame(Frame.createOpenFrame(streamId, targetHost, targetPort));
        sendSocksReply(out, REP_SUCCESS, addressBytes, targetPort);

        relaySocketToTunnel(in, streamId, conn);
    }

    /**
     * Reads a single line (terminated by \r\n or \n) directly from the InputStream
     * without using BufferedReader, which would steal bytes from the underlying stream.
     */
    private String readHttpLine(InputStream in) throws IOException {
        ByteArrayOutputStream lineBuf = new ByteArrayOutputStream(256);
        int prev = -1;
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') {
                // Remove trailing \r if present
                byte[] bytes = lineBuf.toByteArray();
                int len = bytes.length;
                if (len > 0 && bytes[len - 1] == '\r') {
                    return new String(bytes, 0, len - 1, StandardCharsets.ISO_8859_1);
                }
                return new String(bytes, StandardCharsets.ISO_8859_1);
            }
            lineBuf.write(b);
        }
        // If stream ended without newline, return what we have or null
        if (lineBuf.size() == 0) return null;
        return lineBuf.toString(StandardCharsets.ISO_8859_1);
    }

    // --- HTTP / HTTPS CONNECT PROXY HANDLER ---
    private void handleHttpProxyFlow(Socket clientSocket, InputStream in, OutputStream out) throws IOException {
        // Read HTTP request line byte-by-byte to avoid BufferedReader stealing bytes
        String requestLine = readHttpLine(in);
        if (requestLine == null || requestLine.isBlank()) {
            clientSocket.close();
            return;
        }

        String[] parts = requestLine.split(" ");
        if (parts.length < 2) {
            clientSocket.close();
            return;
        }

        String method = parts[0].toUpperCase();
        String uri = parts[1];

        String targetHost;
        int targetPort;

        if ("CONNECT".equals(method)) {
            // HTTPS Tunneling: e.g. CONNECT www.google.com:443 HTTP/1.1
            String[] hostPort = uri.split(":");
            targetHost = hostPort[0];
            targetPort = hostPort.length > 1 ? Integer.parseInt(hostPort[1]) : 443;

            // Discard rest of HTTP headers until empty line
            String headerLine;
            while ((headerLine = readHttpLine(in)) != null && !headerLine.isEmpty()) {}

            if (!waitForTunnelReady(3000)) {
                out.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
                clientSocket.close();
                return;
            }

            int streamId = nextStreamId.getAndIncrement();
            streamToClientOut.put(streamId, out);
            streamToClientSocket.put(streamId, clientSocket);

            ProxiedConnection conn = new ProxiedConnection(streamId, targetHost + ":" + targetPort, "HTTPS");
            activeConnections.put(streamId, conn);

            // Open tunnel stream
            sendTunnelFrame(Frame.createOpenFrame(streamId, targetHost, targetPort));

            // Return 200 Connection Established to browser
            out.write("HTTP/1.1 200 Connection Established\r\nProxy-Agent: SecureTunnel/2.0\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
            out.flush();

            relaySocketToTunnel(in, streamId, conn);

        } else {
            // Plain HTTP Proxy: e.g. GET http://example.com/index.html HTTP/1.1
            int schemeIdx = uri.indexOf("://");
            String hostAndPath = schemeIdx != -1 ? uri.substring(schemeIdx + 3) : uri;
            int slashIdx = hostAndPath.indexOf('/');
            String hostPart = slashIdx != -1 ? hostAndPath.substring(0, slashIdx) : hostAndPath;
            String path = slashIdx != -1 ? hostAndPath.substring(slashIdx) : "/";

            String[] hostPort = hostPart.split(":");
            targetHost = hostPort[0];
            targetPort = hostPort.length > 1 ? Integer.parseInt(hostPort[1]) : 80;

            if (!waitForTunnelReady(3000)) {
                out.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
                clientSocket.close();
                return;
            }

            int streamId = nextStreamId.getAndIncrement();
            streamToClientOut.put(streamId, out);
            streamToClientSocket.put(streamId, clientSocket);

            ProxiedConnection conn = new ProxiedConnection(streamId, targetHost + ":" + targetPort, "HTTP");
            activeConnections.put(streamId, conn);

            sendTunnelFrame(Frame.createOpenFrame(streamId, targetHost, targetPort));

            // Rewrite request line: strip full URI to relative path for the target server
            // e.g. "GET http://example.com/index.html HTTP/1.1" -> "GET /index.html HTTP/1.1"
            String httpVersion = parts.length > 2 ? parts[2] : "HTTP/1.1";
            ByteArrayOutputStream headerBuf = new ByteArrayOutputStream();
            headerBuf.write((method + " " + path + " " + httpVersion + "\r\n").getBytes(StandardCharsets.ISO_8859_1));

            // Read and forward remaining headers
            boolean hasHost = false;
            String headerLine;
            while ((headerLine = readHttpLine(in)) != null && !headerLine.isEmpty()) {
                // Skip proxy-specific headers
                String lower = headerLine.toLowerCase();
                if (lower.startsWith("proxy-connection:") || lower.startsWith("proxy-authorization:")) {
                    continue;
                }
                if (lower.startsWith("host:")) {
                    hasHost = true;
                }
                headerBuf.write((headerLine + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
            }

            // Add Host header if missing
            if (!hasHost) {
                String hostHeader = targetPort == 80 ? targetHost : targetHost + ":" + targetPort;
                headerBuf.write(("Host: " + hostHeader + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
            }

            // Add Connection: close to avoid keep-alive complications
            headerBuf.write("Connection: close\r\n".getBytes(StandardCharsets.ISO_8859_1));
            headerBuf.write("\r\n".getBytes(StandardCharsets.ISO_8859_1));

            byte[] initHeaders = headerBuf.toByteArray();
            sendTunnelFrame(Frame.createDataFrame(streamId, initHeaders));
            totalBytesSent.addAndGet(initHeaders.length);
            conn.addBytesSent(initHeaders.length);

            relaySocketToTunnel(in, streamId, conn);
        }
    }

    private boolean waitForTunnelReady(long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while ((!connected || !authenticated) && System.currentTimeMillis() < deadline) {
            try { Thread.sleep(100); } catch (InterruptedException ignored) {}
        }
        return connected && authenticated;
    }

    private void relaySocketToTunnel(InputStream in, int streamId, ProxiedConnection conn) {
        long forwarded = 0;
        try {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                byte[] chunk = java.util.Arrays.copyOf(buffer, n);
                sendTunnelFrame(Frame.createDataFrame(streamId, chunk));
                totalBytesSent.addAndGet(n);
                conn.addBytesSent(n);
                forwarded += n;
            }
            log.debug("Relay for stream {} ended: local EOF after {} bytes", streamId, forwarded);
        } catch (IOException e) {
            log.debug("Relay for stream {} ended: IOException {} after {} bytes", streamId, e, forwarded);
        } finally {
            closeStream(streamId);
            sendTunnelFrame(Frame.createCloseFrame(streamId));
        }
    }

    private void sendSocksReply(OutputStream out, byte rep, byte[] bindAddr, int bindPort) throws IOException {
        out.write(SOCKS_VERSION);
        out.write(rep);
        out.write(0x00);
        out.write(ATYP_IPV4);
        out.write(bindAddr != null && bindAddr.length == 4 ? bindAddr : new byte[]{0, 0, 0, 0});
        out.write((bindPort >> 8) & 0xFF);
        out.write(bindPort & 0xFF);
        out.flush();
    }

    public void sendTunnelFrame(Frame frame) {
        if (!connected || tunnelOut == null) return;
        try {
            synchronized (tunnelWriteLock) {
                frame.writeTo(tunnelOut);
            }
        } catch (IOException e) {
            closeTunnel();
        }
    }

    private void closeStream(int streamId) {
        streamWriteQueues.remove(streamId);
        streamToClientOut.remove(streamId);
        Socket sock = streamToClientSocket.remove(streamId);
        if (sock != null) {
            try { sock.close(); } catch (IOException ignored) {}
        }
        ProxiedConnection conn = activeConnections.remove(streamId);
        if (conn != null) {
            conn.setStatus("CLOSED");
        }
    }

    private void closeTunnel() {
        connected = false;
        authenticated = false;
        if (tunnelSocket != null) {
            try { tunnelSocket.close(); } catch (IOException ignored) {}
        }
        for (Integer sid : streamToClientSocket.keySet()) {
            closeStream(sid);
        }
    }

    private void ensureTruststoreExists() {
        File ts = new File(properties.getTruststorePath());
        if (!ts.exists()) {
            log.error("Truststore file not found at: {}", ts.getAbsolutePath());
        }
    }

    // --- Getters & Settings ---
    public boolean isConnected() { return connected; }
    public boolean isAuthenticated() { return authenticated; }
    public long getLatencyMs() { return latencyMs; }
    public long getTotalBytesSent() { return totalBytesSent.get(); }
    public long getTotalBytesReceived() { return totalBytesReceived.get(); }
    public long getCurrentDownloadBps() { return currentDownloadBps; }
    public long getCurrentUploadBps() { return currentUploadBps; }
    public int getActiveConnections() { return activeConnections.size(); }
    public Collection<ProxiedConnection> getActiveConnectionList() { return activeConnections.values(); }

    public boolean isAutoSystemProxy() { return autoSystemProxy; }
    public void setAutoSystemProxy(boolean auto) { this.autoSystemProxy = auto; }
}
