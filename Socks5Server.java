
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Socks5Server {

    private static final int PORT = 1080;
    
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
    
    public static void main(String[] args) {
        System.out.println("Starting SOCKS5 Server on port " + PORT + " using Virtual Threads...");
        
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            // Using Java 21 Virtual Threads
            try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                while (true) {
                    Socket clientSocket = serverSocket.accept();
                    executor.submit(() -> handleClient(clientSocket));
                }
            }
        } catch (IOException e) {
            System.err.println("Server exception: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    private static void handleClient(Socket clientSocket) {
        try {
            InputStream in = clientSocket.getInputStream();
            OutputStream out = clientSocket.getOutputStream();
            
            // 1. Handshake - Greeting
            if (!handleGreeting(in, out)) {
                clientSocket.close();
                return;
            }
            
            // 2. Handshake - Request (Connect)
            handleRequest(clientSocket, in, out);
            
        } catch (IOException e) {
            System.err.println("Client handling exception: " + e.getMessage());
        }
    }
    
    private static boolean handleGreeting(InputStream in, OutputStream out) throws IOException {
        int version = in.read();
        if (version != SOCKS_VERSION) {
            return false;
        }
        
        int nMethods = in.read();
        if (nMethods <= 0) return false;
        
        byte[] methods = new byte[nMethods];
        int read = in.read(methods);
        if (read != nMethods) return false;
        
        // We only support NO_AUTH for this prototype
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
            out.write(new byte[]{SOCKS_VERSION, (byte) 0xFF}); // NO ACCEPTABLE METHODS
            out.flush();
            return false;
        }
    }
    
    private static void handleRequest(Socket clientSocket, InputStream in, OutputStream out) throws IOException {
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
            // We just set dummy addressBytes for the reply for simplicity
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
        
        System.out.println("Connecting to " + targetAddress + ":" + targetPort);
        
        try {
            Socket targetSocket = new Socket(targetAddress, targetPort);
            
            // Send success reply
            sendReply(out, REP_SUCCESS, targetSocket.getLocalAddress().getAddress(), targetSocket.getLocalPort());
            
            // Start relaying traffic in both directions
            Thread t1 = Thread.ofVirtual().start(() -> relay(in, targetSocket));
            Thread t2 = Thread.ofVirtual().start(() -> relay(targetSocket, out, clientSocket));
            
            t1.join();
            t2.join();
            
            targetSocket.close();
            clientSocket.close();
            
        } catch (Exception e) {
            System.err.println("Failed to connect to target: " + e.getMessage());
            sendReply(out, REP_SERVER_FAILURE, addressBytes, targetPort);
            clientSocket.close();
        }
    }
    
    private static void sendReply(OutputStream out, byte rep, byte[] bindAddr, int bindPort) throws IOException {
        out.write(SOCKS_VERSION);
        out.write(rep);
        out.write(0x00); // RSV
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
    
    private static void relay(InputStream source, Socket targetSocket) {
        try {
            OutputStream dest = targetSocket.getOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = source.read(buffer)) != -1) {
                dest.write(buffer, 0, read);
                dest.flush();
            }
        } catch (IOException e) {
            // Ignored, connection closed
        } finally {
            try {
                targetSocket.close();
            } catch (IOException e) {}
        }
    }
    
    private static void relay(Socket targetSocket, OutputStream dest, Socket clientSocket) {
        try {
            InputStream source = targetSocket.getInputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = source.read(buffer)) != -1) {
                dest.write(buffer, 0, read);
                dest.flush();
            }
        } catch (IOException e) {
            // Ignored, connection closed
        } finally {
            try {
                clientSocket.close();
            } catch (IOException e) {}
        }
    }
}
