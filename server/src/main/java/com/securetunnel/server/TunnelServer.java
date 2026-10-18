package com.securetunnel.server;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;

import com.securetunnel.shared.CertificateUtil;
import com.securetunnel.shared.MultiplexProtocol;
import com.securetunnel.shared.MultiplexProtocol.Frame;

public class TunnelServer {

    private static final int PORT = 8443; // Default port for tunnel server
    private static final String KEYSTORE_PATH = "server.p12";
    private static final String KEYSTORE_PASSWORD = "changeit";
    private static final String KEYSTORE_ALIAS = "servertls";

    // Map of stream IDs to target socket output streams
    private final Map<Integer, OutputStream> streamToOutput = new ConcurrentHashMap<>();
    // Map of stream IDs to target socket input streams (for closing)
    private final Map<Integer, Socket> streamToSocket = new ConcurrentHashMap<>();
    // Atomic counter for generating unique stream IDs
    private final AtomicInteger nextStreamId = new AtomicInteger(0);

    public void start() {
        System.out.println("Starting SecureTunnel Server on port " + PORT + " with TLS 1.3 and Multiplexing...");

        // Ensure certificate exists
        ensureCertificateExists();

        try {
            // Create SSLContext with our certificate
            SSLContext sslContext = CertificateUtil.createSSLContext(
                KEYSTORE_PATH,
                KEYSTORE_PASSWORD.toCharArray(),
                KEYSTORE_PATH,
                KEYSTORE_PASSWORD.toCharArray()
            );

            SSLServerSocketFactory sslServerSocketFactory = sslContext.getServerSocketFactory();

            try (SSLServerSocket sslServerSocket = (SSLServerSocket) sslServerSocketFactory.createServerSocket(PORT)) {
                // Configure TLS settings
                sslServerSocket.setEnabledProtocols(new String[]{"TLSv1.3"});
                sslServerSocket.setNeedClientAuth(false); // For Stage 3, we're doing server-auth only

                try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                    while (true) {
                        // SSLSocket represents the encrypted connection
                        SSLSocket sslSocket = (SSLSocket) sslServerSocket.accept();
                        executor.submit(() -> handleClientConnection(sslSocket));
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Server exception: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void handleClientConnection(javax.net.ssl.SSLSocket sslSocket) {
        String clientAddress = sslSocket.getRemoteSocketAddress().toString();
        System.out.println("[Server] New TLS client connected: " + clientAddress);

        try {
            // Wait for SSL handshake to complete
            sslSocket.startHandshake();
            System.out.println("[Server] TLS handshake completed with client: " + clientAddress);

            InputStream clientIn = sslSocket.getInputStream();
            OutputStream clientOut = sslSocket.getOutputStream();

            // Process incoming frames from this client
            processClientFrames(clientIn, clientOut, sslSocket);

        } catch (Exception e) {
            System.err.println("[Server] Client handling exception: " + e.getMessage());
            e.printStackTrace();
        } finally {
            try { sslSocket.close(); } catch (IOException e) {}
            // Clean up any streams associated with this connection
            cleanupConnectionStreams();
        }
    }

    /**
     * Processes frames from a client connection.
     * @param clientIn Input stream from client
     * @param clientOut Output stream to client
     * @param sslSocket The SSL socket (for closing)
     * @throws IOException If there's an I/O error
     */
    private void processClientFrames(InputStream clientIn, OutputStream clientOut, SSLSocket sslSocket) throws IOException {
        // Frame parser state
        byte[] lengthBuffer = new byte[4]; // 4 bytes for frame length
        int lengthPos = 0;
        int expectedFrameLength = -1;
        byte[] frameBuffer = null;
        int framePos = 0;

        try {
            while (!Thread.currentThread().isInterrupted() && !sslSocket.isClosed()) {
                // Read bytes until we have a complete frame
                int bytesRead = clientIn.read();
                if (bytesRead == -1) {
                    // End of stream
                    break;
                }

                byte b = (byte) bytesRead;

                if (expectedFrameLength == -1) {
                    // We're reading the length field
                    lengthBuffer[lengthPos++] = b;
                    if (lengthPos == 4) {
                        // We have the full length field
                        expectedFrameLength = ((lengthBuffer[0] & 0xFF) << 24) |
                                            ((lengthBuffer[1] & 0xFF) << 16) |
                                            ((lengthBuffer[2] & 0xFF) << 8) |
                                            (lengthBuffer[3] & 0xFF);

                        // Validate length (reasonable bounds)
                        if (expectedFrameLength < 0 || expectedFrameLength > 16 * 1024) { // 16KB max frame
                            System.err.println("[Server] Invalid frame length: " + expectedFrameLength);
                            break;
                        }

                        frameBuffer = new byte[expectedFrameLength];
                        framePos = 0;
                    }
                } else {
                    // We're reading the frame content
                    frameBuffer[framePos++] = b;
                    if (framePos == expectedFrameLength) {
                        // We have a complete frame, process it
                        processFrame(clientOut, frameBuffer);

                        // Reset for next frame
                        expectedFrameLength = -1;
                        lengthPos = 0;
                    }
                }
            }
        } catch (IOException e) {
            // Connection closed or error
            throw e;
        }
    }

    /**
     * Processes a single frame from the client.
     * @param clientOut Output stream to send responses back to client
     * @param frameData The complete frame data (including length header)
     * @throws IOException If there's an I/O error
     */
    private void processFrame(OutputStream clientOut, byte[] frameData) throws IOException {
        if (frameData.length < MultiplexProtocol.HEADER_SIZE) {
            System.err.println("[Server] Frame too short: " + frameData.length);
            return;
        }

        // Parse frame header
        int streamId = ((frameData[4] & 0xFF) << 24) |
                       ((frameData[5] & 0xFF) << 16) |
                       ((frameData[6] & 0xFF) << 8) |
                       (frameData[7] & 0xFF);
        byte frameType = frameData[3]; // Type byte comes right after length (pos 4, but we have length at 0-3)
        // Actually, let me double-check the frame layout:
        // Bytes 0-3: length (4 bytes)
        // Byte 4: type (1 byte)
        // Bytes 5-8: stream ID (4 bytes)
        // Bytes 9+: payload

        byte type = frameData[4];
        int streamIdCorrect = ((frameData[5] & 0xFF) << 24) |
                              ((frameData[6] & 0xFF) << 16) |
                              ((frameData[7] & 0xFF) << 8) |
                              (frameData[8] & 0xFF);

        int payloadStart = MultiplexProtocol.HEADER_SIZE;
        byte[] payload = new byte[frameData.length - payloadStart];
        System.arraycopy(frameData, payloadStart, payload, 0, payload.length);

        System.out.println("[Server] Received frame: type=0x" + Integer.toHexString(type & 0xFF) +
                          ", streamId=" + streamIdCorrect + ", payloadLength=" + payload.length);

        // Handle the frame based on its type
        switch (type) {
            case MultiplexProtocol.FRAME_TYPE_OPEN:
                handleOpenFrame(clientOut, streamIdCorrect, payload);
                break;
            case MultiplexProtocol.FRAME_TYPE_DATA:
                handleDataFrame(streamIdCorrect, payload);
                break;
            case MultiplexProtocol.FRAME_TYPE_CLOSE:
                handleCloseFrame(streamIdCorrect);
                break;
            case MultiplexProtocol.FRAME_TYPE_PING:
                handlePingFrame(clientOut, streamIdCorrect);
                break;
            default:
                System.err.println("[Server] Unknown frame type: 0x" + Integer.toHexString(type & 0xFF));
                // Send error response? For now just ignore
                break;
        }
    }

    private void handleOpenFrame(OutputStream clientOut, int streamId, byte[] payload) throws IOException {
        try {
            Object[] result = MultiplexProtocol.Frame.parseOpenPayload(payload);
            String targetHost = (String) result[0];
            int targetPort = (Integer) result[1];

            System.out.println("[Server] OPEN request for stream " + streamId + " to " + targetHost + ":" + targetPort);

            // Connect to target server
            Socket targetSocket = new Socket(targetHost, targetPort);
            System.out.println("[Server] Connected to target " + targetHost + ":" + targetPort + " for stream " + streamId);

            // Store the streams for this stream ID
            OutputStream targetOut = targetSocket.getOutputStream();
            InputStream targetIn = targetSocket.getInputStream();

            streamToOutput.put(streamId, targetOut);
            streamToSocket.put(streamId, targetSocket);

            // Start relaying data from target to client (we'll handle client->target in the frame processor)
            Thread targetToClientThread = Thread.ofVirtual().start(() -> {
                relayTargetToClient(targetIn, clientOut, streamId);
            });

            System.out.println("[Server] Stream " + streamId + " established to " + targetHost + ":" + targetPort);

        } catch (Exception e) {
            System.err.println("[Server] Failed to handle OPEN for stream " + streamId + ": " + e.getMessage());
            e.printStackTrace();
            // Send CLOSE frame back to client for this stream
            Frame errorFrame = MultiplexProtocol.Frame.createCloseFrame(streamId);
            clientOut.write(errorFrame.serialize());
            clientOut.flush();
        }
    }

    private void handleDataFrame(int streamId, byte[] payload) {
        OutputStream targetOut = streamToOutput.get(streamId);
        if (targetOut != null) {
            try {
                targetOut.write(payload);
                targetOut.flush();
            } catch (IOException e) {
                System.err.println("[Server] Error writing to target for stream " + streamId + ": " + e.getMessage());
                // Remove the stream on error
                removeStream(streamId);
            }
        } else {
            System.err.println("[Server] DATA received for unknown stream " + streamId);
        }
    }

    private void handleCloseFrame(int streamId) {
        System.out.println("[Server] CLOSE received for stream " + streamId);
        removeStream(streamId);
    }

    private void handlePingFrame(OutputStream clientOut, int streamId) throws IOException {
        // Echo back the PING frame
        Frame pongFrame = MultiplexProtocol.Frame.createPingFrame(streamId);
        clientOut.write(pongFrame.serialize());
        clientOut.flush();
    }

    /**
     * Relays data from target server back to client.
     * @param targetIn Input stream from target server
     * @param clientOut Output stream to client
     * @param streamId Stream ID for this connection
     */
    private void relayTargetToClient(InputStream targetIn, OutputStream clientOut, int streamId) {
        try {
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = targetIn.read(buffer)) != -1) {
                // Create a DATA frame for this stream
                Frame dataFrame = MultiplexProtocol.Frame.createDataFrame(streamId,
                        java.util.Arrays.copyOf(buffer, bytesRead));
                clientOut.write(dataFrame.serialize());
                clientOut.flush();
            }
        } catch (IOException e) {
            // Target connection closed or error
            System.err.println("[Server] Target connection error for stream " + streamId + ": " + e.getMessage());
        } finally {
            // Clean up this stream when target connection ends
            removeStream(streamId);
        }
    }

    /**
     * Removes a stream and closes associated resources.
     * @param streamId Stream ID to remove
     */
    private void removeStream(int streamId) {
        // Close target socket
        Socket targetSocket = streamToSocket.remove(streamId);
        if (targetSocket != null) {
            try {
                targetSocket.close();
            } catch (IOException e) {
                // Ignore close errors
            }
        }

        // Remove output stream reference
        streamToOutput.remove(streamId);

        System.out.println("[Server] Stream " + streamId + " closed and cleaned up");
    }

    /**
     * Cleans up all streams associated with a client connection when it closes.
     */
    private void cleanupConnectionStreams() {
        // In a more sophisticated implementation, we might track which streams belong to which connection
        // For now, we'll just note that streams are cleaned up individually when their targets close
        // or when explicit CLOSE frames are received
    }

    /**
     * Ensures that a certificate exists for the server to use.
     * For Stage 4, certificates should be generated externally using keytool.
     */
    private void ensureCertificateExists() {
        File keystoreFile = new File(KEYSTORE_PATH);
        if (!keystoreFile.exists()) {
            System.err.println("ERROR: Certificate keystore not found at: " + KEYSTORE_PATH);
            System.err.println("Please generate a self-signed certificate using keytool:");
            System.err.println("  keytool -genkeypair -alias " + KEYSTORE_ALIAS + " -keyalg RSA -keysize 2048");
            System.err.println("    -storetype PKCS12 -keystore " + KEYSTORE_PATH + " -storepass " + KEYSTORE_PASSWORD);
            System.err.println("    -validity 365 -dname \"CN=localhost, OU=SecureTunnel, O=SecureTunnel, L=City, S=State, C=US\"");
            System.err.println("    -ext SAN=DNS:localhost,IP:127.0.0.1");
            System.exit(1);
        } else {
            System.out.println("Using existing certificate from: " + KEYSTORE_PATH);
        }
    }

    public static void main(String[] args) {
        TunnelServer server = new TunnelServer();
        server.start();
    }
}