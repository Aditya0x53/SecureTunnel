# SecureTunnel — Learning Resources

Curated articles, videos, and references matched to the PRD and Tech Stack documents.
Organized in the order you'll need them while building. Start with Phase 1; each phase builds on the last.

---

## Phase 1 — SOCKS5 Protocol (the heart of the client)

**Read the specs first — they're short and this project literally implements them:**

| Resource | Type | Why |
|---|---|---|
| [RFC 1928 — SOCKS Protocol v5](https://www.rfc-editor.org/info/rfc1928) | Spec | The protocol itself: greeting, method negotiation, CONNECT, address types. ~15 pages. |
| [RFC 1929 — Username/Password Auth for SOCKS5](https://www.rfc-editor.org/info/rfc1929) | Spec | The exact auth sub-negotiation you'll implement on the local listener. |
| [SOCKS Protocol Deep Dive (byteful.com)](https://byteful.com/blog/socks-deep-dive) | 3-part article series | Walks through implementing the entire SOCKS5 protocol, including state representation. Best practical companion to the RFC. |
| [Understanding the SOCKS Protocol (trickster.dev)](https://www.trickster.dev/post/understanding-socks-protocol/) | Article | Clear conceptual overview of "outsourcing" a TCP connection to a proxy. |
| [SOCKS5 — A Proxy Protocol (Medium)](https://medium.com/@nimit95/socks-5-a-proxy-protocol-b741d3bec66c) | Article | Byte-level walkthrough of the handshake messages. |

## Phase 2 — Building a TCP Proxy / Relay (the engine)

| Resource | Type | Why |
|---|---|---|
| [How to Build a TCP Proxy — Robert Heaton](https://robertheaton.com/2018/08/31/how-to-build-a-tcp-proxy-1/) | 4-part series | The single best introduction to proxy design: accept, handshake, bidirectional relay, error handling. |
| [Simple TCP Multiplexing Protocol (gist)](https://gist.github.com/natevw/f7934b0f0ef49d8254b6) | Design doc | Many streams over one socket — maps directly to your OPEN / DATA / CLOSE / PING frame design. |
| [Building a TCP Proxy — Black Hat Python (YouTube)](https://www.youtube.com/watch?v=D9UvxHYChD8) | Video | Python, but the accept-connect-relay loop transfers 1:1 to Java. |
| [Unlocking QUIC's proxying potential with MASQUE (Cloudflare)](https://blog.cloudflare.com/unlocking-quic-proxying-potential/) | Article | How a production team designs tunneling — good for motivation and vocabulary. |

## Phase 3 — Java 21 Networking & Concurrency (virtual threads!)

Your PRD calls for one virtual thread per stream — these cover exactly that:

| Resource | Type | Why |
|---|---|---|
| [Virtual Threads — Official Java 21 Docs](https://docs.oracle.com/en/java/javase/21/core/virtual-threads.html) | Docs | Authoritative: when to use them, pinning pitfalls, `Executors.newVirtualThreadPerTaskExecutor()`. |
| [Structured Concurrency & StructuredTaskScope (Happy Coder)](https://www.happycoders.eu/java/structured-concurrency-structuredtaskscope/) | Deep article | Managing each stream's read/write threads as one structured unit. |
| [Virtual Threads Complete Guide (Marc Nuri)](https://blog.marcnuri.com/java-virtual-threads-project-loom-complete-guide) | Article | Internals + best practices, with examples. |
| [Sip of Java: Virtual Threads (inside.java)](https://inside.java/2024/02/04/sip094/) | Short article | Quick official overview from the Java team. |

## Phase 4 — TLS 1.3, mTLS, and Certificates (the encryption)

| Resource | Type | Why |
|---|---|---|
| [TLS/SSL for Java Developers: A Practical Guide](https://www.the-main-thread.com/p/tls-ssl-java-quarkus-guide) | Article | KeyStore vs TrustStore, `SSLSocket`/`SSLServerSocket`, TLS 1.3 — exactly your JSSE stack. |
| [Hakky54/mutual-tls-ssl (GitHub)](https://github.com/Hakky54/mutual-tls-ssl) | Hands-on repo | Runnable one-way and mutual TLS examples with keytool commands. Clone it and run it. |
| [Keystore vs Truststore — How Certificate Chains Work](https://dev.to/sanjayghosh/keystore-vs-truststore-how-ssl-certificate-chain-actually-works-with-java-examples-3hj5) | Article | The #1 concept people get wrong when wiring up mTLS. |
| [keytool: Self-Signed PKCS12 with localhost/IP SANs](https://www.golinuxcloud.com/keytool-self-signed-certificate-localhost-san/) | Tutorial | Generate the server keystore + client truststore for your tunnel, correctly (with SANs). |

## Phase 5 — Cryptography (password hashing & the optional custom handshake)

| Resource | Type | Why |
|---|---|---|
| [Java AES Encryption & Decryption (Baeldung)](https://www.baeldung.com/java-aes-encryption-decryption) | Tutorial | AES-GCM with `javax.crypto`: IV handling, GCM tags, key generation. |
| [Java AES-GCM with IV prefix (mkyong)](https://mkyong.com/java/java-aes-encryption-and-decryption/) | Tutorial | Concrete AES/GCM/NoPadding code — the pattern for frame encryption if you do the custom handshake. |

> For PBKDF2 password hashing (`PBKDF2WithHmacSHA256`), the Baeldung article's JCA section plus the [PBKDF2 + AES-256 Stack Overflow walkthrough](https://stackoverflow.com/questions/64295501/encryption-and-decryption-with-pbkdf2-and-aes256-practical-example-needed-ho) cover salt + iteration-count practice. `BCrypt` via `spring-security-crypto` needs no crypto knowledge at all — just one class.

## Phase 6 — Rate Limiting (token bucket)

| Resource | Type | Why |
|---|---|---|
| [Rate Limiting Algorithms Explained with Code (AlgoMaster)](https://blog.algomaster.io/p/rate-limiting-algorithms-explained-with-code) | Article | Token bucket vs leaky bucket vs fixed/sliding window, with implementations. |
| [Rate limiting using the Token Bucket algorithm (dev.to)](https://dev.to/satrobit/rate-limiting-using-the-token-bucket-algorithm-3cjh) | Article | Minimal token-bucket implementation — translate to atomics + scheduler. |
| [Design a Rate Limiter (ByteByteGo)](https://bytebytego.com/courses/system-design-interview/design-a-rate-limiter) | Article/chapter | System-design view; great diagrams for your report/demo. |
| [Token Bucket Rate Limiter in Java (YouTube)](https://www.youtube.com/watch?v=cfF6nXIpDwE) | Video | Java code walkthrough of the algorithm. |

## Phase 7 — JavaFX Consoles (both UIs)

| Resource | Type | Why |
|---|---|---|
| [JavaFX GUI Full Course — Bro Code (YouTube)](https://www.youtube.com/watch?v=9XJicRt_FaI) | ~4h video course | The go-to beginner course: setup, Scene Builder, controls, TableView, CSS. Watch once, then use as reference. |
| [code.makery.ch JavaFX Tutorial](https://code.makery.ch/library/javafx-tutorial/) | Guided tutorial (8 parts) | Build a complete app with FXML, TableView, charts, CSS — the closest match to your console requirements. |
| [Realtime Charts with JavaFX (Level Up Coding)](https://levelup.gitconnected.com/realtime-charts-with-javafx-ed33c46b9c8d) | Article | Live-updating LineChart — exactly what your bandwidth graph needs. |
| [JavaFX LineChart (Jenkov)](https://jenkov.com/tutorials/javafx/linechart.html) | Reference | Concise LineChart + AreaChart API reference. |
| [JavaFX on dev.java](https://dev.java/learn/javafx/) | Official docs | Installation, JavaFX Maven plugin, module setup. |

> **Key pattern for your app:** network threads must never touch the UI directly — read up on `Platform.runLater` and observable properties (covered in all resources above).

## Phase 8 — Spring Boot (non-web) + JavaFX Integration

| Resource | Type | Why |
|---|---|---|
| [Creating Modern Desktop Apps with JavaFX and Spring Boot (BellSoft)](https://bell-sw.com/blog/creating-modern-desktop-apps-with-javafx-and-spring-boot/) | Article (2025) | Current, end-to-end: DI into controllers, lifecycle, no web starter. |
| [Tutorial: Reactive Spring Boot — A JavaFX Spring Boot Application (JetBrains)](https://blog.jetbrains.com/idea/2019/11/tutorial-reactive-spring-boot-a-javafx-spring-boot-application/) | 4-part series | Part 3 wires Spring DI into JavaFX; [Part 4](https://blog.jetbrains.com/idea/2019/11/tutorial-reactive-spring-boot-a-javafx-line-chart/) pushes live data into a JavaFX LineChart — literally your server console. |
| [When Spring met FX — Devoxx (YouTube)](https://www.youtube.com/watch?v=IxCfpxxS88w) | Conference talk | Lifecycle management + event-driven UI updates with Spring events (`ApplicationEventPublisher`). |
| [JavaFX Weaver (vojtechruzicka.com)](https://www.vojtechruzicka.com/javafx-spring-boot/) | Article | Optional library that removes FXML/Spring boilerplate. |

> Use `ApplicationEventPublisher` for connection-opened / bytes-transferred / login-failed events exactly as your Tech Stack doc specifies — the Devoxx talk and JetBrains series show this pattern.

## Phase 9 — SQLite Persistence

| Resource | Type | Why |
|---|---|---|
| [Spring JDBC + SQLite with WAL mode (jilles.me)](https://jilles.me/setting-up-spring-jdbc-and-sqlite-with-write-ahead-logging-mode/) | Article | The best match for your stack: Spring Boot + `JdbcTemplate` + sqlite-jdbc, including WAL for concurrent reads. |
| [Spring Boot with SQLite (Baeldung)](https://www.baeldung.com/spring-boot-sqlite) | Tutorial | Driver, datasource config, dialect gotchas. |
| [Accessing Relational Data with JDBC (spring.io)](https://spring.io/guides/gs/relational-data-access) | Official guide | `JdbcTemplate` fundamentals straight from Spring. |

## Phase 10 — Build, Package & Verify

**Maven multi-module** (client / server / shared-protocol modules):
- [Multi-Module Project with Maven (Baeldung)](https://www.baeldung.com/maven-multi-module)
- [Official Maven Guide: Multiple Modules](https://maven.apache.org/guides/mini/guide-multiple-modules.html)

**jpackage native installers** (.msi/.exe/.deb/.dmg):
- [JPackage: Create MSI/EXE Installers (howtodoinjava)](https://howtodoinjava.com/devops/jpackage-plugin-example/)
- [Packaging a JavaFX app with jpackage (YouTube)](https://www.youtube.com/watch?v=-ve41xx2JJI)

**Wireshark — proving the tunnel is encrypted** (your PRD's evaluator persona):
- [Wireshark Wiki: TLS](https://wiki.wireshark.org/TLS) — filters like `tls.handshake.type == 1` to show ClientHello
- [Wireshark Tutorial: Decrypting HTTPS (Unit 42)](https://unit42.paloaltonetworks.com/wireshark-tutorial-decrypting-https-traffic/)
- [TLS Handshake Deep Dive with Wireshark — David Bombal (YouTube)](https://davidbombal.com/tls-handshake-deep-dive-and-decryption-with-wireshark/)

---

## Suggested build order (matches the phases)

1. **CLI prototype first, no UI**: SOCKS5 CONNECT-only proxy → test with `curl --proxy socks5h://127.0.0.1:1080 http://example.com`
2. Add TLS with a self-signed cert (keytool) between a minimal client and server
3. Add the framed multiplexing protocol (stream ID + OPEN/DATA/CLOSE/PING)
4. Add virtual threads per stream, then auth + rules + token-bucket limits
5. SQLite persistence for users/rules/audit
6. JavaFX consoles last (events → charts → tables)
7. jpackage + Wireshark demo for the final evaluation

## Reference implementations worth reading (not copying)

- [Hakky54/mutual-tls-ssl](https://github.com/Hakky54/mutual-tls-ssl) — TLS setup done right in Java
- **microsocks** (C, ~500 lines) — the smallest real SOCKS5 server; great for seeing the whole flow
- **dante / gost / glider** — production tunnel proxies with auth + rules, for architecture inspiration
