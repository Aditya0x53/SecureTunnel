package com.securetunnel.client.fx;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;

public class ClientConsoleApp extends Application {

    private static final Logger log = LoggerFactory.getLogger(ClientConsoleApp.class);
    private static ConfigurableApplicationContext springContext;

    public static void setSpringContext(ConfigurableApplicationContext ctx) {
        springContext = ctx;
    }

    public static ConfigurableApplicationContext getSpringContext() {
        return springContext;
    }

    @Override
    public void start(Stage primaryStage) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/client-main.fxml"));
            if (springContext != null) {
                loader.setControllerFactory(springContext::getBean);
            }
            Parent root = loader.load();
            Scene scene = new Scene(root, 980, 740);
            scene.getStylesheets().add(getClass().getResource("/css/client-console.css").toExternalForm());

            primaryStage.setTitle("SecureTunnel VPN");
            primaryStage.setScene(scene);
            primaryStage.setOnCloseRequest(e -> {
                log.info("Client console closing, shutting down...");
                Platform.exit();
                if (springContext != null) {
                    springContext.close();
                }
                System.exit(0);
            });
            primaryStage.show();
            log.info("Client JavaFX Console displayed.");
        } catch (Exception e) {
            log.error("Failed to launch Client JavaFX Console", e);
        }
    }
}
