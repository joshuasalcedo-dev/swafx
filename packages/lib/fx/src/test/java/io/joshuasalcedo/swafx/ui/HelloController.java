package io.joshuasalcedo.swafx.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Label;

/// The controller of `hello.fxml`, for the FXML page test.
public class HelloController {

    @FXML
    Label greeting;

    /// Set by the app's createController, to show it made this one.
    String madeBy = "";

    @FXML
    void initialize() {
        greeting.setText("Hello from FXML");
    }
}
