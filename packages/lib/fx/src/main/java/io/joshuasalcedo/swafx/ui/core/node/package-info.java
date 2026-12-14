/// Panels you can move around: [io.joshuasalcedo.swafx.ui.core.node.NodeComponent] wraps anything (a JavaFX node, a
/// Swing component, an image...) with a header to drag it by; [io.joshuasalcedo.swafx.ui.core.node.NodeContainer] owns
/// components and lays them out (free like a desktop, in a column, a row, a grid); and
/// [io.joshuasalcedo.swafx.ui.core.node.NodeWindow] is a window of its own holding a container. Components move between
/// containers, out into floating windows, and back home. For windows inside one scene with a task bar, see
/// `ui.core.mdi.DesktopPane`.
@NullMarked
package io.joshuasalcedo.swafx.ui.core.node;

import org.jspecify.annotations.NullMarked;
