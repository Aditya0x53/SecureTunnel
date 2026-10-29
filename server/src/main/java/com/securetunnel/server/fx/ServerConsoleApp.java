package com.securetunnel.server.fx;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;

public class ServerConsoleApp extends Application {

    private static final Logger log = LoggerFactory.getLogger(ServerConsoleApp.class);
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
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/server-main.fxml"));
            if (springContext != null) {
                loader.setControllerFactory(springContext::getBean);
            }
            Parent root = loader.load();
            Scene scene = new Scene(root, 1100, 720);
            scene.getStylesheets().add(getClass().getResource("/css/server-console.css").toExternalForm());

            primaryStage.setTitle("SecureTunnel Server Console");
            primaryStage.setScene(scene);
            primaryStage.setOnCloseRequest(e -> {
                log.info("Server console closing, shutting down...");
                Platform.exit();
                if (springContext != null) {
                    springContext.close();
                }
                System.exit(0);
            });
            primaryStage.show();
            log.info("Server JavaFX Console displayed.");
        } catch (Exception e) {
            log.error("Failed to launch Server JavaFX Console", e);
        }
    }
}
