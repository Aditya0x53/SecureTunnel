# SecureTunnel — Implementation Summary

## Architecture & System Overview

SecureTunnel is a SOCKS5 encrypted proxy and traffic monitor implementing high-performance tunneling, strong authentication, access control policies, rate limiting, and real-time desktop observability using Java 21, Spring Boot (non-web), and JavaFX.

```
[Client Application (Browser/curl)]
         |
         | SOCKS5 (RFC 1928 / RFC 1929) on 127.0.0.1:1080
         v
[SecureTunnel Client Console (JavaFX)]
         |
         | TLS 1.3 Encrypted Multiplexed Tunnel (Port 8443)
         | Frames: AUTH, AUTH_RESPONSE, OPEN, DATA, CLOSE, PING
         v
[SecureTunnel Server Console (JavaFX)]
    ├── Authentication (PBKDF2, Account Lockout)
    ├── Access Rule Engine (*.example.com, Port Ranges, ALLOW/DENY)
    ├── Token Bucket Rate Limiting (Per-user & Global)
    └── SQLite Persistence (WAL mode, Users, Rules, Audit Logs)
         |
         | Plain TCP / Target Protocol
         v
[Target Web Server / Internet]
```

---

## Stages Implementation Matrix

| Stage | Feature Area | Key Classes & Resources | Status |
|---|---|---|---|
| **Stage 1** | Core SOCKS5 Proxy | RFC 1928 handshake, greeting, IPv4/IPv6/Domain resolution | ✅ Complete |
| **Stage 2** | Bidirectional TCP Relay | Virtual thread bi-directional streams | ✅ Complete |
| **Stage 3** | TLS 1.3 Encryption | `CertificateUtil`, `server.p12`, `client.truststore` | ✅ Complete |
| **Stage 4** | Multiplexing Protocol | `MultiplexProtocol` (Header: length, type, streamId, payload) | ✅ Complete |
| **Stage 5** | Virtual Threads | Java 21 `Executors.newVirtualThreadPerTaskExecutor()` | ✅ Complete |
| **Stage 6** | Authentication & Cryptography | `PasswordUtil` (PBKDF2-HMAC-SHA256), `AuthenticationService`, `AccountLockoutService` | ✅ Complete |
| **Stage 7** | Bandwidth Rate Limiting | `TokenBucketRateLimiter`, `BandwidthAccountingService` | ✅ Complete |
| **Stage 8** | Persistence & Access Rules | SQLite with WAL, `schema.sql`, `UserRepository`, `RuleRepository`, `AuditRepository`, `AccessRuleEngine` | ✅ Complete |
| **Stage 9** | JavaFX Desktop Consoles | `ServerConsoleApp`, `MainController`, `ClientConsoleApp`, `ClientController`, FXML & CSS | ✅ Complete |
| **Stage 10** | Packaging & Verification | Multi-module Maven fat JARs (`client-1.0-SNAPSHOT.jar`, `server-1.0-SNAPSHOT.jar`), `VerifyAllStages` | ✅ Complete |

---

## How to Run

### 1. Run Server Console
```bash
# GUI Mode (with JavaFX desktop console)
java -jar server/target/server-1.0-SNAPSHOT.jar

# Or CLI Mode (headless)
java -jar server/target/server-1.0-SNAPSHOT.jar --cli
```

### 2. Run Client Console
```bash
# GUI Mode
java -jar client/target/client-1.0-SNAPSHOT.jar

# Or CLI Mode
java -jar client/target/client-1.0-SNAPSHOT.jar --cli
```

### 3. Test Proxy via curl
```bash
curl --socks5-hostname 127.0.0.1:1080 http://example.com
```

### 4. Default Admin Credentials
- **Username**: `admin`
- **Password**: `admin`
