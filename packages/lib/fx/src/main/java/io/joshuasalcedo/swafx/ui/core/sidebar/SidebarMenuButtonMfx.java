package io.joshuasalcedo.swafx.ui.core.sidebar;

import io.joshuasalcedo.swafx.ui.core.tooltip.TooltipMfx;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.css.PseudoClass;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// shadcn's `SidebarMenuButton` (`data-slot="sidebar-menu-button"`): the button of a [SidebarMenuItemMfx], an icon
/// and a label that truncates. A JavaFX [Button], so `onAction` is its click.
///
/// | shadcn                         | here                                                                  |
/// |--------------------------------|-----------------------------------------------------------------------|
/// | `isActive` (`false`)           | [#activeProperty()], the `:active` pseudo-class (`data-active`)        |
/// | `variant` `default` \| `outline` | [#variant(Variant)]                                                 |
/// | `size` `default` \| `sm` \| `lg` | [#size(Size)]: 32, 28 and 48px high                                 |
/// | `tooltip` (string or props)    | [#tooltip(String)] or [#tooltip(Tooltip)]: shown to the right, only in icon mode |
/// | `render` (an `<a>`, a trigger) | no equivalent: set the text and graphic, and handle `onAction`         |
///
/// In icon mode it becomes a 32px square showing only its graphic (`size-8! p-2!`; `p-0!` for `lg`).
@NullMarked
public class SidebarMenuButtonMfx extends Button {

    /// The style class every SidebarMenuButtonMfx has.
    public static final String STYLE_CLASS = "mfx-sidebar-menu-button";

    /// shadcn's `variant`: `default` or `outline`.
    public enum Variant {
        DEFAULT("mfx-sidebar-menu-button-variant-default"),
        OUTLINE("mfx-sidebar-menu-button-variant-outline");

        private final String styleClass;

        Variant(String styleClass) {
            this.styleClass = styleClass;
        }

        public String styleClass() {
            return styleClass;
        }
    }

    /// shadcn's `size`: `default` (h-8, text-sm), `sm` (h-7, text-xs) or `lg` (h-12, text-sm).
    public enum Size {
        DEFAULT("mfx-sidebar-menu-button-size-default"),
        SM("mfx-sidebar-menu-button-size-sm"),
        LG("mfx-sidebar-menu-button-size-lg");

        private final String styleClass;

        Size(String styleClass) {
            this.styleClass = styleClass;
        }

        public String styleClass() {
            return styleClass;
        }
    }

    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");

    private final ObjectProperty<Variant> variant = new SimpleObjectProperty<>(this, "variant", Variant.DEFAULT);
    private final ObjectProperty<Size> size = new SimpleObjectProperty<>(this, "size", Size.DEFAULT);
    private final BooleanProperty active = new SimpleBooleanProperty(this, "active") {
        @Override
        protected void invalidated() {
            pseudoClassStateChanged(ACTIVE, get());
        }
    };
    private final ObjectProperty<@Nullable Tooltip> menuTooltip = new SimpleObjectProperty<>(this, "menuTooltip");
    private boolean iconMode;

    public SidebarMenuButtonMfx() {
        this("");
    }

    public SidebarMenuButtonMfx(String text) {
        this(text, null);
    }


    public SidebarMenuButtonMfx(String text, @Nullable Node icon) {
        super(text, icon);
        getStyleClass().remove("button");
        getStyleClass().addAll(STYLE_CLASS, variant.get().styleClass(), size.get().styleClass());
        variant.addListener((obs, old, now) -> getStyleClass().set(getStyleClass().indexOf(old.styleClass()),
                now.styleClass()));
        size.addListener((obs, old, now) -> getStyleClass().set(getStyleClass().indexOf(old.styleClass()),
                now.styleClass()));
        setTextOverrun(OverrunStyle.ELLIPSIS);
        setMnemonicParsing(false);
        setMaxWidth(Double.MAX_VALUE);
        setMinWidth(0);
        menuTooltip.addListener((obs, old, now) -> applyIconMode());
        SidebarMfx.whenIconMode(this, icon2 -> {
            iconMode = icon2;
            applyIconMode();
        });
    }

    private void applyIconMode() {
        setContentDisplay(iconMode && getGraphic() != null ? ContentDisplay.GRAPHIC_ONLY : ContentDisplay.LEFT);
        // shadcn: TooltipContent is `hidden` unless state === "collapsed" && !isMobile
        setTooltip(iconMode ? menuTooltip.get() : null);
    }

    public SidebarMenuButtonMfx variant(Variant value) {
        variant.set(value);
        return this;
    }

    public ObjectProperty<Variant> variantProperty() {
        return variant;
    }

    public void setVariant(Variant value) {
        variant(value);
    }

    public Variant getVariant() {
        return variant.get();
    }

    public SidebarMenuButtonMfx size(Size value) {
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
    public SidebarMenuButtonMfx active(boolean value) {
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

    /// shadcn's `tooltip="..."`.
    public SidebarMenuButtonMfx tooltip(String text) {
        return tooltip(new TooltipMfx(text));
    }

    /// shadcn's `tooltip={{ children, ...props }}`: shown to the right of the button, only in icon mode.
    public SidebarMenuButtonMfx tooltip(Tooltip tooltip) {
        tooltip.setOnShown(e -> {
            Bounds b = localToScreen(getBoundsInLocal());
            if (b == null) {
                return;
            }
            SidebarMfx sidebar = SidebarMfx.of(this);
            boolean right = sidebar != null && sidebar.getSide() == SidebarMfx.Side.RIGHT;
            tooltip.setX(right ? b.getMinX() - tooltip.getWidth() - 4 : b.getMaxX() + 4);
            tooltip.setY(b.getCenterY() - tooltip.getHeight() / 2);
        });
        menuTooltip.set(tooltip);
        return this;
    }

    /// The tooltip shadcn's `tooltip` gives: installed as [#tooltipProperty()] only while in icon mode.
    public ObjectProperty<@Nullable Tooltip> menuTooltipProperty() {
        return menuTooltip;
    }

    private final StringProperty href = new SimpleStringProperty(this, "href");

    /// Where the button goes: shadcn's `render={<a href="...">}`. A [SidebarMfx] with an [SidebarMfx#onHrefProperty()]
    /// handler sends the button's clicks there, and marks it active when it's the sidebar's
    /// [SidebarMfx#activeHrefProperty()]. In a ModernFxApplication, an href is a page's path.
    public SidebarMenuButtonMfx href(@Nullable String value) {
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
