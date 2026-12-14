package io.joshuasalcedo.swafx.ui.dev;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.Charset;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// The app's log, for the developer tools: every record that reaches `java.util.logging` (which is also where
/// `System.Logger` goes by default), and, while installed, each line written to `System.out` and `System.err`.
/// The latest [#CAPACITY] entries are kept, in [#entries()], updated on the FX thread.
///
/// ModernFX logs its own lifecycle (start, navigation, windows, theme, quitting) at DEBUG to the
/// `io.joshuasalcedo.swafx` logger; installing the log turns that logger up to DEBUG so it shows here (not on the
/// console, whose handler stays at INFO).
@NullMarked
public final class DevLog {

    /// How many entries are kept.
    public static final int CAPACITY = 5000;

    /// One line of the log. `level` is `System.Logger`'s; stdout lines are INFO, stderr lines ERROR.
    public record Entry(Instant time, System.Logger.Level level, String logger, String message,
            @Nullable String thrown) {
    }

    private static final DevLog LOG = new DevLog();

    private final ObservableList<Entry> entries = FXCollections.observableArrayList();
    private final ObservableList<Entry> readOnly = FXCollections.unmodifiableObservableList(entries);
    private final Queue<Entry> pending = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean drainScheduled = new AtomicBoolean();
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            String message = record.getMessage();
            try {
                message = getFormatter().formatMessage(record);
            } catch (RuntimeException e) {
                // keep the raw message
            }
            add(new Entry(record.getInstant(), level(record.getLevel()),
                    record.getLoggerName() == null ? "" : record.getLoggerName(), message == null ? "" : message,
                    stackTrace(record.getThrown())));
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };
    private final Logger modernfx = Logger.getLogger("io.joshuasalcedo.swafx");
    private int installs;
    private @Nullable Level modernfxLevel;
    private @Nullable PrintStream out;
    private @Nullable PrintStream err;

    private DevLog() {
        handler.setLevel(Level.ALL);
        handler.setFormatter(new java.util.logging.SimpleFormatter());
    }

    /// The log.
    public static DevLog get() {
        return LOG;
    }

    /// Starts capturing: the logging handler, ModernFX's logger at DEBUG, stdout and stderr. Counted: each
    /// `install` needs an [#uninstall()].
    public synchronized void install() {
        if (installs++ > 0) {
            return;
        }
        Logger.getLogger("").addHandler(handler);
        modernfxLevel = modernfx.getLevel();
        modernfx.setLevel(Level.FINE);
        out = System.out;
        err = System.err;
        System.setOut(tee(out, line -> add(new Entry(Instant.now(), System.Logger.Level.INFO, "stdout", line, null))));
        System.setErr(tee(err, line -> add(new Entry(Instant.now(), System.Logger.Level.ERROR, "stderr", line, null))));
    }

    /// Stops capturing once every [#install()] has its uninstall; the entries stay.
    public synchronized void uninstall() {
        if (installs == 0 || --installs > 0) {
            return;
        }
        Logger.getLogger("").removeHandler(handler);
        modernfx.setLevel(modernfxLevel);
        if (out != null) {
            System.setOut(out);
        }
        if (err != null) {
            System.setErr(err);
        }
        out = null;
        err = null;
    }

    public synchronized boolean isInstalled() {
        return installs > 0;
    }

    /// The entries, oldest first: read-only, updated on the FX thread.
    public ObservableList<Entry> entries() {
        return readOnly;
    }

    /// Empties the log (on the FX thread).
    public void clear() {
        entries.clear();
    }

    private void add(Entry entry) {
        pending.add(entry);
        if (drainScheduled.compareAndSet(false, true)) {
            Runnable drain = () -> {
                drainScheduled.set(false);
                List<Entry> batch = new ArrayList<>();
                for (Entry e; (e = pending.poll()) != null; ) {
                    batch.add(e);
                }
                entries.addAll(batch);
                if (entries.size() > CAPACITY) {
                    entries.remove(0, entries.size() - CAPACITY);
                }
            };
            try {
                Platform.runLater(drain);
            } catch (IllegalStateException toolkitNotRunning) {
                drainScheduled.set(false);
            }
        }
    }

    private static System.Logger.Level level(Level level) {
        int v = level.intValue();
        if (v >= Level.SEVERE.intValue()) {
            return System.Logger.Level.ERROR;
        }
        if (v >= Level.WARNING.intValue()) {
            return System.Logger.Level.WARNING;
        }
        if (v >= Level.INFO.intValue()) {
            return System.Logger.Level.INFO;
        }
        if (v >= Level.FINE.intValue()) {
            return System.Logger.Level.DEBUG;
        }
        return System.Logger.Level.TRACE;
    }

    private static @Nullable String stackTrace(@Nullable Throwable t) {
        if (t == null) {
            return null;
        }
        StringWriter w = new StringWriter();
        t.printStackTrace(new PrintWriter(w));
        return w.toString();
    }

    /// A stream that writes to `target` and hands each complete line to `line`.
    private static PrintStream tee(PrintStream target, Consumer<String> line) {
        Charset charset = target.charset();
        OutputStream splitter = new OutputStream() {
            private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

            @Override
            public synchronized void write(int b) {
                target.write(b);
                if (b == '\n') {
                    emit();
                } else if (b != '\r') {
                    buffer.write(b);
                }
            }

            @Override
            public synchronized void write(byte[] b, int off, int len) {
                target.write(b, off, len);
                for (int i = off; i < off + len; i++) {
                    if (b[i] == '\n') {
                        emit();
                    } else if (b[i] != '\r') {
                        buffer.write(b[i]);
                    }
                }
            }

            @Override
            public void flush() {
                target.flush();
            }

            private void emit() {
                line.accept(buffer.toString(charset));
                buffer.reset();
            }
        };
        return new PrintStream(splitter, true, charset);
    }
}
