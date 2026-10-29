package com.securetunnel.server.fx;

import com.securetunnel.server.config.ServerProperties;
import com.securetunnel.server.model.AccessRule;
import com.securetunnel.server.model.AuditEntry;
import com.securetunnel.server.model.ConnectionInfo;
import com.securetunnel.server.model.User;
import com.securetunnel.server.repository.AuditRepository;
import com.securetunnel.server.repository.RuleRepository;
import com.securetunnel.server.repository.UserRepository;
import com.securetunnel.server.service.BandwidthAccountingService;
import com.securetunnel.server.service.SessionRegistry;
import com.securetunnel.shared.PasswordUtil;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.GridPane;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.*;

@Component
public class MainController {

    private static final Logger log = LoggerFactory.getLogger(MainController.class);

    private final SessionRegistry sessionRegistry;
    private final BandwidthAccountingService bandwidthService;
    private final UserRepository userRepository;
    private final RuleRepository ruleRepository;
    private final AuditRepository auditRepository;
    private final ServerProperties serverProperties;

    // FXML - Dashboard
    @FXML private Label lblOnlineUsers;
    @FXML private Label lblActiveConnections;
    @FXML private Label lblBytesSent;
    @FXML private Label lblBytesReceived;
    @FXML private LineChart<String, Number> chartBandwidth;
    @FXML private CategoryAxis xAxis;
    @FXML private NumberAxis yAxis;

    // FXML - Connections
    @FXML private TableView<ConnectionInfo> tblConnections;
    @FXML private TableColumn<ConnectionInfo, Integer> colStreamId;
    @FXML private TableColumn<ConnectionInfo, String> colUsername;
    @FXML private TableColumn<ConnectionInfo, String> colSource;
    @FXML private TableColumn<ConnectionInfo, String> colDestination;
    @FXML private TableColumn<ConnectionInfo, Long> colDuration;
    @FXML private TableColumn<ConnectionInfo, Long> colBytesSent;
    @FXML private TableColumn<ConnectionInfo, Long> colBytesReceived;
    @FXML private TableColumn<ConnectionInfo, String> colStatus;

    // FXML - Users
    @FXML private TableView<User> tblUsers;
    @FXML private TableColumn<User, String> colUserUsername;
    @FXML private TableColumn<User, Boolean> colUserEnabled;
    @FXML private TableColumn<User, Integer> colUserMaxConn;
    @FXML private TableColumn<User, Long> colUserBandwidth;
    @FXML private TableColumn<User, String> colUserCreated;

    // FXML - Rules
    @FXML private TableView<AccessRule> tblRules;
    @FXML private TableColumn<AccessRule, String> colRuleUsername;
    @FXML private TableColumn<AccessRule, Integer> colRulePriority;
    @FXML private TableColumn<AccessRule, String> colRuleAction;
    @FXML private TableColumn<AccessRule, String> colRulePattern;
    @FXML private TableColumn<AccessRule, String> colRulePorts;

    // FXML - Audit
    @FXML private TableView<AuditEntry> tblAudit;
    @FXML private TableColumn<AuditEntry, String> colAuditTime;
    @FXML private TableColumn<AuditEntry, String> colAuditEvent;
    @FXML private TableColumn<AuditEntry, String> colAuditUser;
    @FXML private TableColumn<AuditEntry, String> colAuditSource;
    @FXML private TableColumn<AuditEntry, String> colAuditDest;
    @FXML private TableColumn<AuditEntry, String> colAuditDetails;
    @FXML private TextField filterUsername;
    @FXML private ComboBox<String> filterEventType;

    // FXML - Settings
    @FXML private Label lblSettingPort;
    @FXML private Label lblSettingKeystore;
    @FXML private Label lblSettingMaxConn;
    @FXML private Label lblSettingBandwidth;
    @FXML private Label lblSettingLockout;

    private final XYChart.Series<String, Number> bandwidthSeries = new XYChart.Series<>();
    private long lastTotalBytes = 0;
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss");

    public MainController(SessionRegistry sessionRegistry,
                          BandwidthAccountingService bandwidthService,
                          UserRepository userRepository,
                          RuleRepository ruleRepository,
                          AuditRepository auditRepository,
                          ServerProperties serverProperties) {
        this.sessionRegistry = sessionRegistry;
        this.bandwidthService = bandwidthService;
        this.userRepository = userRepository;
        this.ruleRepository = ruleRepository;
        this.auditRepository = auditRepository;
        this.serverProperties = serverProperties;
    }

