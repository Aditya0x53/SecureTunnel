package com.securetunnel.client.fx;

import com.securetunnel.client.Socks5Proxy;
import com.securetunnel.client.config.ClientProperties;
import com.securetunnel.client.model.ProxiedConnection;
import com.securetunnel.client.service.WindowsProxyManager;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

@Component
public class ClientController {

    private static final Logger log = LoggerFactory.getLogger(ClientController.class);

    private final Socks5Proxy proxy;
    private final ClientProperties properties;
    private final WindowsProxyManager proxyManager;

    // Header FXML
    @FXML private Label lblHeaderBadge;
    @FXML private Label lblSystemProxyStatus;

    // Hero VPN Card FXML
    @FXML private Button btnConnectToggle;
    @FXML private Label lblVpnStatusTitle;
    @FXML private Label lblVpnStatusSub;
    @FXML private Button btnBrowseWeb;
    @FXML private CheckBox chkAutoProxy;

    // Live Metrics FXML
    @FXML private Label lblDownSpeed;
    @FXML private Label lblUpSpeed;
    @FXML private Label lblPing;
    @FXML private Label lblActiveStreams;
    @FXML private Label lblDataTransferred;

    // Table FXML
    @FXML private TableView<ProxiedConnection> tblConnections;
    @FXML private TableColumn<ProxiedConnection, Integer> colStreamId;
    @FXML private TableColumn<ProxiedConnection, String> colDestination;
    @FXML private TableColumn<ProxiedConnection, String> colProtocol;
    @FXML private TableColumn<ProxiedConnection, Long> colDuration;
    @FXML private TableColumn<ProxiedConnection, Long> colBytesSent;
    @FXML private TableColumn<ProxiedConnection, Long> colBytesReceived;
    @FXML private TableColumn<ProxiedConnection, String> colStatus;

    // Speed Chart FXML
    @FXML private LineChart<String, Number> chartThroughput;
    @FXML private CategoryAxis chartXAxis;
    @FXML private NumberAxis chartYAxis;

    // Gateway / Settings FXML
    @FXML private RadioButton rbLocalGateway;
    @FXML private RadioButton rbRemoteGateway;
    @FXML private TextField txtServerHost;
    @FXML private TextField txtServerPort;
    @FXML private TextField txtLocalPort;
    @FXML private TextField txtUsername;
    @FXML private PasswordField txtPassword;

    // Logs FXML
    @FXML private ComboBox<String> cmbLogLevel;
    @FXML private TextArea txtLogs;

    private boolean isConnectedState = false;
    private final XYChart.Series<String, Number> downloadSeries = new XYChart.Series<>();
    private final XYChart.Series<String, Number> uploadSeries = new XYChart.Series<>();
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss");

    public ClientController(Socks5Proxy proxy, ClientProperties properties, WindowsProxyManager proxyManager) {
        this.proxy = proxy;
        this.properties = properties;
        this.proxyManager = proxyManager;
    }

