# 🛡️ SecureTunnel — Unified Desktop VPN Application

A high-performance, single-application encrypted desktop VPN and proxy system built with **Java 21/25+**, **Spring Boot 3.2.4**, and **JavaFX 21**.

---

## 🌟 Key Features

- **Single Unified Desktop App**: No need to manage server and client separately. Launching the desktop application automatically manages and orchestrates the background encryption engine.
- **Universal Multi-Protocol Proxy**: Listens on local port `1080` and auto-negotiates:
  - **SOCKS5** (full RFC 1928 compliance)
  - **HTTP CONNECT** (transparent HTTPS tunneling for modern web browsers)
  - **Plain HTTP Proxy** (rewriting proxy requests to absolute URIs)
- **High-Grade Encryption**: **TLS 1.3** end-to-end transport encryption with authenticated session keys.
- **Multiplexed Virtual Threads (Project Loom)**: Thousands of concurrent browser streams multiplexed over a single persistent TLS connection using custom binary frame headers (OPEN, DATA, CLOSE, PING, AUTH).
- **Seamless Web Browsing**:
  - Automatically configures Windows system proxy (`127.0.0.1:1080`).
  - One-click **"Launch Web Browser"** button in GUI spawns Microsoft Edge or Google Chrome routed directly through the encrypted tunnel with the `--proxy-server` flag.
- **Modern Dark-Theme JavaFX Dashboard**:
  - Big circular Connect/Disconnect VPN hero toggle button with active glow effects.
  - Live real-time speed metrics (Download speed, Upload speed, Latency/Ping, Active streams, Total transferred).
  - Dynamic 25-second rolling throughput line chart.
  - Live active connections inspector table.
  - Security audit logs with level filtering.

---

## 🚀 How to Run

### 1. One-Click Launch (Recommended)
Double-click `Run-SecureTunnel-VPN.bat` in the project root, or execute:
```powershell
.\Run-SecureTunnel-VPN.ps1
```

### 2. Manual Command Line Launch
```bash
# Launch GUI Desktop Application
java -jar client/target/client-1.0-SNAPSHOT.jar

# Or Launch Headless / CLI Mode
java -jar client/target/client-1.0-SNAPSHOT.jar --cli
```

---

## 🌐 Browsing Through the VPN

1. Open the SecureTunnel VPN application.
2. Click the large circular **CONNECT** button.
3. Once connected (**CONNECTED — YOU ARE PROTECTED**), choose either:
   - Click the **"🌐 Launch Web Browser"** button directly in the application to launch Edge/Chrome connected through the tunnel.
   - Or simply open your regular browser (Chrome, Edge, Firefox, Brave). Since Windows system proxy is automatically configured to `127.0.0.1:1080`, all browser traffic will route through the tunnel.
4. Verify by navigating to [https://httpbin.org/ip](https://httpbin.org/ip) or any website.

---

## 🛠️ Build from Source

```bash
mvn clean package -DskipTests
```

### Modules:
- **`shared`**: Protocol frame definitions (`MultiplexProtocol`), PBKDF2 hashing, Rate limiters, TLS Certificate utils.
- **`server`**: Spring Boot backend gateway engine, SQLite audit & session registry, access rule engine, TLS 1.3 server listener (`:8443`).
- **`client`**: JavaFX desktop UI, Universal Proxy listener (`:1080`), embedded gateway process controller, Windows registry proxy manager.