    @FXML
    public void initialize() {
        initTables();
        initChart();
        initSettings();
        initFilters();

        refreshAll();

        // 1-second refresh loop
        Timeline timeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> onTick()));
        timeline.setCycleCount(Timeline.INDEFINITE);
        timeline.play();
    }

    private void initTables() {
        // Connections columns
        colStreamId.setCellValueFactory(new PropertyValueFactory<>("streamId"));
        colUsername.setCellValueFactory(new PropertyValueFactory<>("username"));
        colSource.setCellValueFactory(new PropertyValueFactory<>("sourceAddress"));
        colDestination.setCellValueFactory(new PropertyValueFactory<>("destination"));
        colDuration.setCellValueFactory(new PropertyValueFactory<>("durationSeconds"));
        colBytesSent.setCellValueFactory(new PropertyValueFactory<>("bytesSent"));
        colBytesReceived.setCellValueFactory(new PropertyValueFactory<>("bytesReceived"));
        colStatus.setCellValueFactory(new PropertyValueFactory<>("status"));

        // Users columns
        colUserUsername.setCellValueFactory(new PropertyValueFactory<>("username"));
        colUserEnabled.setCellValueFactory(new PropertyValueFactory<>("enabled"));
        colUserMaxConn.setCellValueFactory(new PropertyValueFactory<>("maxConnections"));
        colUserBandwidth.setCellValueFactory(new PropertyValueFactory<>("bandwidthLimitBps"));
        colUserCreated.setCellValueFactory(new PropertyValueFactory<>("createdAt"));

        // Rules columns
        colRuleUsername.setCellValueFactory(new PropertyValueFactory<>("username"));
        colRulePriority.setCellValueFactory(new PropertyValueFactory<>("priority"));
        colRuleAction.setCellValueFactory(new PropertyValueFactory<>("action"));
        colRulePattern.setCellValueFactory(new PropertyValueFactory<>("hostPattern"));
        colRulePorts.setCellValueFactory(new PropertyValueFactory<>("portRange"));

        // Audit columns
        colAuditTime.setCellValueFactory(new PropertyValueFactory<>("timestamp"));
        colAuditEvent.setCellValueFactory(new PropertyValueFactory<>("eventType"));
        colAuditUser.setCellValueFactory(new PropertyValueFactory<>("username"));
        colAuditSource.setCellValueFactory(new PropertyValueFactory<>("sourceAddress"));
        colAuditDest.setCellValueFactory(new PropertyValueFactory<>("destination"));
        colAuditDetails.setCellValueFactory(new PropertyValueFactory<>("details"));
    }

    private void initChart() {
        bandwidthSeries.setName("Throughput");
        chartBandwidth.getData().add(bandwidthSeries);
    }

    private void initSettings() {
        lblSettingPort.setText(String.valueOf(serverProperties.getPort()));
        lblSettingKeystore.setText(serverProperties.getKeystorePath());
        lblSettingMaxConn.setText(String.valueOf(serverProperties.getMaxConnections()));
        lblSettingBandwidth.setText(serverProperties.getGlobalBandwidthLimitBps() == 0 ? "Unlimited" : formatBytes(serverProperties.getGlobalBandwidthLimitBps()) + "/s");
        lblSettingLockout.setText(serverProperties.getLockoutThreshold() + " attempts / " + serverProperties.getLockoutDurationMinutes() + " mins");
    }

    private void initFilters() {
        filterEventType.setItems(FXCollections.observableArrayList("ALL", "LOGIN_SUCCESS", "LOGIN_FAILED", "STREAM_OPEN", "STREAM_CLOSE", "ACCESS_DENIED"));
        filterEventType.setValue("ALL");
    }

    private void onTick() {
        // Update stats
        lblOnlineUsers.setText(String.valueOf(sessionRegistry.getOnlineUserCount()));
        lblActiveConnections.setText(String.valueOf(sessionRegistry.getActiveConnectionCount()));

        long sent = bandwidthService.getTotalBytesSent();
        long recv = bandwidthService.getTotalBytesReceived();
        lblBytesSent.setText(formatBytes(sent));
        lblBytesReceived.setText(formatBytes(recv));

        // Update chart
        long currentTotal = sent + recv;
        long delta = Math.max(0, currentTotal - lastTotalBytes);
        lastTotalBytes = currentTotal;

        String now = timeFormat.format(new Date());
        bandwidthSeries.getData().add(new XYChart.Data<>(now, delta));
        if (bandwidthSeries.getData().size() > 25) {
            bandwidthSeries.getData().remove(0);
        }

        // Refresh live connections
        handleRefreshConnections();
    }

    public void refreshAll() {
        handleRefreshConnections();
        refreshUsers();
        refreshRules();
        handleRefreshAudit();
    }

    @FXML
    public void handleRefreshConnections() {
        ObservableList<ConnectionInfo> list = FXCollections.observableArrayList(sessionRegistry.getAll());
        tblConnections.setItems(list);
    }

    @FXML
    public void handleDisconnect() {
        ConnectionInfo selected = tblConnections.getSelectionModel().getSelectedItem();
        if (selected != null) {
            sessionRegistry.remove(selected.getStreamId());
            handleRefreshConnections();
            log.info("Admin disconnected stream {}", selected.getStreamId());
        }
    }

    // --- USERS MANAGEMENT ---

    private void refreshUsers() {
        tblUsers.setItems(FXCollections.observableArrayList(userRepository.findAll()));
    }

    @FXML
    public void handleAddUser() {
        Dialog<User> dialog = new Dialog<>();
        dialog.setTitle("Add New User");
        dialog.setHeaderText("Create a new proxy user account");

        ButtonType btnCreate = new ButtonType("Create", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnCreate, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20, 150, 10, 10));

        TextField txtUser = new TextField();
        PasswordField txtPass = new PasswordField();
        TextField txtMax = new TextField("10");
        TextField txtBw = new TextField("0");

        grid.add(new Label("Username:"), 0, 0);
        grid.add(txtUser, 1, 0);
        grid.add(new Label("Password:"), 0, 1);
        grid.add(txtPass, 1, 1);
        grid.add(new Label("Max Connections:"), 0, 2);
        grid.add(txtMax, 1, 2);
        grid.add(new Label("Bandwidth Limit (bps):"), 0, 3);
        grid.add(txtBw, 1, 3);

        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(btn -> {
            if (btn == btnCreate && !txtUser.getText().isBlank()) {
                String hash = PasswordUtil.hashPassword(txtPass.getText());
                int max = Integer.parseInt(txtMax.getText().trim());
                long bw = Long.parseLong(txtBw.getText().trim());
                return new User(0, txtUser.getText().trim(), hash, true, max, bw, null, null);
            }
            return null;
        });

        Optional<User> result = dialog.showAndWait();
        result.ifPresent(u -> {
            userRepository.save(u);
            refreshUsers();
        });
    }

    @FXML
    public void handleEditUser() {
        User selected = tblUsers.getSelectionModel().getSelectedItem();
        if (selected == null) return;

        TextInputDialog dialog = new TextInputDialog(String.valueOf(selected.getBandwidthLimitBps()));
        dialog.setTitle("Edit Bandwidth Limit");
        dialog.setHeaderText("Set bandwidth limit in bps for user: " + selected.getUsername() + " (0 = unlimited)");
        dialog.setContentText("Limit (bps):");

        dialog.showAndWait().ifPresent(val -> {
            try {
                long limit = Long.parseLong(val.trim());
                selected.setBandwidthLimitBps(limit);
                userRepository.save(selected);
                bandwidthService.setUserLimit(selected.getUsername(), limit);
                refreshUsers();
            } catch (Exception ignored) {}
        });
    }

    @FXML
    public void handleToggleUser() {
        User selected = tblUsers.getSelectionModel().getSelectedItem();
        if (selected != null) {
            userRepository.setEnabled(selected.getUsername(), !selected.isEnabled());
            refreshUsers();
        }
    }

    @FXML
    public void handleDeleteUser() {
        User selected = tblUsers.getSelectionModel().getSelectedItem();
        if (selected != null) {
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "Delete user " + selected.getUsername() + "?", ButtonType.YES, ButtonType.NO);
            alert.showAndWait().ifPresent(resp -> {
                if (resp == ButtonType.YES) {
                    userRepository.delete(selected.getUsername());
                    refreshUsers();
                }
            });
        }
    }

    // --- RULES MANAGEMENT ---

    private void refreshRules() {
        tblRules.setItems(FXCollections.observableArrayList(ruleRepository.findAll()));
    }

    @FXML
    public void handleAddRule() {
        Dialog<AccessRule> dialog = new Dialog<>();
        dialog.setTitle("Add Access Rule");
        dialog.setHeaderText("Create a new domain/port access rule");

        ButtonType btnSave = new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnSave, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20, 150, 10, 10));

        TextField txtUser = new TextField("*");
        TextField txtPriority = new TextField("10");
        ComboBox<String> cmbAction = new ComboBox<>(FXCollections.observableArrayList("ALLOW", "DENY"));
        cmbAction.setValue("DENY");
        TextField txtPattern = new TextField("*.example.com");
        TextField txtStart = new TextField("0");
        TextField txtEnd = new TextField("65535");

        grid.add(new Label("User (* for all):"), 0, 0);
        grid.add(txtUser, 1, 0);
        grid.add(new Label("Priority:"), 0, 1);
        grid.add(txtPriority, 1, 1);
        grid.add(new Label("Action:"), 0, 2);
        grid.add(cmbAction, 1, 2);
        grid.add(new Label("Host Pattern:"), 0, 3);
        grid.add(txtPattern, 1, 3);
        grid.add(new Label("Port Start:"), 0, 4);
        grid.add(txtStart, 1, 4);
        grid.add(new Label("Port End:"), 0, 5);
        grid.add(txtEnd, 1, 5);

        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(btn -> {
            if (btn == btnSave) {
                return new AccessRule(
                        0,
                        txtUser.getText().trim(),
                        Integer.parseInt(txtPriority.getText().trim()),
                        cmbAction.getValue(),
                        txtPattern.getText().trim(),
                        Integer.parseInt(txtStart.getText().trim()),
                        Integer.parseInt(txtEnd.getText().trim()),
                        null
                );
            }
            return null;
        });

        dialog.showAndWait().ifPresent(r -> {
            ruleRepository.save(r);
            refreshRules();
        });
    }

    @FXML
    public void handleEditRule() {
        AccessRule selected = tblRules.getSelectionModel().getSelectedItem();
        if (selected == null) return;

        selected.setAction(selected.getAction().equalsIgnoreCase("ALLOW") ? "DENY" : "ALLOW");
        ruleRepository.update(selected);
        refreshRules();
    }

    @FXML
    public void handleDeleteRule() {
        AccessRule selected = tblRules.getSelectionModel().getSelectedItem();
        if (selected != null) {
            ruleRepository.delete(selected.getId());
            refreshRules();
        }
    }

    // --- AUDIT LOG ---

    @FXML
    public void handleRefreshAudit() {
        String user = filterUsername != null ? filterUsername.getText().trim() : "";
        String event = filterEventType != null ? filterEventType.getValue() : "ALL";

        List<AuditEntry> entries;
        if (!user.isEmpty()) {
            entries = auditRepository.findByUsername(user, 100);
        } else if (event != null && !event.equals("ALL")) {
            entries = auditRepository.findByEventType(event, 100);
        } else {
            entries = auditRepository.findAll(100);
        }
        tblAudit.setItems(FXCollections.observableArrayList(entries));
    }

    @FXML
    public void handleExportCsv() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save Audit Log CSV");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files (*.csv)", "*.csv"));
        chooser.setInitialFileName("audit_export.csv");
        File file = chooser.showSaveDialog(tblAudit.getScene().getWindow());
        if (file != null) {
            try (PrintWriter pw = new PrintWriter(file)) {
                pw.println("ID,Timestamp,EventType,Username,SourceAddress,Destination,Details,BytesSent,BytesReceived");
                for (AuditEntry e : auditRepository.exportAll()) {
                    pw.printf("%d,\"%s\",\"%s\",\"%s\",\"%s\",\"%s\",\"%s\",%d,%d%n",
                            e.getId(), e.getTimestamp(), e.getEventType(), e.getUsername(),
                            e.getSourceAddress(), e.getDestination(), e.getDetails().replace("\"", "\"\""),
                            e.getBytesSent(), e.getBytesReceived());
                }
                Alert alert = new Alert(Alert.AlertType.INFORMATION, "Exported successfully to " + file.getName());
                alert.show();
            } catch (Exception e) {
                log.error("Failed to export CSV", e);
            }
        }
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        char pre = "KMGTPE".charAt(exp - 1);
        return String.format(Locale.US, "%.1f %sB", bytes / Math.pow(1024, exp), pre);
    }
}
