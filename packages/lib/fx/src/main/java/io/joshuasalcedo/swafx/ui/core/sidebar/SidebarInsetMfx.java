package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;

/// shadcn's `SidebarInset` (`<main data-slot="sidebar-inset">`): the page next to the sidebar. It takes the
/// row's remaining width. Next to a [SidebarMfx.Variant#INSET] sidebar on a wide window it becomes a rounded card
/// with an 8px margin and a small shadow, and the [SidebarProviderMfx] takes the sidebar's colour.
@NullMarked
public class SidebarInsetMfx extends VBox {

    /// The style class every SidebarInsetMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-inset";

    private static final PseudoClass INSET = PseudoClass.getPseudoClass("inset");

    public SidebarInsetMfx() {
        this(new Node[0]);
    }

    public SidebarInsetMfx(Node... children) {
        super(children);
        getStyleClass().add(STYLE_CLASS);
        setMinWidth(0);
        setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
    }

    void setInsetVariant(boolean inset) {
        pseudoClassStateChanged(INSET, inset);
    }
}
