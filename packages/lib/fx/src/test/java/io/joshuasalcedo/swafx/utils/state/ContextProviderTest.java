package io.joshuasalcedo.swafx.utils.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.Test;

/// Contexts: one value per provider, nesting, defaults, following, and finding the provider from a node.
class ContextProviderTest {

    record User(String name) {
    }

    static final Context<User> USER = Context.of("user", User.class);
    static final Context<String> LOCALE = Context.of("locale", String.class, "en");

    @Test
    void theSameValueForEveryoneReadingTheSameProvider() {
        ContextProvider app = ContextProvider.global().child("test");
        assertThat(app.find(USER)).isEmpty();
        assertThatThrownBy(() -> app.get(USER)).isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("user");
        assertThat(app.get(LOCALE)).as("the default").isEqualTo("en");

        User ana = new User("Ana");
        app.provide(USER, ana);
        assertThat(app.get(USER)).isSameAs(ana);
        assertThat(app.get(USER)).isSameAs(app.get(USER));
        assertThat(app.provides(USER)).isTrue();
        assertThat(app.provided()).containsEntry("user", ana);

        app.update(LOCALE, l -> l + "-PH");
        assertThat(app.get(LOCALE)).isEqualTo("en-PH");
    }

    @Test
    void childrenReadTheirParentAndCanOverrideIt() {
        ContextProvider app = ContextProvider.global().child("test");
        ContextProvider screen = app.child("screen");
        List<String> seen = new ArrayList<>();
        screen.property(USER).addListener((obs, old, now) -> seen.add(now == null ? "none" : now.name()));

        app.provide(USER, new User("Ana"));
        assertThat(screen.get(USER).name()).as("from the parent").isEqualTo("Ana");
        screen.provide(USER, new User("Ben"));
        assertThat(screen.get(USER).name()).isEqualTo("Ben");
        assertThat(app.get(USER).name()).as("the parent keeps its own").isEqualTo("Ana");
        app.provide(USER, new User("Cy"));
        assertThat(screen.get(USER).name()).as("overridden: the parent's change doesn't reach it").isEqualTo("Ben");
        screen.clear(USER);
        assertThat(screen.get(USER).name()).as("cleared: the parent's again").isEqualTo("Cy");
        assertThat(seen).containsExactly("Ana", "Ben", "Cy");
    }

    @Test
    void aNodeFindsTheNearestProvider() {
        ContextProvider app = ContextProvider.global().child("test");
        app.provide(USER, new User("Ana"));
        ContextProvider editor = app.child("editor");
        editor.provide(USER, new User("Guest"));

        Label inEditor = new Label();
        Label elsewhere = new Label();
        StackPane editorRoot = new StackPane(inEditor);
        ContextProvider.attach(editorRoot, editor);
        Scene scene = new Scene(new VBox(editorRoot, elsewhere));
        ContextProvider.attach(scene, app);

        assertThat(USER.from(inEditor).name()).isEqualTo("Guest");
        assertThat(USER.from(elsewhere).name()).isEqualTo("Ana");
        assertThat(ContextProvider.of(new Label())).as("nowhere: the global one").isSameAs(ContextProvider.global());
        assertThat(USER.find(new Label())).isEmpty();
        assertThat(LOCALE.from(new Label())).isEqualTo("en");
    }
}
