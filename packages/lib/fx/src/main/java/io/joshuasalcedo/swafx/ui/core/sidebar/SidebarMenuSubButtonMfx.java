package io.joshuasalcedo.swafx.ui.core.sidebar;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.OverrunStyle;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// shadcn's `SidebarMenuSubButton` (`data-slot="sidebar-menu-sub-button"`, an `<a>` there): the button of a
/// [SidebarMenuSubItemMfx], `h-7 gap-2 px-2 rounded-md`. A JavaFX [Button], so `onAction` is its click.
///
/// - `size` `sm` (text-xs) or `md` (default, text-sm): [#size(Size)].
/// - `isActive` (`false`): [#activeProperty()], the `:active` pseudo-class.
/// - `render`: no equivalent; set the text and graphic and handle `onAction`.
@NullMarked
public class SidebarMenuSubButtonMfx extends Button {

    /// The style class every SidebarMenuSubButtonMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-menu-sub-button";

    /// shadcn's `size`: `sm` or `md` (default).
    public enum Size {
        SM("mfx-sidebar-menu-sub-button-size-sm"),
        MD("mfx-sidebar-menu-sub-button-size-md");

        private final String styleClass;

        Size(String styleClass) {
            this.styleClass = styleClass;
        }

        public String styleClass() {
            return styleClass;
        }
    }

    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");

    private final ObjectProperty<Size> size = new SimpleObjectProperty<>(this, "size", Size.MD);
    private final BooleanProperty active = new SimpleBooleanProperty(this, "active") {
        @Override
        protected void invalidated() {
            pseudoClassStateChanged(ACTIVE, get());
        }
    };

    public SidebarMenuSubButtonMfx() {
        this("");
    }

    public SidebarMenuSubButtonMfx(String text) {
        this(text, null);
    }


    public SidebarMenuSubButtonMfx(String text, @Nullable Node icon) {
        super(text, icon);
        getStyleClass().remove("button");
        getStyleClass().addAll(STYLE_CLASS, size.get().styleClass());
        size.addListener((obs, old, now) -> getStyleClass().set(getStyleClass().indexOf(old.styleClass()),
                now.styleClass()));
        setTextOverrun(OverrunStyle.ELLIPSIS);
        setMnemonicParsing(false);
        setMaxWidth(Double.MAX_VALUE);
        setMinWidth(0);
        SidebarMfx.whenIconMode(this, iconMode -> setVisible(!iconMode));
    }

    public SidebarMenuSubButtonMfx size(Size value) {
        size.set(value);
        return this;
    }

    public ObjectProperty<Size> sizeProperty() {
        return size;
    }

    public void setSize(Size value) {
        size(value);
    }

    public Size getSize() {
        return size.get();
    }

    /// shadcn's `isActive`.
    public SidebarMenuSubButtonMfx active(boolean value) {
        active.set(value);
        return this;
    }

    public BooleanProperty activeProperty() {
        return active;
    }

    public boolean isActive() {
        return active.get();
    }

    public void setActive(boolean value) {
        active.set(value);
    }

    private final StringProperty href = new SimpleStringProperty(this, "href");

    /// Where the button goes: shadcn's `render={<a href="...">}`. A [SidebarMfx] with an [SidebarMfx#onHrefProperty()]
    /// handler sends the button's clicks there, and marks it active when it's the sidebar's
    /// [SidebarMfx#activeHrefProperty()]. In a ModernFxApplication, an href is a page's path.
    public SidebarMenuSubButtonMfx href(@Nullable String value) {
        href.set(value);
        return this;
    }

    public StringProperty hrefProperty() {
        return href;
    }

    public @Nullable String getHref() {
        return href.get();
    }
}
