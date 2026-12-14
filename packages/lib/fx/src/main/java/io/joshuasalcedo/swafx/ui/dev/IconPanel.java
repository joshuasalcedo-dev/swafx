package io.joshuasalcedo.swafx.ui.dev;

import io.joshuasalcedo.swafx.ui.core.input.InputMfx;
import io.joshuasalcedo.swafx.ui.core.scrollarea.ScrollAreaMfx;
import io.joshuasalcedo.swafx.ui.core.segmented.SegmentedControlMfx;
import io.joshuasalcedo.swafx.ui.core.toast.ToastMfx;
import io.joshuasalcedo.swafx.ui.core.tooltip.TooltipMfx;
import io.joshuasalcedo.swafx.utils.tailwind.Tw;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javafx.scene.control.Label;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.material2.Material2AL;
import org.kordamp.ikonli.material2.Material2MZ;
import org.kordamp.ikonli.material2.Material2OutlinedAL;
import org.kordamp.ikonli.material2.Material2OutlinedMZ;
import org.kordamp.ikonli.material2.Material2RoundAL;
import org.kordamp.ikonli.material2.Material2RoundMZ;
import org.kordamp.ikonli.material2.Material2SharpAL;
import org.kordamp.ikonli.material2.Material2SharpMZ;

/// The Icons tab: the icon packs ModernFX ships with (Feather, Material 2 in four styles), searchable. Clicking
/// an icon copies its Java constant (`Feather.SEARCH`) to the clipboard.
@NullMarked
final class IconPanel extends VBox {

    /// The packs: a name and their icons.
    enum Pack {
        FEATHER("Feather", Feather.values()),
        MATERIAL("Material", join(Material2AL.values(), Material2MZ.values())),
        OUTLINED("Outlined", join(Material2OutlinedAL.values(), Material2OutlinedMZ.values())),
        ROUND("Round", join(Material2RoundAL.values(), Material2RoundMZ.values())),
        SHARP("Sharp", join(Material2SharpAL.values(), Material2SharpMZ.values()));

        final String label;
        final List<Ikon> icons;

        Pack(String label, Ikon[] icons) {
            this.label = label;
            this.icons = List.of(icons);
        }

        private static Ikon[] join(Ikon[] a, Ikon[] b) {
            Ikon[] out = new Ikon[a.length + b.length];
            System.arraycopy(a, 0, out, 0, a.length);
            System.arraycopy(b, 0, out, a.length, b.length);
            return out;
        }
    }

    /// The most tiles shown at once; search to find the rest.
    static final int LIMIT = 400;

    private final FlowPane grid = new FlowPane();
    private final Label count = Tw.set(new Label(), "text-xs text-muted-foreground");
    private final SegmentedControlMfx<Pack> pack = new SegmentedControlMfx<>(List.of(Pack.values()));
    private final InputMfx search = new InputMfx("Search icons");

    IconPanel() {
        getStyleClass().add("mfx-devtools-icons");
        Tw.set(this, "p-4 gap-3");
        pack.setConverter(new StringConverter<>() {
            @Override
            public String toString(@Nullable Pack p) {
                return p == null ? "" : p.label;
            }

            @Override
            public Pack fromString(String s) {
                return Pack.FEATHER;
            }
        });
        pack.setValue(Pack.FEATHER);
        HBox.setHgrow(search, Priority.ALWAYS);
        HBox bar = new HBox(pack, search);
        Tw.set(bar, "gap-2 items-center");
        Tw.set(grid, "gap-2");
        ScrollAreaMfx scroll = new ScrollAreaMfx(grid);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        pack.valueProperty().addListener((obs, old, now) -> {
            if (now == null) {
                pack.setValue(old);
            } else {
                fill();
            }
        });
        search.textProperty().addListener((obs, old, now) -> fill());
        getChildren().addAll(bar, scroll, count, Tw.set(new Label("Click an icon to copy its constant."),
                "text-xs text-muted-foreground"));
        fill();
    }

    /// The constant for an icon: `Feather.SEARCH`, `Material2AL.ADD`.
    static String constant(Ikon icon) {
        return icon.getClass().getSimpleName() + "." + ((Enum<?>) icon).name();
    }

    private void fill() {
        Pack p = pack.getValue() == null ? Pack.FEATHER : pack.getValue();
        String q = search.getText() == null ? "" : search.getText().strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        List<Ikon> matches = new ArrayList<>();
        for (Ikon icon : p.icons) {
            if (q.isEmpty() || ((Enum<?>) icon).name().toLowerCase(Locale.ROOT).contains(q)) {
                matches.add(icon);
            }
        }
        List<VBox> tiles = new ArrayList<>();
        for (Ikon icon : matches.subList(0, Math.min(LIMIT, matches.size()))) {
            tiles.add(tile(icon));
        }
        grid.getChildren().setAll(tiles);
        count.setText(matches.size() > LIMIT ? "Showing " + LIMIT + " of " + matches.size() + ": search to narrow"
                : matches.size() + " icons");
    }

    private VBox tile(Ikon icon) {
        FontIcon glyph = new FontIcon(icon);
        glyph.setIconSize(22);
        glyph.getStyleClass().add("mfx-devtools-icon-glyph");
        Label name = Tw.set(new Label(((Enum<?>) icon).name().toLowerCase(Locale.ROOT).replace('_', '-')),
                "text-xs text-muted-foreground");
        name.setMaxWidth(104);
        name.setAlignment(javafx.geometry.Pos.CENTER);
        VBox tile = new VBox(glyph, name);
        tile.getStyleClass().add("mfx-devtools-icon-tile");
        tile.setPrefSize(112, 72);
        tile.setMinSize(112, 72);
        String constant = constant(icon);
        TooltipMfx.install(tile, constant);
        tile.addEventHandler(MouseEvent.MOUSE_CLICKED, e -> {
            ClipboardContent c = new ClipboardContent();
            c.putString(constant);
            Clipboard.getSystemClipboard().setContent(c);
            if (getScene() != null) {
                ToastMfx.show(this, "Copied " + constant);
            }
        });
        return tile;
    }

    /// For tests.
    int shownCount() {
        return grid.getChildren().size();
    }

    void search(String text) {
        search.setText(text);
    }

    void pack(Pack p) {
        pack.setValue(p);
    }
}
