package demo;

import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.control.ProgressBar;
import io.joshuasalcedo.swafx.ui.core.checkbox.CheckboxMfx;
import io.joshuasalcedo.swafx.ui.core.label.LabelMfx;

public final class TasksController {
    @FXML private CheckboxMfx design, tests, notes, publish;
    @FXML private LabelMfx summary;
    @FXML private ProgressBar progress;

    @FXML private void initialize() {
        var tasks = List.of(design, tests, notes, publish);
        Runnable update = () -> {
            long done = tasks.stream().filter(CheckboxMfx::isSelected).count();
            summary.setText(done + " of " + tasks.size() + " complete");
            progress.setProgress((double) done / tasks.size());
        };
        tasks.forEach(task -> task.selectedProperty().addListener(obs -> update.run()));
        update.run();
    }
}
