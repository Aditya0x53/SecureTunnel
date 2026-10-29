# SecureTunnel — Development Stages

This document outlines the step-by-step development stages for building the SecureTunnel project. It is broken down into logical phases that build progressively from a basic CLI prototype to a fully packaged, secure UI application.

## Stage 1: Core SOCKS5 Proxy (CLI Prototype) — [COMPLETED]
* **Goal**: Build the engine. Create a basic SOCKS5 CONNECT-only proxy.
* **Details**: Implement the RFC 1928 SOCKS5 handshake (greeting, method negotiation, CONNECT command).
* **Validation**: Tested by running `curl --proxy socks5h://127.0.0.1:1080 http://example.com` and ensure traffic flows through.

## Stage 2: Basic TCP Proxy & Relay — [COMPLETED]
* **Goal**: Establish the relay loop.
* **Details**: Implement the accept-connect-relay loop to forward traffic bi-directionally between the client and the target server.
* **Validation**: Continuous TCP streams remain stable.

## Stage 3: TLS 1.3 & mTLS Encryption — [COMPLETED]
* **Goal**: Secure the tunnel.
* **Details**: Generated certificates using `keytool` with localhost/IP SANs (`server.p12` and `client.truststore`). Wired up `SSLSocket` and `SSLServerSocket` using Java's JSSE stack with `CertificateUtil` to encrypt communication between the SecureTunnel Client and Server over TLS 1.3.
* **Validation**: Captured traffic shows TLS 1.3 ClientHello and encrypted application data.

## Stage 4: Framed Multiplexing Protocol — [COMPLETED]
* **Goal**: Handle multiple streams over a single secure connection.
* **Details**: Designed and implemented `MultiplexProtocol` (4-byte length prefix, 1-byte frame type, 4-byte stream ID, payload). Supports `OPEN (0x00)`, `DATA (0x01)`, `CLOSE (0x02)`, `PING (0x03)`, `AUTH (0x04)`, and `AUTH_RESPONSE (0x05)` frames over a persistent TLS 1.3 tunnel connection.

## Stage 5: Java 21 Virtual Threads — [COMPLETED]
* **Goal**: Scale concurrently.
* **Details**: Utilized `Executors.newVirtualThreadPerTaskExecutor()` and `Thread.ofVirtual()` throughout the proxy listener, tunnel connection reader, and target stream relay loops.

## Stage 6: Authentication & Cryptography — [COMPLETED]
* **Goal**: Secure access to the server.
* **Details**: 
  - Implemented `PasswordUtil` with PBKDF2WithHmacSHA256 (210,000 iterations, 16-byte random salt, constant-time verification).
  - Implemented `AuthenticationService` and `AccountLockoutService` (lockout after 5 failed attempts for 15 minutes).
  - Tunnel-level authentication via `AUTH` and `AUTH_RESPONSE` frames.
  - SOCKS5 listener supports both `NO_AUTH (0x00)` and RFC 1929 `USER_PASS (0x02)` sub-negotiation.

## Stage 7: Rate Limiting — [COMPLETED]
* **Goal**: Control bandwidth usage.
* **Details**: Implemented lock-free `TokenBucketRateLimiter` using `AtomicLong` counters. Supports per-user bandwidth limits and global server bandwidth limits configured in `BandwidthAccountingService`.

## Stage 8: SQLite Persistence — [COMPLETED]
* **Goal**: Store users, rules, and audit logs.
* **Details**: 
  - Configured SQLite with Spring Boot `JdbcTemplate` and enabled Write-Ahead Logging (`PRAGMA journal_mode=WAL;`).
  - Implemented `schema.sql` with `users`, `access_rules`, `audit_log`, and `connection_log` tables.
  - Implemented `UserRepository`, `RuleRepository`, and `AuditRepository`.
  - Built `AccessRuleEngine` to enforce priority-based ALLOW and DENY access rules with wildcard host patterns (`*.domain.com`) and port ranges.

## Stage 9: JavaFX Consoles & Spring Boot Integration — [COMPLETED]
* **Goal**: Build modern desktop user interfaces.
* **Details**:
  - **Server Console**:
    - Dashboard tab with stat cards (Online Users, Active Connections, Total Sent/Recv) and real-time bandwidth `LineChart`.
    - Live Connections table with Disconnect action.
    - Users tab with Add, Edit, Delete, and Enable/Disable account management.
    - Rules tab with priority, action, host pattern, and port range configuration.
    - Audit Log tab with username and event type filtering and CSV export.
    - Settings tab with read-only server configuration inspection.
  - **Client Console**:
    - Connection panel with Server Host, Port, Local SOCKS Port, Credentials, and Start/Stop toggle.
    - Live status bar with connection indicator, RTT latency, active stream count, and transferred bytes.
    - Active Proxied Streams table and scrolling activity log with level filter.
  - Integrated Spring DI (`@Component`, `@Autowired`) with JavaFX using `loader.setControllerFactory(springContext::getBean)`.
  - Dark modern theme CSS for both consoles.

## Stage 10: Build, Package & Verify — [COMPLETED]
* **Goal**: Build and package the system.
* **Details**:
  - Multi-module Maven setup (`shared`, `client`, `server`, and parent pom).
  - Spring Boot fat executable jars generated with embedded dependencies.
  - Verified with `VerifyAllStages` test suite covering authentication, token bucket rate limiting, and multiplex frame serialization.
