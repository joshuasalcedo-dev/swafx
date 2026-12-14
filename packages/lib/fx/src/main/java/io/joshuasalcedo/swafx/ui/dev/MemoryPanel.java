package io.joshuasalcedo.swafx.ui.dev;

import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.progress.ProgressMfx;
import io.joshuasalcedo.swafx.utils.tailwind.Tw;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// The Memory tab: the heap (used, committed, max) and its last minute, threads, and a button to collect.
@NullMarked
final class MemoryPanel extends VBox {

    /// Seconds of history in the chart.
    static final int HISTORY = 60;
    private static final double MB = 1024 * 1024;

    private final Label used = value();
    private final Label committed = value();
    private final Label max = value();
    private final Label threads = value();
    private final ProgressMfx usedOfMax = new ProgressMfx(0);
    private final XYChart.Series<Number, Number> usedSeries = new XYChart.Series<>();
    private final XYChart.Series<Number, Number> committedSeries = new XYChart.Series<>();
    private final NumberAxis time = new NumberAxis();
    private long tick;

    MemoryPanel() {
        getStyleClass().add("mfx-devtools-memory");
        Tw.set(this, "p-4 gap-4");
        HBox numbers = new HBox(stat("Used", used), stat("Committed", committed), stat("Max", max),
                stat("Threads", threads));
        Tw.set(numbers, "gap-8");
        Tw.set(usedOfMax, "w-full");
        usedOfMax.setMaxWidth(Double.MAX_VALUE);

        time.setForceZeroInRange(false);
        time.setAutoRanging(false);
        time.setTickLabelsVisible(false);
        time.setTickMarkVisible(false);
        time.setMinorTickVisible(false);
        NumberAxis mb = new NumberAxis();
        mb.setLabel("MB");
        LineChart<Number, Number> chart = new LineChart<>(time, mb);
        chart.setCreateSymbols(false);
        chart.setAnimated(false);
        chart.setLegendVisible(true);
        usedSeries.setName("Used");
        committedSeries.setName("Committed");
        chart.getData().add(usedSeries);
        chart.getData().add(committedSeries);
        chart.getStyleClass().add("mfx-devtools-memory-chart");
        VBox.setVgrow(chart, Priority.ALWAYS);

        ButtonMfx gc = new ButtonMfx("Collect garbage").variant(ButtonMfx.Variant.OUTLINE).size(ButtonMfx.Size.SM);
        gc.setOnAction(e -> {
            System.gc();
            refresh();
        });
        Label note = Tw.set(new Label("System.gc() asks the JVM to collect; it may not do it at once."),
                "text-xs text-muted-foreground");
        HBox actions = new HBox(gc, note);
        Tw.set(actions, "gap-3 items-center");
        getChildren().addAll(numbers, usedOfMax, chart, actions);
        refresh();
    }

    private static Label value() {
        return Tw.set(new Label("—"), "text-2xl font-semibold text-foreground");
    }

    private static VBox stat(String name, Label value) {
        VBox box = new VBox(Tw.set(new Label(name), "text-xs text-muted-foreground"), value);
        Tw.set(box, "gap-1");
        return box;
    }

    void refresh() {
        Runtime rt = Runtime.getRuntime();
        long total = rt.totalMemory();
        long usedBytes = total - rt.freeMemory();
        long maxBytes = rt.maxMemory();
        used.setText(mb(usedBytes));
        committed.setText(mb(total));
        max.setText(maxBytes == Long.MAX_VALUE ? "no limit" : mb(maxBytes));
        threads.setText(String.valueOf(Thread.activeCount()));
        usedOfMax.setProgress(maxBytes == Long.MAX_VALUE ? 0 : (double) usedBytes / maxBytes);
        long t = tick++;
        add(usedSeries, t, usedBytes / MB);
        add(committedSeries, t, total / MB);
        time.setLowerBound(Math.max(0, t - HISTORY + 1));
        time.setUpperBound(Math.max(HISTORY - 1, t));
    }

    private static void add(XYChart.Series<Number, Number> series, long t, double value) {
        series.getData().add(new XYChart.Data<>(t, value));
        if (series.getData().size() > HISTORY) {
            series.getData().remove(0);
        }
    }

    private static String mb(long bytes) {
        return String.format("%.0f MB", bytes / MB);
    }

    /// For tests: how many seconds the chart holds.
    int points() {
        return usedSeries.getData().size();
    }
}
