package demo;

import javafx.fxml.FXML;
import javafx.scene.layout.Region;
import javafx.scene.control.ToggleButton;
import io.joshuasalcedo.swafx.utils.theme.ThemeMfx;

public final class StudioController {
    @FXML private javafx.scene.control.ToggleGroup looks;
    @FXML private ToggleButton desktopTab, nodesTab, controlsTab;
    @FXML private Region desktop, nodes, controls;
    @FXML private DesktopController desktopController;
    @FXML private NodesController nodesController;

    @FXML private void initialize() {
        show(desktopTab, desktop);
        show(nodesTab, nodes);
        show(controlsTab, controls);
    }

    private void show(ToggleButton tab, Region page) {
        page.visibleProperty().bind(tab.selectedProperty());
        page.managedProperty().bind(page.visibleProperty());
        tab.setOnAction(event -> tab.setSelected(true));
    }

    @FXML private void appearance() {
        String key = (String) looks.getSelectedToggle().getUserData();
        ThemeMfx.setLookAndFeel(desktop.getScene(), ThemeMfx.LookAndFeel.valueOf(key));
    }

    @FXML private void theme() {
        ThemeMfx.toggle(desktop.getScene());
    }

    void close() {
        nodesController.dock();
        desktopController.close();
    }
}
