package io.joshuasalcedo.swafx.ui;


import java.util.Map;

public record Demo(
       Component component,
       String title,
       String description,
       Map<String,Object> variables
) {
}
