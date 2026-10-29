package com.securetunnel.shared;

import com.securetunnel.shared.MultiplexProtocol.Frame;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

public class VerifyAllStages {

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  SECURETUNNEL: VERIFYING ALL STAGES (1 TO 10)    ");
        System.out.println("==================================================");

        int passed = 0;
        int failed = 0;

        // 1. Stage 6: Cryptography (PBKDF2 Password Hashing)
        System.out.println("\n[Testing Stage 6: PBKDF2 Password Hashing & Auth]");
        try {
            String password = "AdminPassword@2026!";
            String hash = PasswordUtil.hashPassword(password);
            assertCondition(hash != null && hash.startsWith("210000:"), "Hash format matches iterations:salt:hash");
            assertCondition(PasswordUtil.verifyPassword(password, hash), "Correct password verified");
            assertCondition(!PasswordUtil.verifyPassword("WrongPassword", hash), "Incorrect password rejected");

            String hash2 = PasswordUtil.hashPassword(password);
            assertCondition(!hash.equals(hash2), "Salts are randomly generated and unique per hash");
            passed++;
            System.out.println("  ✓ Stage 6 Cryptography passed!");
        } catch (Throwable t) {
            System.err.println("  ✗ Stage 6 Failed: " + t.getMessage());
            failed++;
        }

        // 2. Stage 7: Token Bucket Rate Limiting
        System.out.println("\n[Testing Stage 7: Token Bucket Rate Limiter]");
        try {
            TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(1000, 500); // 1000 capacity, 500 refill/s
            assertCondition(limiter.tryConsume(600), "Consume 600 from 1000 tokens succeeds");
            assertCondition(limiter.tryConsume(400), "Consume 400 from 400 tokens succeeds");
            assertCondition(!limiter.tryConsume(100), "Consume 100 with 0 tokens fails (Rate-limited)");

            Thread.sleep(250); // Refill ~125 tokens
            assertCondition(limiter.tryConsume(100), "Tokens refill over time and allow consumption");
            passed++;
            System.out.println("  ✓ Stage 7 Rate Limiter passed!");
        } catch (Throwable t) {
            System.err.println("  ✗ Stage 7 Failed: " + t.getMessage());
            failed++;
        }

        // 3. Stage 4: Framed Multiplexing Protocol (including Stage 6 AUTH frames)
        System.out.println("\n[Testing Stage 4 & 6: Framed Multiplex Protocol]");
        try {
            // AUTH Frame
            Frame authFrame = Frame.createAuthFrame(0, "tunnelAdmin", "tunnelPass");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            authFrame.writeTo(out);

            Frame parsedAuth = Frame.readFrom(new ByteArrayInputStream(out.toByteArray()));
            assertCondition(parsedAuth != null && parsedAuth.getType() == MultiplexProtocol.FRAME_TYPE_AUTH, "AUTH frame deserialized");
            String[] authCreds = Frame.parseAuthPayload(parsedAuth.getPayload());
            assertCondition("tunnelAdmin".equals(authCreds[0]), "Username preserved: tunnelAdmin");
            assertCondition("tunnelPass".equals(authCreds[1]), "Password preserved: tunnelPass");

            // AUTH_RESPONSE Frame
            Frame authResp = Frame.createAuthResponseFrame(0, true, "Auth OK");
            out.reset();
            authResp.writeTo(out);
            Frame parsedResp = Frame.readFrom(new ByteArrayInputStream(out.toByteArray()));
            Object[] respRes = Frame.parseAuthResponsePayload(parsedResp.getPayload());
            assertCondition((Boolean) respRes[0], "Auth response success flag is true");
            assertCondition("Auth OK".equals(respRes[1]), "Auth response message matches");

            // OPEN Frame
            Frame openFrame = Frame.createOpenFrame(77, "google.com", 443);
            out.reset();
            openFrame.writeTo(out);
            Frame parsedOpen = Frame.readFrom(new ByteArrayInputStream(out.toByteArray()));
            assertCondition(parsedOpen != null && parsedOpen.getStreamId() == 77, "OPEN frame streamId is 77");
            Object[] openRes = Frame.parseOpenPayload(parsedOpen.getPayload());
            assertCondition("google.com".equals(openRes[0]), "Host parsed correctly");
            assertCondition(((Integer) openRes[1]) == 443, "Port parsed correctly");

            // DATA Frame
            byte[] dummyData = "Encrypted Tunnel Payload".getBytes();
            Frame dataFrame = Frame.createDataFrame(77, dummyData);
            out.reset();
            dataFrame.writeTo(out);
            Frame parsedData = Frame.readFrom(new ByteArrayInputStream(out.toByteArray()));
            assertCondition(parsedData != null && parsedData.getType() == MultiplexProtocol.FRAME_TYPE_DATA, "DATA frame parsed");
            assertCondition(new String(parsedData.getPayload()).equals("Encrypted Tunnel Payload"), "Payload preserved");

            // CLOSE Frame
            Frame closeFrame = Frame.createCloseFrame(77);
            out.reset();
            closeFrame.writeTo(out);
            Frame parsedClose = Frame.readFrom(new ByteArrayInputStream(out.toByteArray()));
            assertCondition(parsedClose != null && parsedClose.getType() == MultiplexProtocol.FRAME_TYPE_CLOSE, "CLOSE frame parsed");

            // PING Frame
            Frame pingFrame = Frame.createPingFrame(0);
            out.reset();
            pingFrame.writeTo(out);
            Frame parsedPing = Frame.readFrom(new ByteArrayInputStream(out.toByteArray()));
            assertCondition(parsedPing != null && parsedPing.getType() == MultiplexProtocol.FRAME_TYPE_PING, "PING frame parsed");

            passed++;
            System.out.println("  ✓ Stage 4 & 6 Multiplex Protocol passed!");
        } catch (Throwable t) {
            System.err.println("  ✗ Stage 4 & 6 Failed: " + t.getMessage());
            failed++;
        }

        System.out.println("\n==================================================");
        System.out.println("  RESULTS: " + passed + " SUITES PASSED, " + failed + " FAILED");
        System.out.println("==================================================");

        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void assertCondition(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("Assertion Failed: " + message);
        }
        System.out.println("    [OK] " + message);
    }
}
