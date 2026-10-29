package com.securetunnel.client.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.awt.Desktop;
import java.io.File;
import java.net.URI;

@Service
public class WindowsProxyManager {

    private static final Logger log = LoggerFactory.getLogger(WindowsProxyManager.class);

    private static final String REG_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings";
    private static final String CONN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings\\Connections";
    private volatile boolean proxyEnabled = false;

    public WindowsProxyManager() {
        // Register shutdown hook to guarantee system proxy is reset when app exits
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (proxyEnabled) {
                log.info("App shutting down: restoring Windows system proxy settings...");
                disableSystemProxy();
            }
        }, "proxy-cleanup-hook"));
    }

    /**
     * Enables the Windows System Proxy pointing to the given host and port.
     * Supports both modern Windows 10/11 Settings app and classic WinINet.
     */
    public boolean enableSystemProxy(String host, int port) {
        String proxyServer = host + ":" + port;
        log.info("Configuring Windows System Proxy to: {}", proxyServer);

        try {
            // 1. Classic WinINet Registry Keys
            new ProcessBuilder("reg", "add", REG_KEY, "/v", "ProxyServer", "/t", "REG_SZ", "/d", proxyServer, "/f").start().waitFor();
            new ProcessBuilder("reg", "add", REG_KEY, "/v", "ProxyEnable", "/t", "REG_DWORD", "/d", "1", "/f").start().waitFor();
            new ProcessBuilder("reg", "add", REG_KEY, "/v", "ProxyOverride", "/t", "REG_SZ", "/d", "<local>;localhost;127.0.0.1;127.*", "/f").start().waitFor();

            // 2. Modern Windows 10/11 Settings App Connection Profile (DefaultConnectionSettings)
            updateConnectionsBinaryBlob(true);

            // 3. Notify Windows WinINet & Settings App
            notifyWinINet();

            proxyEnabled = true;
            log.info("Windows System Proxy enabled successfully.");
            return true;
        } catch (Exception e) {
            log.warn("Failed to set Windows proxy registry directly: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Disables the Windows System Proxy.
     */
    public boolean disableSystemProxy() {
        log.info("Disabling Windows System Proxy...");
        try {
            // 1. Classic WinINet Registry Key
            new ProcessBuilder("reg", "add", REG_KEY, "/v", "ProxyEnable", "/t", "REG_DWORD", "/d", "0", "/f").start().waitFor();

            // 2. Modern Windows 10/11 Settings App Connection Profile (DefaultConnectionSettings)
            updateConnectionsBinaryBlob(false);

            // 3. Notify Windows WinINet & Settings App
            notifyWinINet();

            proxyEnabled = false;
            log.info("Windows System Proxy disabled successfully.");
            return true;
        } catch (Exception e) {
            log.warn("Failed to disable Windows proxy registry: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Updates the binary connection blob in Windows 10 & 11 (DefaultConnectionSettings and SavedLegacySettings).
     * Byte index 8 (characters 16..17 in hex) controls the proxy toggle:
     * 0x01 = Disabled, 0x03 = Enabled.
     */
    private void updateConnectionsBinaryBlob(boolean enable) {
        for (String valName : new String[]{"DefaultConnectionSettings", "SavedLegacySettings"}) {
            try {
                Process p = new ProcessBuilder("reg", "query", CONN_KEY, "/v", valName).start();
                try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.contains("REG_BINARY")) {
                            String[] parts = line.trim().split("\\s+");
                            if (parts.length >= 3) {
                                String hex = parts[2].trim();
                                if (hex.length() >= 18) {
                                    String newFlag = enable ? "03" : "01";
                                    String newHex = hex.substring(0, 16) + newFlag + hex.substring(18);
                                    new ProcessBuilder("reg", "add", CONN_KEY, "/v", valName, "/t", "REG_BINARY", "/d", newHex, "/f").start().waitFor();
                                }
                            }
                        }
                    }
                }
                p.waitFor();
            } catch (Exception e) {
                log.debug("Failed updating connection binary blob {}: {}", valName, e.getMessage());
            }
        }
    }

    /**
     * Broadcasts settings change notification to WinINet so running applications,
     * browsers, and the Windows Settings app refresh immediately.
     */
    private void notifyWinINet() {
        try {
            String script = "$c = '[DllImport(\"\"wininet.dll\"\")] public static extern bool InternetSetOption(IntPtr h, int o, IntPtr b, int l);';" +
                    "Add-Type -TypeDefinition ('using System;using System.Runtime.InteropServices;public class W {' + $c + '}');" +
                    "[W]::InternetSetOption([IntPtr]::Zero, 39, [IntPtr]::Zero, 0);" +
                    "[W]::InternetSetOption([IntPtr]::Zero, 37, [IntPtr]::Zero, 0);";
            new ProcessBuilder("powershell", "-WindowStyle", "Hidden", "-NoProfile", "-NonInteractive", "-Command", script)
                    .start()
                    .waitFor();
        } catch (Exception e) {
            log.debug("Failed to broadcast WinINet refresh: {}", e.getMessage());
        }
    }

    public boolean isProxyEnabled() {
        return proxyEnabled;
    }

    /**
     * Launches the default browser or Edge/Chrome with proxy enabled for instant seamless testing.
     */
    public void launchBrowser(String url, int proxyPort) {
        Thread.ofVirtual().start(() -> {
            try {
                // Try launching Edge with proxy flag first
                File edgePath = new File("C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe");
                if (!edgePath.exists()) {
                    edgePath = new File("C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe");
                }

                if (edgePath.exists()) {
                    log.info("Launching Edge browser routed through proxy port {} to {}", proxyPort, url);
                    new ProcessBuilder(edgePath.getAbsolutePath(),
                            "--proxy-server=http://127.0.0.1:" + proxyPort,
                            "--disable-quic",
                            "--new-window",
                            url).start();
                    return;
                }

                // Try Chrome
                File chromePath = new File("C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe");
                if (!chromePath.exists()) {
                    chromePath = new File("C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe");
                }

                if (chromePath.exists()) {
                    log.info("Launching Chrome browser routed through proxy port {} to {}", proxyPort, url);
                    new ProcessBuilder(chromePath.getAbsolutePath(),
                            "--proxy-server=http://127.0.0.1:" + proxyPort,
                            "--disable-quic",
                            "--new-window",
                            url).start();
                    return;
                }

                // Fallback to Desktop.browse
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(new URI(url));
                }
            } catch (Exception e) {
                log.error("Failed to launch browser: {}", e.getMessage());
            }
        });
    }
}
