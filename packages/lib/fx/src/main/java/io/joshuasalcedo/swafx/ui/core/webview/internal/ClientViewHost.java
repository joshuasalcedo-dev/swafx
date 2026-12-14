package io.joshuasalcedo.swafx.ui.core.webview.internal;

import java.util.Objects;
import java.util.function.Consumer;
import org.jspecify.annotations.NullMarked;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;
import io.joshuasalcedo.swafx.webview.client.WindowOptions;
import io.joshuasalcedo.swafx.webview.exception.WebviewNotFoundException;
import io.joshuasalcedo.swafx.webview.exception.WebviewReplyException;
import io.joshuasalcedo.swafx.webview.exception.WebviewStoppingException;
import io.joshuasalcedo.swafx.webview.exception.WebviewUnavailableException;
import io.joshuasalcedo.swafx.webview.runtime.Subscription;
import tools.jackson.databind.JsonNode;

/// [ViewHost] over swaswa-webview's [WebviewClient]: the one class in io.joshuasalcedo.swafx that names a swaswa-webview type,
/// so nothing else loads one, and io.joshuasalcedo.swafx works without that (optional) dependency.
@NullMarked
public final class ClientViewHost implements ViewHost {

    private final WebviewClient client;

    public ClientViewHost(WebviewClient client) {
        this.client = Objects.requireNonNull(client, "client");
    }

    @Override
    public String open(OpenSpec spec) {
        WindowOptions options = WindowOptions.create()
                .title(spec.title())
                .size(spec.width(), spec.height())
                .ownerWindow(spec.ownerWindow())
                .decorations(false)
                .resizable(false)
                .visible(false);
        if (spec.url() != null) {
            options.withUrl(spec.url());
        } else if (spec.html() != null) {
            options.withHtml(spec.html());
        }
        return client.open(options);
    }

    @Override
    public void bounds(String view, PhysicalRect rect) {
        client.bounds(view, rect.x(), rect.y(), rect.width(), rect.height());
    }

    @Override
    public void show(String view) {
        client.show(view);
    }

    @Override
    public void hide(String view) {
        client.hide(view);
    }

    @Override
    public void setOwner(String view, long ownerWindow) {
        client.setOwner(view, ownerWindow);
    }

    @Override
    public void navigate(String view, String url) {
        client.navigate(view, url);
    }

    @Override
    public void loadHtml(String view, String html) {
        client.loadHtml(view, html);
    }

    @Override
    public JsonNode eval(String view, String script) {
        return client.eval(view, script);
    }

    @Override
    public void close(String view) {
        client.close(view);
    }

    @Override
    public AutoCloseable onClosed(Consumer<String> view) {
        Subscription subscription = client.onViewClosed(view);
        return subscription::close;
    }

    @Override
    public Failure classify(Throwable failure) {
        Throwable f = failure;
        while (f.getCause() != null && !(f instanceof io.joshuasalcedo.swafx.webview.exception.WebviewException)) {
            f = f.getCause();
        }
        if (f instanceof WebviewNotFoundException) {
            return new Failure(Kind.VIEW_GONE, "404");
        }
        if (f instanceof WebviewUnavailableException || f instanceof WebviewStoppingException) {
            return new Failure(Kind.RUNTIME_UNAVAILABLE, f.getClass().getSimpleName());
        }
        if (f instanceof WebviewReplyException reply) {
            // the status only: the native side's text may quote what was sent
            return new Failure(Kind.OTHER, reply.getClass().getSimpleName() + " " + reply.status());
        }
        return new Failure(Kind.OTHER, f.getClass().getSimpleName());
    }
}
