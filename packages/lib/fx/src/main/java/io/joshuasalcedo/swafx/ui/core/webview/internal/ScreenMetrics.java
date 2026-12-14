package io.joshuasalcedo.swafx.ui.core.webview.internal;

import org.jspecify.annotations.NullMarked;

/// How one monitor maps JavaFX's logical screen coordinates to physical pixels: its top-left corner in both
/// (`logicalX/Y` from `Screen.getBounds()`, `platformX/Y` the monitor's physical origin) and its scale
/// (`Screen.getOutputScaleX/Y()`). A physical coordinate is `platformX + (logicalX' - logicalX) * scaleX`, which is
/// how JavaFX's glass layer converts them too.
@NullMarked
public record ScreenMetrics(double logicalX, double logicalY, int platformX, int platformY, double scaleX, double scaleY) {

    public ScreenMetrics {
        if (!(scaleX > 0) || !(scaleY > 0)) {
            throw new IllegalArgumentException("a screen's scale is positive");
        }
    }

    /// A monitor whose physical origin follows from its logical one (exact for the primary monitor, which is at
    /// 0,0, and for monitors that all have the same scale).
    public static ScreenMetrics uniform(double logicalX, double logicalY, double scaleX, double scaleY) {
        return new ScreenMetrics(logicalX, logicalY, (int) Math.round(logicalX * scaleX),
                (int) Math.round(logicalY * scaleY), scaleX, scaleY);
    }
}
