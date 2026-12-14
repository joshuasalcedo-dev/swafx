package io.joshuasalcedo.swafx;

import javafx.fxml.FXML;
import io.joshuasalcedo.swafx.ui.core.input.InputMfx;
import io.joshuasalcedo.swafx.ui.core.label.LabelMfx;

public final class GreetingController {
    @FXML private InputMfx name;
    @FXML private LabelMfx greeting;

    @FXML
    private void greet() {
        String value = name.getText().strip();
        name.setInvalid(value.isEmpty());
        greeting.setText(value.isEmpty() ? "Enter your name." : "Hello, " + value + "!");
    }
}
