package io.joshuasalcedo.swafx.ui.core.webview.internal;

import org.jspecify.annotations.NullMarked;

/// A rectangle in physical screen pixels (PROTOCOL.md §2.1 `view.<view>.bounds`): at least 1×1.
@NullMarked
public record PhysicalRect(int x, int y, int width, int height) {

    public PhysicalRect {
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("a physical rectangle is at least 1x1, not " + width + "x" + height);
        }
    }

    @Override
    public String toString() {
        return width + "x" + height + "@" + x + "," + y;
    }
}