    @FXML
    public void initialize() {
        // Init fields
        txtServerHost.setText(properties.getServerHost());
        txtServerPort.setText(String.valueOf(properties.getServerPort()));
        txtLocalPort.setText(String.valueOf(properties.getLocalPort()));
        txtUsername.setText(properties.getUsername());
        txtPassword.setText(properties.getPassword());

        // Setup Gateway Radio buttons
        if (rbLocalGateway != null && rbRemoteGateway != null) {
            rbLocalGateway.setOnAction(e -> {
                txtServerHost.setText("127.0.0.1");
                txtServerHost.setDisable(true);
            });
            rbRemoteGateway.setOnAction(e -> {
                txtServerHost.setDisable(false);
            });
            txtServerHost.setDisable(true); // default local
        }

        // Setup Connections Table
        colStreamId.setCellValueFactory(new PropertyValueFactory<>("streamId"));
        colDestination.setCellValueFactory(new PropertyValueFactory<>("destination"));
        colProtocol.setCellValueFactory(new PropertyValueFactory<>("protocol"));
        colDuration.setCellValueFactory(new PropertyValueFactory<>("durationSeconds"));
        colBytesSent.setCellValueFactory(new PropertyValueFactory<>("bytesSent"));
        colBytesReceived.setCellValueFactory(new PropertyValueFactory<>("bytesReceived"));
        colStatus.setCellValueFactory(new PropertyValueFactory<>("status"));

        // Setup Chart
        downloadSeries.setName("Download");
        uploadSeries.setName("Upload");
        chartThroughput.getData().addAll(downloadSeries, uploadSeries);

        // Setup Logs
        cmbLogLevel.setItems(FXCollections.observableArrayList("ALL", "INFO", "WARN", "ERROR"));
        cmbLogLevel.setValue("ALL");

        appendLog("INFO", "SecureTunnel Desktop VPN initialized.");
        appendLog("INFO", "Universal proxy engine ready for SOCKS5 and HTTP/HTTPS browser traffic.");

        // 1-second refresh timeline
        Timeline timeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> onTick()));
        timeline.setCycleCount(Timeline.INDEFINITE);
        timeline.play();
    }

    @FXML
    public void handleConnectToggle() {
        if (!isConnectedState) {
            // User clicked CONNECT
            try {
                properties.setServerHost(txtServerHost.getText().trim());
                properties.setServerPort(Integer.parseInt(txtServerPort.getText().trim()));
                properties.setLocalPort(Integer.parseInt(txtLocalPort.getText().trim()));
                properties.setUsername(txtUsername.getText().trim());
                properties.setPassword(txtPassword.getText().trim());
                proxy.setAutoSystemProxy(chkAutoProxy.isSelected());

                appendLog("INFO", "Establishing encrypted tunnel to " + properties.getServerHost() + ":" + properties.getServerPort() + "...");
                Thread.ofVirtual().name("vpn-starter").start(proxy::start);

                isConnectedState = true;
                btnConnectToggle.setText("DISCONNECT");
                btnConnectToggle.getStyleClass().add("connected");

                lblVpnStatusTitle.setText("CONNECTING...");
                lblVpnStatusTitle.setStyle("-fx-text-fill: #f9e2af;");
                lblVpnStatusSub.setText("Handshaking TLS 1.3 multiplexed channel & authenticating credentials...");

            } catch (Exception e) {
                appendLog("ERROR", "Connection failed: " + e.getMessage());
            }
        } else {
            // User clicked DISCONNECT
            appendLog("INFO", "Disconnecting VPN and restoring system network settings...");
            proxy.stop();
            isConnectedState = false;

            btnConnectToggle.setText("CONNECT");
            btnConnectToggle.getStyleClass().remove("connected");

            lblVpnStatusTitle.setText("DISCONNECTED — UNPROTECTED");
            lblVpnStatusTitle.setStyle("-fx-text-fill: #ffffff;");
            lblVpnStatusSub.setText("Your web traffic is exposed. Click CONNECT to encrypt with TLS 1.3.");

            lblHeaderBadge.setText("● DISCONNECTED");
            lblHeaderBadge.setStyle("-fx-text-fill: #f38ba8; -fx-font-weight: bold; -fx-font-size: 13px;");
            lblSystemProxyStatus.setText("Windows Proxy: Inactive");
        }
    }

    @FXML
    public void handleLaunchBrowser() {
        String testUrl = "https://www.google.com";
        appendLog("INFO", "Launching web browser with tunnel proxy enabled to: " + testUrl);
        proxyManager.launchBrowser(testUrl, properties.getLocalPort());
    }

    @FXML
    public void handleToggleAutoProxy() {
        boolean selected = chkAutoProxy.isSelected();
        proxy.setAutoSystemProxy(selected);
        if (isConnectedState) {
            if (selected) {
                proxyManager.enableSystemProxy("127.0.0.1", properties.getLocalPort());
            } else {
                proxyManager.disableSystemProxy();
            }
        }
    }

    private void onTick() {
        proxy.updateSpeedMetrics();

        boolean connected = proxy.isConnected();
        boolean authenticated = proxy.isAuthenticated();

        if (connected && authenticated) {
            lblHeaderBadge.setText("● CONNECTED");
            lblHeaderBadge.setStyle("-fx-text-fill: #00e699; -fx-font-weight: bold; -fx-font-size: 13px;");

            lblVpnStatusTitle.setText("CONNECTED — YOU ARE PROTECTED");
            lblVpnStatusTitle.setStyle("-fx-text-fill: #00e699;");
            lblVpnStatusSub.setText("Encrypted via TLS 1.3 Multiplexed Tunnel | Virtual Threads Active");

            lblPing.setText(proxy.getLatencyMs() + " ms");
            lblSystemProxyStatus.setText(proxyManager.isProxyEnabled() ? "Windows Proxy: Active (127.0.0.1:" + properties.getLocalPort() + ")" : "Windows Proxy: Inactive");
        } else if (isConnectedState) {
            lblHeaderBadge.setText("● CONNECTING...");
            lblHeaderBadge.setStyle("-fx-text-fill: #f9e2af; -fx-font-weight: bold; -fx-font-size: 13px;");
            lblPing.setText("-- ms");
        } else {
            lblPing.setText("-- ms");
        }

        // Update Speed Metrics
        long downBps = proxy.getCurrentDownloadBps();
        long upBps = proxy.getCurrentUploadBps();

        lblDownSpeed.setText(formatSpeed(downBps));
        lblUpSpeed.setText(formatSpeed(upBps));
        lblActiveStreams.setText(String.valueOf(proxy.getActiveConnections()));

        long totalTransferred = proxy.getTotalBytesSent() + proxy.getTotalBytesReceived();
        lblDataTransferred.setText(formatBytes(totalTransferred));

        // Update Chart
        String now = timeFormat.format(new Date());
        downloadSeries.getData().add(new XYChart.Data<>(now, downBps / 1024.0));
        uploadSeries.getData().add(new XYChart.Data<>(now, upBps / 1024.0));

        if (downloadSeries.getData().size() > 25) {
            downloadSeries.getData().remove(0);
        }
        if (uploadSeries.getData().size() > 25) {
            uploadSeries.getData().remove(0);
        }

        // Update Table
        ObservableList<ProxiedConnection> list = FXCollections.observableArrayList(proxy.getActiveConnectionList());
        tblConnections.setItems(list);
    }

    public void appendLog(String level, String msg) {
        Platform.runLater(() -> {
            String time = timeFormat.format(new Date());
            txtLogs.appendText(String.format("[%s] [%-5s] %s%n", time, level, msg));
        });
    }

    @FXML
    public void handleClearLogs() {
        txtLogs.clear();
    }

    private String formatSpeed(long bytesPerSec) {
        if (bytesPerSec < 1024) return bytesPerSec + " B/s";
        if (bytesPerSec < 1024 * 1024) return String.format(Locale.US, "%.1f KB/s", bytesPerSec / 1024.0);
        return String.format(Locale.US, "%.2f MB/s", bytesPerSec / (1024.0 * 1024.0));
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        char pre = "KMGTPE".charAt(exp - 1);
        return String.format(Locale.US, "%.1f %sB", bytes / Math.pow(1024, exp), pre);
    }
}
