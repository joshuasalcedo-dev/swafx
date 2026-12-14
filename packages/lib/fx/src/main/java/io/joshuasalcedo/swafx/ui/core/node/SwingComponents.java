package io.joshuasalcedo.swafx.ui.core.node;

import javafx.scene.Node;
import org.jspecify.annotations.NullMarked;

/// Swing components in JavaFX, for [NodeComponent#from(String, Object)]: a `JComponent` in a `SwingNode`. Only this
/// class touches Swing, so apps that never wrap Swing don't need `javafx.swing`.
///
/// An app that does adds `org.openjfx:javafx-swing` to its dependencies (and, as a module, `requires javafx.swing`).
@NullMarked
final class SwingComponents {

    private SwingComponents() {
    }

    static Node wrap(Object component) {
        try {
            javax.swing.JComponent swing = (javax.swing.JComponent) component;
            javafx.embed.swing.SwingNode node = new javafx.embed.swing.SwingNode();
            // Swing is set up on its own thread
            javax.swing.SwingUtilities.invokeLater(() -> node.setContent(swing));
            return node;
        } catch (NoClassDefFoundError e) {
            throw new IllegalStateException("wrapping a Swing component needs javafx.swing: add "
                    + "org.openjfx:javafx-swing to the app (and `requires javafx.swing` in a module)", e);
        }
    }
}
