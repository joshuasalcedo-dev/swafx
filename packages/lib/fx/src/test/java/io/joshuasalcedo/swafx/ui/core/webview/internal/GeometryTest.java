package io.joshuasalcedo.swafx.ui.core.webview.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/// Logical screen rectangles to physical pixels: scales, monitors left of the primary, rounding outward.
class GeometryTest {

    private static final ScreenMetrics PRIMARY_100 = ScreenMetrics.uniform(0, 0, 1.0, 1.0);

    @ParameterizedTest(name = "scale {0}")
    @CsvSource({
            // scale, logical x, y, w, h -> physical x, y, w, h
            "1.0,  100, 50, 400, 300,   100,  50, 400, 300",
            "1.25, 100, 50, 400, 300,   125,  62, 500, 376", // y 62.5 -> 62, bottom 437.5 -> 438
            "1.5,  100, 50, 400, 300,   150,  75, 600, 450",
            "2.0,  100, 50, 400, 300,   200, 100, 800, 600",
            "1.25, 10.2, 10.2, 99.6, 99.6,  12, 12, 126, 126", // 12.75 -> 12, 137.25 -> 138
            "1.5,  0.5, 0.5, 1, 1,      0, 0, 3, 3", // 0.75 -> 0, 2.25 -> 3
    })
    void scalesAndRoundsOutward(double scale, double x, double y, double w, double h, int px, int py, int pw, int ph) {
        ScreenMetrics primary = ScreenMetrics.uniform(0, 0, scale, scale);
        assertThat(Geometry.toPhysical(new Rectangle2D(x, y, w, h), primary)).isEqualTo(new PhysicalRect(px, py, pw, ph));
    }

    @Test
    void aWholePixelStaysWholeDespiteFloatingNoise() {
        // 120 * 1.25 = 150 exactly in decimal, 149.99999999 or 150.00000001 in doubles
        ScreenMetrics s = ScreenMetrics.uniform(0, 0, 1.25, 1.25);
        PhysicalRect r = Geometry.toPhysical(new Rectangle2D(120.00000000001, 120 - 1e-11, 80, 80), s);
        assertThat(r).isEqualTo(new PhysicalRect(150, 150, 100, 100));
    }

    @Test
    void aMonitorLeftOfThePrimaryHasNegativeCoordinates() {
        // a 2560-pixel monitor at 200% left of the primary: logical x -1280, physical x -2560
        ScreenMetrics left200 = new ScreenMetrics(-1280, 0, -2560, 0, 2.0, 2.0);
        assertThat(Geometry.toPhysical(new Rectangle2D(-1000, 100, 300, 200), left200))
                .isEqualTo(new PhysicalRect(-2000, 200, 600, 400));
        // a fractional edge rounds outward on the negative side too
        assertThat(Geometry.toPhysical(new Rectangle2D(-1000.3, 100, 300.3, 200), left200))
                .isEqualTo(new PhysicalRect(-2001, 200, 601, 400));
    }

    @Test
    void mixedDpiUsesTheMonitorsOwnOriginNotLogicalTimesScale() {
        // primary 1920x1080 at 100%; a 150% monitor right of it starts at physical 1920, logical 1920
        ScreenMetrics right150 = new ScreenMetrics(1920, 0, 1920, 0, 1.5, 1.5);
        assertThat(Geometry.toPhysical(new Rectangle2D(2020, 100, 400, 300), right150))
                .isEqualTo(new PhysicalRect(1920 + 150, 150, 600, 450));
        // the uniform guess would have put it at 2020 * 1.5 = 3030
        assertThat(Geometry.toPhysical(new Rectangle2D(2020, 100, 400, 300), ScreenMetrics.uniform(1920, 0, 1.5, 1.5)).x())
                .isEqualTo(3030);
        // and the primary is unaffected
        assertThat(Geometry.toPhysical(new Rectangle2D(10, 10, 20, 20), PRIMARY_100)).isEqualTo(new PhysicalRect(10, 10, 20, 20));
    }

    @Test
    void neverSmallerThanOnePixel() {
        assertThat(Geometry.toPhysical(new Rectangle2D(5, 5, 0.01, 0.01), PRIMARY_100)).isEqualTo(new PhysicalRect(5, 5, 1, 1));
        assertThatThrownBy(() -> new PhysicalRect(0, 0, 0, 5)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void intersectionsOfRectangles() {
        Rectangle2D a = new Rectangle2D(0, 0, 100, 100);
        assertThat(Geometry.intersect(a, new Rectangle2D(50, 50, 100, 100))).isEqualTo(new Rectangle2D(50, 50, 50, 50));
        assertThat(Geometry.intersect(a, new Rectangle2D(100, 0, 10, 10))).as("touching edges").isNull();
        assertThat(Geometry.intersect(a, new Rectangle2D(-20, -20, 10, 10))).isNull();
    }
}
