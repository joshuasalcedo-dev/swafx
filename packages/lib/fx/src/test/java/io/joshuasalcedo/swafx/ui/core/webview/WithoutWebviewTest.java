package io.joshuasalcedo.swafx.ui.core.webview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testfx.util.WaitForAsyncUtils;

/// swaswa-webview is optional: with its classes hidden, io.joshuasalcedo.swafx still loads, the pane is a placeholder, and
/// the showcase's webview page builds. io.joshuasalcedo.swafx's classes are loaded again from its classes folder by a loader
/// that can't see io.joshuasalcedo.swafx.webview; JavaFX and the rest come from the test's own loader.
class WithoutWebviewTest {

    @BeforeAll
    static void startJavaFx() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // started by another test
        }
    }

    /// Loads io.joshuasalcedo.swafx.* itself (from `classes`), hides io.joshuasalcedo.swafx.webview.*, delegates the rest.
    static final class WithoutWebview extends URLClassLoader {
        WithoutWebview(URL classes) {
            super(new URL[] {classes}, WithoutWebviewTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("io.joshuasalcedo.swafx.webview.")) {
                throw new ClassNotFoundException(name + " (hidden: swaswa-webview is not on this class path)");
            }
            synchronized (getClassLoadingLock(name)) {
                if (name.startsWith("io.joshuasalcedo.swafx.")) {
                    Class<?> c = findLoadedClass(name);
                    if (c == null) {
                        c = findClass(name);
                    }
                    if (resolve) {
                        resolveClass(c);
                    }
                    return c;
                }
            }
            return super.loadClass(name, resolve);
        }
    }

    @Test
    void thePaneIsAPlaceholderAndTheShowcasePageBuilds() throws Exception {
        URL classes = WebviewPaneMfx.class.getProtectionDomain().getCodeSource().getLocation();
        try (WithoutWebview loader = new WithoutWebview(classes)) {
            assertThatThrownBy(() -> Class.forName("io.joshuasalcedo.swafx.webview.client.WebviewClient", false, loader))
                    .isInstanceOf(ClassNotFoundException.class);
            Class<?> pane = Class.forName(WebviewPaneMfx.class.getName(), true, loader);
            assertThat(pane).isNotSameAs(WebviewPaneMfx.class);

            AtomicReference<Object> placeholder = new AtomicReference<>();
            AtomicReference<Object> page = new AtomicReference<>();
            AtomicReference<Object> available = new AtomicReference<>();
            WaitForAsyncUtils.asyncFx(() -> {
                try {
                    available.set(pane.getMethod("available").invoke(null));
                    // a direct `new WebviewPaneMfx()` links only that constructor; Class.getConstructor() would resolve
                    // every constructor's parameter types, WebviewClient included
                    Object p = java.lang.invoke.MethodHandles.publicLookup()
                            .findConstructor(pane, java.lang.invoke.MethodType.methodType(void.class)).invoke();
                    placeholder.set(p);
                    Method page1 = Class.forName("io.joshuasalcedo.swafx.WebviewDemo", true, loader).getDeclaredMethod("page");
                    page1.setAccessible(true);
                    Parent built = (Parent) page1.invoke(null);
                    // skins (SplitPane's, ScrollPane's) make their content children: a scene and a CSS pass
                    new javafx.scene.Scene(built, 900, 700);
                    built.applyCss();
                    built.layout();
                    page.set(built);
                } catch (Throwable e) {
                    throw new IllegalStateException(e);
                }
            }).get();

            assertThat(available.get()).isEqualTo(false);
            Object p = placeholder.get();
            assertThat(pane.getMethod("getState").invoke(p).toString()).isEqualTo("UNAVAILABLE");
            assertThat(page.get()).isInstanceOf(Parent.class);
            assertThat(((Parent) page.get()).lookupAll(".mfx-webview-pane")).isNotEmpty();
            // its fields name no swaswa-webview type; only the constructors that take a WebviewClient do, which
            // is why the developer tools' API panel tolerates LinkageError
            assertThat(pane.getDeclaredFields()).isNotEmpty();
            assertThatThrownBy(pane::getConstructors).isInstanceOf(NoClassDefFoundError.class);
            assertThat(((Node) p).getStyleClass()).contains("mfx-webview-pane");
        }
    }
}
