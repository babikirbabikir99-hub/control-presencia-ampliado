package software.ulpgc.presencia.frontend.launcher;

import com.sun.net.httpserver.HttpServer;
import software.ulpgc.presencia.backend.config.BackendMain;
import software.ulpgc.presencia.frontend.config.FrontendMain;

import java.io.IOException;

public final class PresenciaMain {
    private PresenciaMain() {}

    public static void main(String[] args) throws IOException {
        BackendMain.Running backend = BackendMain.start();
        HttpServer frontend;
        try {
            frontend = FrontendMain.start();
        } catch (IOException | RuntimeException error) {
            backend.close();
            throw error;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            frontend.stop(0);
            backend.close();
        }, "presence-shutdown"));
    }
}
