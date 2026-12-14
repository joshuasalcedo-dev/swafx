package io.joshuasalcedo.swafx.ui.core.webview.internal;

import java.util.function.Consumer;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/// What the webview pane asks of the native runtime, in types that need no swaswa-webview on the class path.
/// [ClientViewHost] is the only implementation, over a `WebviewClient`. Every call blocks until the native side
/// answers: the pane makes them on its own worker thread, never on the JavaFX thread.
@NullMarked
public interface ViewHost {

    /// Opens a hidden, undecorated, fixed-size window owned by `ownerWindow` (an HWND); its view id.
    String open(OpenSpec spec);

    /// The window's outer edge, exactly, in physical screen pixels.
    void bounds(String view, PhysicalRect rect);

    void show(String view);

    void hide(String view);

    /// Re-owns the open view to a new owner window (an HWND), keeping its page: for moving the overlay
    /// to another stage (a detached MDI frame) without recreating it. Windows.
    void setOwner(String view, long ownerWindow);

    void navigate(String view, String url);

    void loadHtml(String view, String html);

    /// The script's value as JSON (a null node when undefined).
    JsonNode eval(String view, String script);

    void close(String view);

    /// Each view the native side reports closed (`view.<view>.closed`), on the runtime's event thread.
    AutoCloseable onClosed(Consumer<String> view);

    /// What a failed call means for the pane.
    Failure classify(Throwable failure);

    /// A failure's kind, and a short description that holds no page, script or URL.
    record Failure(Kind kind, String description) {
    }

    enum Kind {
        /// The view is gone (`404`): it closed meanwhile.
        VIEW_GONE,
        /// No runtime runs, or it is stopping: nothing will work until the app starts one.
        RUNTIME_UNAVAILABLE,
        /// Anything else: this call failed, the view may still work.
        OTHER
    }

    /// The `app.open` options the pane sets. `url` wins over `html`; neither is an empty page.
    record OpenSpec(@Nullable String url, @Nullable String html, String title, long ownerWindow, double width,
                    double height) {

        @Override
        public String toString() {
            // never the page or the URL
            return "OpenSpec[" + (url != null ? "url" : html != null ? "html" : "blank") + ", owner=" + ownerWindow
                    + ", " + width + "x" + height + "]";
        }
    }
}
