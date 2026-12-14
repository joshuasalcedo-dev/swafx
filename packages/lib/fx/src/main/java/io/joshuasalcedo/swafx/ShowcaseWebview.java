package io.joshuasalcedo.swafx;

import java.nio.file.Path;
import java.time.Duration;
import java.util.function.Consumer;
import javafx.application.Platform;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import io.joshuasalcedo.swafx.ui.core.webview.WebviewPaneMfx;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;
import io.joshuasalcedo.swafx.webview.runtime.WebviewRuntime;

/// The showcase's webview runtime: started once, on first use, from the library at `swaswa.webview.library.path`,
/// and quit when the JVM exits. The only showcase class that names swaswa-webview's types; the page calls it only
/// once it knows they are there (its signatures use none of them).
@NullMarked
final class ShowcaseWebview {

    private static @Nullable WebviewClient client;
    private static boolean starting;

    private ShowcaseWebview() {
    }

    /// A pane over the showcase's runtime, handed to `ready` on the JavaFX thread; or why there is none, to
    /// `failed`. Starts the runtime the first time (off the JavaFX thread: start waits for app.ready).
    static void pane(Path library, Consumer<WebviewPaneMfx> ready, Consumer<String> failed) {
        WebviewClient c = client;
        if (c != null) {
            ready.accept(new WebviewPaneMfx(c));
            return;
        }
        if (starting) {
            failed.accept("The webview runtime is starting; open the page again in a moment.");
            return;
        }
        starting = true;
        Thread.ofVirtual().name("showcase-webview-start").start(() -> {
            WebviewRuntime runtime = WebviewRuntime.forLibrary(null, library, Duration.ofSeconds(30));
            try {
                runtime.start();
            } catch (RuntimeException e) {
                // the message says what was wrong with the library; it holds no page or URL
                Platform.runLater(() -> {
                    starting = false;
                    failed.accept("The webview runtime did not start: " + e.getMessage());
                });
                return;
            }
            Runtime.getRuntime().addShutdownHook(new Thread(runtime::close, "showcase-webview-quit"));
            WebviewClient started = new WebviewClient(runtime.channel(), Duration.ofSeconds(10));
            Platform.runLater(() -> {
                client = started;
                starting = false;
                ready.accept(new WebviewPaneMfx(started));
            });
        });
    }
}
