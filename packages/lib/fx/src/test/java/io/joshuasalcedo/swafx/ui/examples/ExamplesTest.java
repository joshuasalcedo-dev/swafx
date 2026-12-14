package io.joshuasalcedo.swafx.ui.examples;

import static org.assertj.core.api.Assertions.assertThat;

import io.joshuasalcedo.swafx.ui.ManagedWindow;
import io.joshuasalcedo.swafx.ui.ModernFxApplication;
import io.joshuasalcedo.swafx.ui.core.textarea.TextareaMfx;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

/// The documented examples launch and behave as their docs say.
class ExamplesTest {

    private ModernFxApplication app;
    private boolean exited;

    @BeforeAll
    static void toolkit() throws Exception {
        FxToolkit.registerPrimaryStage();
        Platform.setImplicitExit(false);
    }

    @AfterEach
    void stop() {
        fx(() -> {
            app.stop();
            return null;
        });
    }

    private static <T> T fx(Callable<T> work) {
        try {
            T t = WaitForAsyncUtils.asyncFx(work).get();
            WaitForAsyncUtils.waitForFxEvents();
            return t;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private <A extends ModernFxApplication> A launch(A a) throws Exception {
        app = a;
        a.init();
        fx(() -> {
            a.start(new Stage());
            a.getPrimaryStage().setX(-4000);
            return null;
        });
        return a;
    }

    private static List<String> labels(Node root) {
        return fx(() -> {
            List<String> out = new ArrayList<>();
            walk(root, out);
            return out;
        });
    }

    private static void walk(Node n, List<String> out) {
        if (n instanceof Label l) {
            out.add(l.getText());
        }
        if (n instanceof Parent p) {
            p.getChildrenUnmodifiable().forEach(c -> walk(c, out));
        }
    }

    @Test
    void helloShowsItsTitleAndContent() throws Exception {
        HelloApp hello = launch(new HelloApp() {
            @Override
            protected void exit() {
                exited = true;
            }
        });
        assertThat(hello.getPrimaryStage().getTitle()).isEqualTo("Hello");
        assertThat(labels(hello.getPrimaryStage().getScene().getRoot())).contains("Hello, world");
        assertThat(fx(hello::requestQuit)).isTrue();
        assertThat(exited).isTrue();
    }

    @Test
    void notesHasRoutesSettingsAndDocumentsThatAskBeforeClosing() throws Exception {
        NotesApp notes = launch(new NotesApp() {
            @Override
            protected void exit() {
                exited = true;
            }
        });
        assertThat(notes.getCurrentRoute().id()).isEqualTo("inbox");
        fx(() -> {
            notes.navigate("library/films/recent");
            return null;
        });
        assertThat(labels(notes.getPrimaryStage().getScene().getRoot())).contains("Recent", "1.2");
        assertThat(notes.getPrimaryStage().getTitle()).isEqualTo("Notes");

        ManagedWindow settings = fx(notes::openSettings);
        assertThat(fx(notes::openSettings)).isSameAs(settings);
        assertThat(settings.stage().getOwner()).isSameAs(notes.getPrimaryStage());
        assertThat(settings.stage().getModality()).isEqualTo(Modality.NONE);

        ManagedWindow a = fx(notes::newNote);
        ManagedWindow b = fx(notes::newNote);
        assertThat(notes.windows().findAll("note")).containsExactly(a, b);
        fx(() -> {
            Parent root = a.scene().getRoot();
            List<TextareaMfx> areas = new ArrayList<>();
            find(root, areas);
            areas.getFirst().setText("draft");
            return null;
        });
        // unsaved: the window and the app both say no
        assertThat(fx(a::requestClose)).isFalse();
        assertThat(fx(notes::requestQuit)).isFalse();
        assertThat(exited).isFalse();
        assertThat(fx(b::requestClose)).isTrue();
        notes.discard = true;
        assertThat(fx(notes::requestQuit)).isTrue();
        assertThat(exited).isTrue();
        assertThat(notes.windows().getWindows()).isEmpty();
    }

    private static void find(Node n, List<TextareaMfx> out) {
        if (n instanceof TextareaMfx t) {
            out.add(t);
        }
        if (n instanceof Parent p) {
            p.getChildrenUnmodifiable().forEach(c -> find(c, out));
        }
    }
}
