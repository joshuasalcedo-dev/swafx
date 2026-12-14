package io.joshuasalcedo.swafx.ui.core.webview;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import io.joshuasalcedo.swafx.webview.runtime.Event;
import io.joshuasalcedo.swafx.webview.runtime.Reply;
import io.joshuasalcedo.swafx.webview.runtime.Subscription;
import io.joshuasalcedo.swafx.webview.runtime.WebviewChannel;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/// A native side for tests: records every request, answers `200` (`app.open` with a fresh `wv-N`, `eval` with
/// `42`), can hold an action's replies until released, fail an action with a status, and send
/// `view.<view>.closed` as the native side would. The real [io.joshuasalcedo.swafx.webview.client.WebviewClient] runs over it.
final class FakeChannel implements WebviewChannel {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    record Request(String subject, String payload) {
        /// The last subject token: `open` for app.open, `bounds` for view.wv-1.bounds.
        String action() {
            return subject.substring(subject.lastIndexOf('.') + 1);
        }

        String view() {
            String[] t = subject.split("\\.");
            return t[0].equals("view") ? t[1] : "";
        }

        JsonNode json() {
            return JSON.readTree(payload);
        }
    }

    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private final Map<String, Semaphore> gates = new ConcurrentHashMap<>();
    private final Map<String, Integer> failures = new ConcurrentHashMap<>();
    private final List<Map.Entry<String, Consumer<Event>>> subscribers = new CopyOnWriteArrayList<>();
    private final AtomicInteger views = new AtomicInteger();
    private final AtomicInteger waiting = new AtomicInteger();

    @Override
    public CompletableFuture<Reply> request(String subject, byte[] payload, String contentType, Duration timeout) {
        Request request = new Request(subject, new String(payload, StandardCharsets.UTF_8));
        requests.add(request);
        return CompletableFuture.supplyAsync(() -> {
            Semaphore gate = gates.get(request.action());
            if (gate != null) {
                waiting.incrementAndGet();
                gate.acquireUninterruptibly();
                waiting.decrementAndGet();
            }
            Integer status = failures.get(request.action());
            if (status != null) {
                return new Reply(status, "text/plain", "refused".getBytes(StandardCharsets.UTF_8));
            }
            String body = switch (request.action()) {
                case "open" -> "{\"view\":\"wv-" + views.incrementAndGet() + "\"}";
                case "eval" -> "42";
                default -> "";
            };
            return new Reply(200, "application/json", body.getBytes(StandardCharsets.UTF_8));
        }, command -> Thread.ofVirtual().start(command));
    }

    @Override
    public Subscription subscribe(String prefix, Consumer<Event> listener) {
        Map.Entry<String, Consumer<Event>> entry = Map.entry(prefix, listener);
        subscribers.add(entry);
        return () -> subscribers.remove(entry);
    }

    /// The native side reports `view.<view>.closed`, on a thread of its own as the runtime's event thread would.
    void nativeClosed(String view) {
        String subject = "view." + view + ".closed";
        Thread.ofVirtual().start(() -> {
            for (var s : subscribers) {
                if (subject.startsWith(s.getKey())) {
                    s.getValue().accept(new Event(subject, List.of(), new byte[0]));
                }
            }
        });
    }

    /// Replies to `action` wait until [#release].
    void hold(String action) {
        gates.put(action, new Semaphore(0));
    }

    void release(String action) {
        Semaphore gate = gates.remove(action);
        if (gate != null) {
            gate.release(10_000);
        }
    }

    /// How many requests wait in [#hold] now.
    int waiting() {
        return waiting.get();
    }

    void fail(String action, int status) {
        failures.put(action, status);
    }

    int subscribers() {
        return subscribers.size();
    }

    List<Request> requests() {
        return List.copyOf(requests);
    }

    List<Request> requests(String action) {
        return requests.stream().filter(r -> r.action().equals(action)).toList();
    }

    /// The last show or hide, as "show"/"hide", or "" when there was none.
    String lastVisibility() {
        String last = "";
        for (Request r : requests) {
            if (r.action().equals("show") || r.action().equals("hide")) {
                last = r.action();
            }
        }
        return last;
    }
}
