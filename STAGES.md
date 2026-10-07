# SecureTunnel — Development Stages

This document outlines the step-by-step development stages for building the SecureTunnel project. It is broken down into logical phases that build progressively from a basic CLI prototype to a fully packaged, secure UI application.

## Stage 1: Core SOCKS5 Proxy (CLI Prototype)
* **Goal**: Build the engine. Create a basic SOCKS5 CONNECT-only proxy.
* **Details**: Implement the RFC 1928 SOCKS5 handshake (greeting, method negotiation, CONNECT command).
* **Validation**: Test by running `curl --proxy socks5h://127.0.0.1:1080 http://example.com` and ensure traffic flows through.

## Stage 2: Basic TCP Proxy & Relay
* **Goal**: Establish the relay loop.
* **Details**: Implement the accept-connect-relay loop to forward traffic bi-directionally between the client and the target server.
* **Validation**: Ensure continuous streams (like long-lived TCP connections) remain stable.

## Stage 3: TLS 1.3 & mTLS Encryption
* **Goal**: Secure the tunnel.
* **Details**: Generate self-signed certificates using `keytool` with localhost/IP SANs. Wire up `SSLSocket` and `SSLServerSocket` using Java's JSSE stack to encrypt communication between the SecureTunnel Client and Server.
* **Validation**: Capture traffic with Wireshark and verify that the payload is encrypted (look for TLS ClientHello and encrypted application data).

## Stage 4: Framed Multiplexing Protocol
* **Goal**: Handle multiple streams over a single secure connection.
* **Details**: Design and implement a multiplexing protocol (stream IDs, OPEN, DATA, CLOSE, and PING frames) to avoid opening a new TLS socket for every connection.

## Stage 5: Java 21 Virtual Threads
* **Goal**: Scale concurrently.
* **Details**: Utilize `Executors.newVirtualThreadPerTaskExecutor()` to assign a virtual thread to each multiplexed stream, ensuring high concurrency without the overhead of OS threads.

## Stage 6: Authentication & Cryptography
* **Goal**: Secure access to the server.
* **Details**: Implement RFC 1929 username/password auth on the local listener. Implement PBKDF2 or BCrypt for secure password hashing and verification on the server.

## Stage 7: Rate Limiting
* **Goal**: Control bandwidth usage.
* **Details**: Implement a Token Bucket algorithm using atomics and schedulers to enforce bandwidth limits per user or globally.

## Stage 8: SQLite Persistence
* **Goal**: Store users, rules, and audit logs.
* **Details**: Set up Spring Boot (non-web) with `JdbcTemplate` and the SQLite JDBC driver. Enable Write-Ahead Logging (WAL) for concurrent reads.

## Stage 9: JavaFX Consoles & Spring Boot Integration
* **Goal**: Build the UIs.
* **Details**: Create JavaFX consoles for both the Client and Server. Wire Spring Dependency Injection into JavaFX controllers. Use `ApplicationEventPublisher` to push events (connections, bytes transferred, login failures) safely to the UI threads using `Platform.runLater`.

## Stage 10: Build, Package & Verify
* **Goal**: Prepare for distribution.
* **Details**: Structure as a Maven multi-module project (client, server, shared). Use `jpackage` to generate native installers (.msi/.exe). Perform final end-to-end testing and Wireshark verification.
