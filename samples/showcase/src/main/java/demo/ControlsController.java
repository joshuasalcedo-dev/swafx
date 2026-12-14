package demo;

import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.scene.control.ProgressBar;
import io.joshuasalcedo.swafx.ui.core.badge.BadgeMfx;
import io.joshuasalcedo.swafx.ui.core.input.InputMfx;
import io.joshuasalcedo.swafx.ui.core.label.LabelMfx;
import io.joshuasalcedo.swafx.ui.core.slider.SliderMfx;
import io.joshuasalcedo.swafx.ui.core.toggle.SwitchMfx;

public final class ControlsController {
    @FXML private InputMfx name;
    @FXML private SwitchMfx shared;
    @FXML private SliderMfx slider;
    @FXML private BadgeMfx visibility;
    @FXML private LabelMfx preview, percent;
    @FXML private ProgressBar progress;

    @FXML private void initialize() {
        preview.textProperty().bind(name.textProperty().map(s -> s.isBlank() ? "Untitled" : s.strip()));
        visibility.textProperty().bind(Bindings.when(shared.selectedProperty()).then("Team").otherwise("Private"));
        percent.textProperty().bind(slider.valueProperty().asString("%.0f%% complete"));
        progress.progressProperty().bind(slider.valueProperty().divide(100));
    }

    @FXML private void reset() {
        name.setText("Atlas");
        shared.setSelected(true);
        slider.setValue(65);
    }
}
