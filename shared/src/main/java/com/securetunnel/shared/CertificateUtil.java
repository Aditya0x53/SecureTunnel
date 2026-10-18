package com.securetunnel.shared;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/**
 * Utility class for loading SSL certificates for TLS.
 *
 * Note: Certificates should be generated externally using keytool:
 *   keytool -genkeypair -alias servertls -keyalg RSA -keysize 2048 -storetype PKCS12 -keystore server.p12 -validity 365
 */
public class CertificateUtil {

    /**
     * Loads a KeyStore from the specified file.
     *
     * @param keystorePath Path to the keystore file
     * @param password Password for the keystore
     * @return Loaded KeyStore
     * @throws Exception If keystore loading fails
     */
    public static KeyStore loadKeyStore(String keystorePath, char[] password) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream fis = new FileInputStream(keystorePath)) {
            keyStore.load(fis, password);
        }
        return keyStore;
    }

    /**
     * Creates an SSLContext for server-side authentication.
     *
     * @param keystorePath Path to the server's keystore
     * @param keystorePassword Password for the keystore
     * @param truststorePath Path to the truststore (can be same as keystore for self-signed)
     * @param truststorePassword Password for the truststore
     * @return Initialized SSLContext
     * @throws Exception If SSLContext creation fails
     */
    public static SSLContext createSSLContext(String keystorePath, char[] keystorePassword,
                                              String truststorePath, char[] truststorePassword) throws Exception {
        // Load the keystore containing server's private key and certificate
        KeyStore keyStore = loadKeyStore(keystorePath, keystorePassword);

        // Load the truststore containing trusted CA certificates
        KeyStore trustStore = loadKeyStore(truststorePath, truststorePassword);

        // Set up key manager factory to authenticate the server
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(keyStore, keystorePassword);

        // Set up trust manager factory to authenticate clients
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(trustStore);

        // Create and initialize SSLContext
        SSLContext sslContext = SSLContext.getInstance("TLSv1.3");
        sslContext.init(kmf.getKeyManagers(), tmf.getTrustManagers(), new java.security.SecureRandom());

        return sslContext;
    }
}