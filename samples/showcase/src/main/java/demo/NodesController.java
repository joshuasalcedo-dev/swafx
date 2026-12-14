package demo;

import javafx.fxml.FXML;
import io.joshuasalcedo.swafx.ui.core.node.NodeComponent;

public final class NodesController {
    @FXML private NodeComponent metrics, checklist, memo;

    @FXML private void detach() {
        memo.detach();
    }

    @FXML void dock() {
        metrics.dock();
        checklist.dock();
        memo.dock();
    }
}
