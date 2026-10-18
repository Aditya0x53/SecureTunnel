package com.securetunnel.client;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

import com.securetunnel.shared.CertificateUtil;
import com.securetunnel.shared.MultiplexProtocol;
import com.securetunnel.shared.MultiplexProtocol.Frame;

public class Socks5Proxy {

    private static final int PORT = 1080;
    private static final String TUNNEL_SERVER_HOST = "127.0.0.1";
    private static final int TUNNEL_SERVER_PORT = 8443;
    private static final String TRUSTSTORE_PATH = "client.truststore";
    private static final String TRUSTSTORE_PASSWORD = "changeit";

    // SOCKS5 Constants
    private static final byte SOCKS_VERSION = 0x05;
    private static final byte METHOD_NO_AUTH = 0x00;
    private static final byte CMD_CONNECT = 0x01;
    private static final byte ATYP_IPV4 = 0x01;
    private static final byte ATYP_DOMAINNAME = 0x03;
    private static final byte ATYP_IPV6 = 0x04;
    private static final byte REP_SUCCESS = 0x00;
    private static final byte REP_SERVER_FAILURE = 0x01;
    private static final byte REP_CMD_NOT_SUPPORTED = 0x07;

    // Map of stream IDs to SOCKS client output streams
    private final Map<Integer, OutputStream> streamToClientOut = new ConcurrentHashMap<>();
    // Map of stream IDs to SOCKS client sockets (for closing)
    private final Map<Integer, Socket> streamToClientSocket = new ConcurrentHashMap<>();
    // Atomic counter for generating unique stream IDs
    private final AtomicInteger nextStreamId = new AtomicInteger(0);

