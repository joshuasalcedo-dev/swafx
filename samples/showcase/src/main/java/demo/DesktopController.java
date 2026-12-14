package demo;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Point2D;
import io.joshuasalcedo.swafx.ui.core.mdi.DesktopPane;
import io.joshuasalcedo.swafx.ui.core.mdi.InternalWindow;

public final class DesktopController {
    @FXML private DesktopPane workspace;
    private final List<InternalWindow> windows = new ArrayList<>();
    private int notes;

    @FXML private void initialize() throws IOException {
        dashboard();
    }

    @FXML private void dashboard() throws IOException {
        open("Activity", 24, 24);
        open("Checklist", 456, 195);
    }

    private void open(String name, double x, double y) throws IOException {
        for (var window : windows) {
            if (name.equals(window.getId()) && !window.isClosed()) {
                if (window.isDetached()) window.detachOrAttachWindow();
                workspace.addInternalWindow(window);
                return;
            }
        }
        add(FXMLLoader.load(getClass().getResource(name + ".fxml")), x, y);
    }

    @FXML private void newNote() throws IOException {
        InternalWindow note = FXMLLoader.load(getClass().getResource("Note.fxml"));
        note.setTitle("Note " + ++notes);
        int offset = (notes - 1) % 6 * 26;
        add(note, 104 + offset, 104 + offset);
    }

    private void add(InternalWindow window, double x, double y) {
        window.setOnHidden(event -> windows.remove(window));
        windows.add(window);
        workspace.addInternalWindow(window, new Point2D(x, y));
    }

    @FXML private void tile() { workspace.tileVisibleWindows(); }
    @FXML private void minimize() { workspace.minimizeAllWindows(); }
    @FXML private void restore() { workspace.restoreMinimizedWindows(); }

    void close() {
        for (var window : List.copyOf(windows)) {
            if (window.isDetached()) window.closeWindow();
        }
    }
}
