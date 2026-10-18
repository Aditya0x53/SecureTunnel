SECURE TUNNEL PIPELINE DIAGRAM (After Stages 2 & 3)
====================================================

[CLIENT SIDE]                                       [SERVER SIDE]                                       [TARGET SERVER]
                                                                                                          
+------------------+    SOCKS5 (plain)    +------------------+    TLS 1.3 Encrypted    +------------------+    TCP (plain)    +------------------+
|                  | -----------------> |                  | <====================> |                  | -------------> |                  |
|  SOCKS5 Client   |                    |  TLS Client      |                        |  TLS Server      |                |  Target Server   |
|  (Local Proxy)   |                    |  (Outbound)      |                        |  (Inbound)       |                |                  |
|                  | <----------------- |                  | <====================> |                  | <------------- |                  |
|                  |    SOCKS5 (plain)    |                  |    TLS 1.3 Encrypted    |                  |    TCP (plain)    |                  |
+------------------+                     +------------------+                        +------------------+                 +------------------+
                                                                                                          
Legend:
---------
SOCKS5 (plain):    Standard SOCKS5 protocol communication (client to local proxy)
TLS 1.3 Encrypted: Secure communication using TLS 1.3 between client and tunnel server
TCP (plain):       Standard TCP communication between tunnel server and target

Flow Description:
-----------------
1. Client application connects to local SOCKS5 proxy on port 1080
2. Client sends SOCKS5 CONNECT request to proxy (hostname:port)
3. Proxy validates SOCKS5 handshake and establishes TLS connection to tunnel server
4. Proxy sends target hostname and port to tunnel server over TLS
5. Tunnel server decrypts message, connects to target server
6. Tunnel server sets up bidirectional relay:
   - Client <---> TLS <---> Tunnel Server <---> TCP <---> Target Server
   - Client ---> TLS ---> Tunnel Server ---> TCP ---> Target Server
   - Client <--- TLS <--- Tunnel Server <--- TCP <--- Target Server
7. Data flows bidirectionally between client and target server through the encrypted tunnel

Security Features:
-----------------
✓ Authentication: Server authenticates itself to client via X.509 certificate
✓ Encryption: All client-tunnel server traffic encrypted with TLS 1.3
✓ Integrity: TLS provides message integrity protection
✓ Forward Secrecy: TLS 1.3 provides forward secrecy

Limitations (to be addressed in later stages):
-------------------------------------------
✗ Client does not authenticate to server (one-way auth only)
✗ Target server connection is not encrypted (plain TCP)
✗ No username/password authentication (Stage 6)
✗ No multiplexing (Stage 4)
✗ No virtual threads for target connections (Stage 5)
"""