    public void start() {
        System.out.println("Starting Local SOCKS5 Proxy on port " + PORT + " (connecting via SecureTunnel server at " + TUNNEL_SERVER_HOST + ":" + TUNNEL_SERVER_PORT + " with TLS 1.3 and Multiplexing)...");

        // Ensure truststore exists with server's certificate
        ensureTruststoreExists();

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                while (true) {
                    Socket clientSocket = serverSocket.accept();
                    executor.submit(() -> handleClient(clientSocket));
                }
            }
        } catch (IOException e) {
            System.err.println("Proxy exception: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void handleClient(Socket clientSocket) {
        try {
            InputStream in = clientSocket.getInputStream();
            OutputStream out = clientSocket.getOutputStream();

            if (!handleGreeting(in, out)) {
                clientSocket.close();
                return;
            }

            handleRequest(clientSocket, in, out);

        } catch (IOException e) {
            System.err.println("Client handling exception: " + e.getMessage());
        }
    }

    private boolean handleGreeting(InputStream in, OutputStream out) throws IOException {
        int version = in.read();
        if (version != SOCKS_VERSION) return false;

        int nMethods = in.read();
        if (nMethods <= 0) return false;

        byte[] methods = new byte[nMethods];
        int read = in.read(methods);
        if (read != nMethods) return false;

        boolean supportsNoAuth = false;
        for (byte method : methods) {
            if (method == METHOD_NO_AUTH) {
                supportsNoAuth = true;
                break;
            }
        }

        if (supportsNoAuth) {
            out.write(new byte[]{SOCKS_VERSION, METHOD_NO_AUTH});
            out.flush();
            return true;
        } else {
            out.write(new byte[]{SOCKS_VERSION, (byte) 0xFF});
            out.flush();
            return false;
        }
    }

    private void handleRequest(Socket clientSocket, InputStream in, OutputStream out) throws IOException {
        int version = in.read();
        int cmd = in.read();
        int rsv = in.read();
        int atyp = in.read();

        if (version != SOCKS_VERSION) return;

        if (cmd != CMD_CONNECT) {
            sendReply(out, REP_CMD_NOT_SUPPORTED, null, 0);
            clientSocket.close();
            return;
        }

        String targetAddress = "";
        byte[] addressBytes = null;

        if (atyp == ATYP_IPV4) {
            addressBytes = new byte[4];
            in.read(addressBytes);
            targetAddress = InetAddress.getByAddress(addressBytes).getHostAddress();
        } else if (atyp == ATYP_DOMAINNAME) {
            int domainLength = in.read();
            byte[] domainBytes = new byte[domainLength];
            in.read(domainBytes);
            targetAddress = new String(domainBytes, StandardCharsets.UTF_8);
            addressBytes = new byte[]{0,0,0,0};
        } else if (atyp == ATYP_IPV6) {
            addressBytes = new byte[16];
            in.read(addressBytes);
            targetAddress = InetAddress.getByAddress(addressBytes).getHostAddress();
        } else {
            sendReply(out, REP_SERVER_FAILURE, null, 0);
            clientSocket.close();
            return;
        }

        int portHigh = in.read();
        int portLow = in.read();
        int targetPort = ((portHigh & 0xFF) << 8) | (portLow & 0xFF);

        System.out.println("[Client] SOCKS request to connect to " + targetAddress + ":" + targetPort);

        try {
            // Create SSLContext that trusts the server's certificate
            SSLContext sslContext = CertificateUtil.createSSLContext(
                TRUSTSTORE_PATH,
                TRUSTSTORE_PASSWORD.toCharArray(),
                TRUSTSTORE_PATH,
                TRUSTSTORE_PASSWORD.toCharArray()
            );
            SSLSocketFactory sslSocketFactory = sslContext.getSocketFactory();

            // Connect to SecureTunnel server using TLS instead of plain TCP
            SSLSocket tunnelSocket = (SSLSocket) sslSocketFactory.createSocket(
                TUNNEL_SERVER_HOST, TUNNEL_SERVER_PORT);

            // Perform TLS handshake
            tunnelSocket.startHandshake();
            System.out.println("[Client] TLS handshake completed with tunnel server");

            // Process multiplexed frames from the tunnel server
            InputStream tunnelIn = tunnelSocket.getInputStream();
            OutputStream tunnelOut = tunnelSocket.getOutputStream();

            // Handle this SOCKS request by opening a new stream
            int streamId = allocateStreamId(clientSocket);
            System.out.println("[Client] Allocated stream ID " + streamId + " for SOCKS request to " + targetAddress + ":" + targetPort);

            // Send OPEN frame to request stream to target
            Frame openFrame = Frame.createOpenFrame(streamId, targetAddress, targetPort);
            tunnelOut.write(openFrame.serialize());
            tunnelOut.flush();

            // Start processing incoming frames from tunnel server
            Thread frameProcessor = Thread.ofVirtual().start(() -> {
                processTunnelFrames(tunnelIn, tunnelOut, streamId, clientSocket);
            });

            // Relay data from SOCKS client to tunnel server (will be sent as DATA frames)
            Thread clientToTunnelThread = Thread.ofVirtual().start(() -> {
                relayClientToTunnel(in, tunnelOut, streamId);
            });

            // Wait for threads to complete
            try {
                frameProcessor.join();
                clientToTunnelThread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            // Clean up
            tunnelSocket.close();
            clientSocket.close();

        } catch (Exception e) {
            System.err.println("Failed to connect to tunnel server via TLS: " + e.getMessage());
            e.printStackTrace();
            sendReply(out, REP_SERVER_FAILURE, addressBytes, targetPort);
            clientSocket.close();
        }
    }

    /**
     * Allocates a new stream ID and associates it with a SOCKS client socket.
     * @param clientSocket The SOCKS client socket
     * @return The allocated stream ID
     */
    private int allocateStreamId(Socket clientSocket) {
        int streamId = nextStreamId.getAndIncrement();
        try {
            streamToClientOut.put(streamId, clientSocket.getOutputStream());
            streamToClientSocket.put(streamId, clientSocket);
        } catch (IOException e) {
            // If we can't get the output stream, we'll still use the streamId
            // but relay will need to handle this case
            System.err.println("[Client] Warning: Could not get output stream for streamId " + streamId);
        }
        return streamId;
    }

    /**
     * Processes frames incoming from the tunnel server.
     * @param tunnelIn Input stream from tunnel server
     * @param tunnelOut Output stream to tunnel server
     * @param expectedStreamId The stream ID we're expecting data for (for initial correlation)
     * @param clientSocket The original SOCKS client socket
     */
    private void processTunnelFrames(InputStream tunnelIn, OutputStream tunnelOut, int expectedStreamId, Socket clientSocket) {
        try {
            // Frame parser state
            byte[] lengthBuffer = new byte[4]; // 4 bytes for frame length
            int lengthPos = 0;
            int expectedFrameLength = -1;
            byte[] frameBuffer = null;
            int framePos = 0;

            while (!Thread.currentThread().isInterrupted() && tunnelSocketIsValid(tunnelIn)) {
                // Read bytes until we have a complete frame
                int bytesRead = tunnelIn.read();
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
                            System.err.println("[Client] Invalid frame length: " + expectedFrameLength);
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
                        processTunnelFrame(tunnelOut, frameBuffer, clientSocket);

                        // Reset for next frame
                        expectedFrameLength = -1;
                        lengthPos = 0;
                    }
                }
            }
        } catch (IOException e) {
            // Connection closed or error
            System.err.println("[Client] Tunnel frame processing error: " + e.getMessage());
        } finally {
            cleanupClientConnection(clientSocket);
        }
    }

    private boolean tunnelSocketIsValid(InputStream tunnelIn) throws IOException {
        return tunnelIn != null;
    }

    /**
     * Processes a single frame from the tunnel server.
     * @param tunnelOut Output stream to send responses back to tunnel server
     * @param frameData The complete frame data (including length header)
     * @param clientSocket The original SOCKS client socket
     * @throws IOException If there's an I/O error
     */
    private void processTunnelFrame(OutputStream tunnelOut, byte[] frameData, Socket clientSocket) throws IOException {
        if (frameData.length < MultiplexProtocol.HEADER_SIZE) {
            System.err.println("[Client] Frame too short: " + frameData.length);
            return;
        }

        // Parse frame header
        byte type = frameData[4];
        int streamId = ((frameData[5] & 0xFF) << 24) |
                       ((frameData[6] & 0xFF) << 16) |
                       ((frameData[7] & 0xFF) << 8) |
                       (frameData[8] & 0xFF);

        int payloadStart = MultiplexProtocol.HEADER_SIZE;
        byte[] payload = new byte[frameData.length - payloadStart];
        System.arraycopy(frameData, payloadStart, payload, 0, payload.length);

        System.out.println("[Client] Received frame: type=0x" + Integer.toHexString(type & 0xFF) +
                          ", streamId=" + streamId + ", payloadLength=" + payload.length);

        // Handle the frame based on its type
        switch (type) {
            case MultiplexProtocol.FRAME_TYPE_DATA:
                handleTunnelDataFrame(streamId, payload, clientSocket);
                break;
            case MultiplexProtocol.FRAME_TYPE_CLOSE:
                handleTunnelCloseFrame(streamId, clientSocket);
                break;
            case MultiplexProtocol.FRAME_TYPE_PING:
                handleTunnelPingFrame(tunnelOut, streamId);
                break;
            default:
                System.err.println("[Client] Unknown frame type: 0x" + Integer.toHexString(type & 0xFF));
                break;
        }
    }

    private void handleTunnelDataFrame(int streamId, byte[] payload, Socket clientSocket) {
        OutputStream clientOut = streamToClientOut.get(streamId);
        if (clientOut != null && !clientSocket.isClosed()) {
            try {
                clientOut.write(payload);
                clientOut.flush();
            } catch (IOException e) {
                System.err.println("[Client] Error writing to SOCKS client for stream " + streamId + ": " + e.getMessage());
                // Remove the stream on error
                removeStream(streamId, clientSocket);
            }
        } else {
            System.err.println("[Client] DATA received for unknown or closed stream " + streamId);
        }
    }

    private void handleTunnelCloseFrame(int streamId, Socket clientSocket) {
        System.out.println("[Client] CLOSE received for stream " + streamId);
        removeStream(streamId, clientSocket);
    }

    private void handleTunnelPingFrame(OutputStream tunnelOut, int streamId) throws IOException {
        // Echo back the PING frame
        Frame pongFrame = MultiplexProtocol.Frame.createPingFrame(streamId);
        tunnelOut.write(pongFrame.serialize());
        tunnelOut.flush();
    }

    /**
     * Relays data from SOCKS client to tunnel server as DATA frames.
     * @param clientIn Input stream from SOCKS client
     * @param tunnelOut Output stream to tunnel server
     * @param streamId Stream ID for this connection
     */
    private void relayClientToTunnel(InputStream clientIn, OutputStream tunnelOut, int streamId) {
        try {
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = clientIn.read(buffer)) != -1) {
                // Create a DATA frame for this stream
                Frame dataFrame = MultiplexProtocol.Frame.createDataFrame(streamId,
                        java.util.Arrays.copyOf(buffer, bytesRead));
                tunnelOut.write(dataFrame.serialize());
                tunnelOut.flush();
            }
        } catch (IOException e) {
            // Client connection closed or error
            System.err.println("[Client] SOCKS client error for stream " + streamId + ": " + e.getMessage());
        } finally {
            // Clean up this stream when client connection ends
            removeStream(streamId, null); // null clientSocket means we don't try to access it
        }
    }

    /**
     * Removes a stream and closes associated resources.
     * @param streamId Stream ID to remove
     * @param clientSocket Optional SOCKS client socket to close (null if already handled elsewhere)
     */
    private void removeStream(int streamId, Socket clientSocket) {
        // Close client socket if provided and not already closed
        if (clientSocket != null) {
            try {
                if (!clientSocket.isClosed()) {
                    clientSocket.close();
                }
            } catch (IOException e) {
                // Ignore close errors
            }
        }

        // Remove client stream references
        streamToClientOut.remove(streamId);
        streamToClientSocket.remove(streamId);

        System.out.println("[Client] Stream " + streamId + " closed and cleaned up");
    }

    /**
     * Cleans up resources associated with a client socket when the connection ends.
     * @param clientSocket The SOCKS client socket to clean up
     */
    private void cleanupClientConnection(Socket clientSocket) {
        // Find and remove any streams associated with this client socket
        // This is a bit tricky without reverse mapping, but we'll rely on individual stream cleanup
        // when frame processing ends or errors occur
    }

    private void sendReply(OutputStream out, byte rep, byte[] bindAddr, int bindPort) throws IOException {
        out.write(SOCKS_VERSION);
        out.write(rep);
        out.write(0x00);
        out.write(ATYP_IPV4);

        if (bindAddr != null && bindAddr.length == 4) {
            out.write(bindAddr);
        } else {
            out.write(new byte[]{0,0,0,0});
        }

        out.write((bindPort >> 8) & 0xFF);
        out.write(bindPort & 0xFF);
        out.flush();
    }

    /**
     * Ensures that a truststore exists for the client to trust the server's certificate.
     * For Stage 4, truststore should be created externally using keytool.
     */
    private void ensureTruststoreExists() {
        File truststoreFile = new File(TRUSTSTORE_PATH);
        if (!truststoreFile.exists()) {
            System.err.println("WARNING: Truststore not found at: " + TRUSTSTORE_PATH);
            System.err.println("For proper TLS validation, please create a truststore containing the server's certificate:");
            System.err.println("  keytool -exportcert -alias " + "servertls" + " -keystore server.p12");
            System.err.println("    -storepass changeit -file server.cer");
            System.err.println("  keytool -importcert -alias servertls -keystore client.truststore");
            System.err.println("    -storepass changeit -trustcacerts -noprompt -file server.cer");
            System.err.println("Using trust-all fallback for development (NOT SECURE - for testing only)");
        } else {
            System.out.println("Using existing truststore from: " + TRUSTSTORE_PATH);
        }
    }
}