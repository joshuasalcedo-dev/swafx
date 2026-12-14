package io.joshuasalcedo.swafx.ui.dev;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.input.InputMfx;
import io.joshuasalcedo.swafx.ui.core.segmented.SegmentedControlMfx;
import io.joshuasalcedo.swafx.ui.core.toggle.SwitchMfx;
import io.joshuasalcedo.swafx.utils.tailwind.Tw;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import javafx.collections.ListChangeListener;
import javafx.collections.transformation.FilteredList;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// The Logs tab: the [DevLog], filtered by level and text, following the newest line.
@NullMarked
final class LogPanel extends VBox {

    /// The levels the filter offers: an entry shows when it's at least this.
    enum Min {
        ALL(System.Logger.Level.ALL), DEBUG(System.Logger.Level.DEBUG), INFO(System.Logger.Level.INFO),
        WARNING(System.Logger.Level.WARNING), ERROR(System.Logger.Level.ERROR);

        final System.Logger.Level level;

        Min(System.Logger.Level level) {
            this.level = level;
        }
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.ROOT)
            .withZone(ZoneId.systemDefault());

    private final FilteredList<DevLog.Entry> shown;
    private final ListView<DevLog.Entry> list;

    LogPanel(DevLog log) {
        getStyleClass().add("mfx-devtools-logs");
        Tw.set(this, "p-4 gap-3");
        shown = new FilteredList<>(log.entries());
        list = new ListView<>(shown);
        list.getStyleClass().add("mfx-devtools-log-list");
        list.setCellFactory(v -> new EntryCell());
        VBox.setVgrow(list, Priority.ALWAYS);

        SegmentedControlMfx<Min> level = new SegmentedControlMfx<>(List.of(Min.values()));
        level.setConverter(new StringConverter<>() {
            @Override
            public String toString(@Nullable Min m) {
                return m == null ? "" : m.name().charAt(0) + m.name().substring(1).toLowerCase(Locale.ROOT);
            }

            @Override
            public Min fromString(String s) {
                return Min.valueOf(s.toUpperCase(Locale.ROOT));
            }
        });
        level.setValue(Min.ALL);
        InputMfx search = new InputMfx("Filter the log");
        HBox.setHgrow(search, Priority.ALWAYS);
        SwitchMfx follow = new SwitchMfx("Follow");
        follow.setSelected(true);
        ButtonMfx copy = new ButtonMfx("Copy").variant(ButtonMfx.Variant.OUTLINE).size(ButtonMfx.Size.SM);
        copy.setOnAction(e -> {
            StringBuilder text = new StringBuilder();
            shown.forEach(entry -> text.append(line(entry)).append('\n'));
            ClipboardContent c = new ClipboardContent();
            c.putString(text.toString());
            Clipboard.getSystemClipboard().setContent(c);
        });
        ButtonMfx clear = new ButtonMfx("Clear").variant(ButtonMfx.Variant.OUTLINE).size(ButtonMfx.Size.SM);
        clear.setOnAction(e -> log.clear());
        Label count = Tw.set(new Label(), "text-xs text-muted-foreground");
        Runnable filter = () -> {
            Min min = level.getValue() == null ? Min.ALL : level.getValue();
            String text = search.getText() == null ? "" : search.getText().strip().toLowerCase(Locale.ROOT);
            shown.setPredicate(e -> e.level().getSeverity() >= min.level.getSeverity()
                    && (text.isEmpty() || line(e).toLowerCase(Locale.ROOT).contains(text)));
        };
        level.valueProperty().addListener((obs, old, now) -> filter.run());
        search.textProperty().addListener((obs, old, now) -> filter.run());
        shown.addListener((ListChangeListener<DevLog.Entry>) c -> {
            count.setText(shown.size() + " of " + log.entries().size());
            if (follow.isSelected() && !shown.isEmpty()) {
                list.scrollTo(shown.size() - 1);
            }
        });
        count.setText(shown.size() + " of " + log.entries().size());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.SOMETIMES);
        HBox bar = new HBox(level, search, follow, copy, clear);
        Tw.set(bar, "gap-2 items-center");
        HBox foot = new HBox(count, spacer);
        if (!log.isInstalled()) {
            foot.getChildren().add(Tw.set(new Label("Capturing is off: dev mode installs it."),
                    "text-xs text-muted-foreground"));
        }
        getChildren().addAll(bar, list, foot);
    }

    static String line(DevLog.Entry e) {
        return TIME.format(e.time()) + "  " + String.format("%-7s", e.level().getName()) + "  " + e.logger() + "  "
                + e.message() + (e.thrown() == null ? "" : "\n" + e.thrown());
    }

    private static final class EntryCell extends ListCell<DevLog.Entry> {
        EntryCell() {
            // the typography's monospaced family
            getStyleClass().add("font-mono");
        }

        @Override
        protected void updateItem(DevLog.@Nullable Entry entry, boolean empty) {
            super.updateItem(entry, empty);
            getStyleClass().removeAll("mfx-log-error", "mfx-log-warning", "mfx-log-debug");
            if (empty || entry == null) {
                setText(null);
                return;
            }
            setText(line(entry));
            switch (entry.level()) {
                case ERROR -> getStyleClass().add("mfx-log-error");
                case WARNING -> getStyleClass().add("mfx-log-warning");
                case DEBUG, TRACE -> getStyleClass().add("mfx-log-debug");
                default -> {
                }
            }
        }
    }

    /// For tests: the entries showing.
    List<DevLog.Entry> shownEntries() {
        return List.copyOf(shown);
    }
}
