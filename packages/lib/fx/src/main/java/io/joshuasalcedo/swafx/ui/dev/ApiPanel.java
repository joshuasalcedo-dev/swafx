package io.joshuasalcedo.swafx.ui.dev;

import io.joshuasalcedo.swafx.ui.core.badge.BadgeMfx;
import io.joshuasalcedo.swafx.ui.core.button.ButtonMfx;
import io.joshuasalcedo.swafx.ui.core.input.InputMfx;
import io.joshuasalcedo.swafx.ui.core.scrollarea.ScrollAreaMfx;
import io.joshuasalcedo.swafx.ui.core.separator.SeparatorMfx;
import io.joshuasalcedo.swafx.utils.tailwind.Tw;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// The API tab: ModernFX's packages and public classes ([ApiIndex]); a class's public constructors, methods,
/// fields, enum constants and record components, read by reflection.
@NullMarked
final class ApiPanel extends SplitPane {

    /// A node of the tree: a package, or a class in it.
    record Item(String label, @Nullable String pkg, @Nullable Class<?> type) {
        @Override
        public String toString() {
            return label;
        }
    }

    private final TreeView<Item> tree = new TreeView<>();
    private final VBox details = new VBox();
    private final InputMfx search = new InputMfx("Find a class");

    ApiPanel() {
        getStyleClass().add("mfx-devtools-api");
        tree.setShowRoot(false);
        tree.getSelectionModel().selectedItemProperty().addListener((obs, old, item) -> {
            if (item != null) {
                Item it = item.getValue();
                if (it.type() != null) {
                    show(it.type());
                } else if (it.pkg() != null && !item.isLeaf()) {
                    item.setExpanded(true);
                }
            }
        });
        search.textProperty().addListener((obs, old, now) -> fill(now == null ? "" : now));
        VBox left = new VBox(search, tree);
        Tw.set(left, "p-3 gap-2");
        VBox.setVgrow(tree, Priority.ALWAYS);
        Tw.set(details, "p-4 gap-4");
        details.getChildren().add(Tw.set(new Label("Pick a class on the left."), "text-sm text-muted-foreground"));
        getItems().addAll(left, new ScrollAreaMfx(details));
        setDividerPositions(0.32);
        fill("");
    }

    /// Fills the tree; with a search, only the classes whose name has it, their packages opened.
    private void fill(String query) {
        String q = query.strip().toLowerCase(Locale.ROOT);
        TreeItem<Item> root = new TreeItem<>(new Item(ApiIndex.ROOT, null, null));
        for (Map.Entry<String, List<String>> e : ApiIndex.packages().entrySet()) {
            String pkg = e.getKey();
            List<String> names = e.getValue().stream()
                    .filter(n -> q.isEmpty() || n.toLowerCase(Locale.ROOT).contains(q)).toList();
            if (names.isEmpty()) {
                continue;
            }
            TreeItem<Item> pkgItem = new TreeItem<>(new Item(pkg, pkg, null));
            List<Class<?>> types = ApiIndex.classes(pkg);
            for (Class<?> type : types) {
                if (names.contains(type.getSimpleName())) {
                    pkgItem.getChildren().add(new TreeItem<>(new Item(type.getSimpleName(), pkg, type)));
                }
            }
            if (!pkgItem.getChildren().isEmpty()) {
                pkgItem.setExpanded(!q.isEmpty());
                root.getChildren().add(pkgItem);
            }
        }
        tree.setRoot(root);
    }

    /// Selects a class by its simple name (for tests and links).
    boolean select(String simpleName) {
        for (TreeItem<Item> pkg : tree.getRoot().getChildren()) {
            for (TreeItem<Item> cls : pkg.getChildren()) {
                if (cls.getValue().label().equals(simpleName)) {
                    pkg.setExpanded(true);
                    tree.getSelectionModel().select(cls);
                    return true;
                }
            }
        }
        return false;
    }

    private void show(Class<?> type) {
        List<Node> out = new ArrayList<>();
        Label name = Tw.set(new Label(type.getSimpleName()), "text-2xl font-semibold text-foreground");
        ButtonMfx copy = new ButtonMfx("Copy name").variant(ButtonMfx.Variant.OUTLINE).size(ButtonMfx.Size.XS);
        copy.setOnAction(e -> copy(type.getName()));
        HBox title = new HBox(name, new BadgeMfx(kind(type)).variant(BadgeMfx.Variant.SECONDARY), copy);
        Tw.set(title, "gap-3 items-center");
        out.add(title);
        out.add(Tw.set(new Label(type.getName()), "text-sm font-mono text-muted-foreground"));
        List<String> heritage = new ArrayList<>();
        if (type.getSuperclass() != null && type.getSuperclass() != Object.class && !type.isEnum() && !type.isRecord()) {
            heritage.add("extends " + simple(type.getGenericSuperclass()));
        }
        if (type.getGenericInterfaces().length > 0) {
            heritage.add((type.isInterface() ? "extends " : "implements ") + Arrays.stream(type.getGenericInterfaces())
                    .map(ApiPanel::simple).collect(Collectors.joining(", ")));
        }
        if (!heritage.isEmpty()) {
            out.add(mono(String.join("  ", heritage)));
        }

        if (type.isEnum()) {
            FlowPane constants = new FlowPane();
            Tw.set(constants, "gap-2");
            for (Object c : type.getEnumConstants()) {
                constants.getChildren().add(new BadgeMfx(((Enum<?>) c).name()).variant(BadgeMfx.Variant.OUTLINE));
            }
            out.add(section("Constants", constants));
        }
        if (type.isRecord()) {
            out.add(section("Components", lines(Arrays.stream(type.getRecordComponents())
                    .map(r -> simple(r.getGenericType()) + " " + r.getName()).toList())));
        }
        try {
            List<String> ctors = Arrays.stream(type.getConstructors()).map(ApiPanel::signature).toList();
            if (!ctors.isEmpty() && !type.isRecord()) {
                out.add(section("Constructors", lines(ctors)));
            }
            List<Method> methods = Arrays.stream(type.getDeclaredMethods())
                    .filter(m -> Modifier.isPublic(m.getModifiers()) || Modifier.isProtected(m.getModifiers()))
                    .filter(m -> !m.isSynthetic() && !m.isBridge())
                    .filter(m -> !(type.isEnum() && (m.getName().equals("values") || m.getName().equals("valueOf"))))
                    .filter(m -> !(type.isRecord() && isAccessor(type, m)))
                    .sorted(Comparator.comparing((Method m) -> !Modifier.isStatic(m.getModifiers()))
                            .thenComparing(Method::getName).thenComparing(Method::getParameterCount))
                    .toList();
            if (!methods.isEmpty()) {
                out.add(section("Methods (" + methods.size() + ")", lines(methods.stream().map(ApiPanel::signature).toList())));
            }
            List<String> fields = Arrays.stream(type.getDeclaredFields())
                    .filter(f -> Modifier.isPublic(f.getModifiers()) && !f.isEnumConstant())
                    .map(f -> modifiers(f.getModifiers()) + simple(f.getGenericType()) + " " + f.getName()).toList();
            if (!fields.isEmpty()) {
                out.add(section("Fields", lines(fields)));
            }
            List<String> nested = Arrays.stream(type.getDeclaredClasses()).filter(c -> Modifier.isPublic(c.getModifiers()))
                    .map(c -> kind(c) + " " + c.getSimpleName()).toList();
            if (!nested.isEmpty()) {
                out.add(section("Nested", lines(nested)));
            }
        } catch (LinkageError e) {
            // a member names a class of an optional dependency that is not here (e.g. swaswa-webview)
            out.add(mono("Members not listed: they name " + String.valueOf(e.getMessage()).replace('/', '.')
                    + ", from an optional dependency that is not on the class path."));
        }
        details.getChildren().setAll(out);
    }

    private static boolean isAccessor(Class<?> record, Method m) {
        for (RecordComponent c : record.getRecordComponents()) {
            if (c.getName().equals(m.getName()) && m.getParameterCount() == 0) {
                return true;
            }
        }
        return false;
    }

    private static Node section(String title, Node body) {
        VBox box = new VBox(Tw.set(new Label(title), "text-sm font-semibold text-foreground"), body);
        Tw.set(box, "gap-2");
        return new VBox(new SeparatorMfx(), box) {
            {
                Tw.set(this, "gap-3");
            }
        };
    }

    private static Node lines(List<String> lines) {
        VBox box = new VBox();
        Tw.set(box, "gap-1");
        lines.forEach(l -> box.getChildren().add(mono(l)));
        return box;
    }

    private static Label mono(String text) {
        Label l = Tw.set(new Label(text), "text-sm font-mono text-foreground");
        l.setWrapText(true);
        return l;
    }

    static String kind(Class<?> type) {
        if (type.isAnnotation()) {
            return "@interface";
        }
        if (type.isInterface()) {
            return "interface";
        }
        if (type.isEnum()) {
            return "enum";
        }
        if (type.isRecord()) {
            return "record";
        }
        return Modifier.isAbstract(type.getModifiers()) ? "abstract class" : "class";
    }

    static String signature(Executable e) {
        String params = Arrays.stream(e.getParameters()).map(ApiPanel::parameter).collect(Collectors.joining(", "));
        if (e instanceof Constructor<?> c) {
            return c.getDeclaringClass().getSimpleName() + "(" + params + ")";
        }
        Method m = (Method) e;
        String generics = m.getTypeParameters().length == 0 ? "" : "<" + Arrays.stream(m.getTypeParameters())
                .map(Object::toString).collect(Collectors.joining(", ")) + "> ";
        return modifiers(m.getModifiers()) + generics + simple(m.getGenericReturnType()) + " " + m.getName() + "("
                + params + ")";
    }

    private static String parameter(Parameter p) {
        String type = p.isVarArgs() ? simple(p.getParameterizedType()).replaceFirst("\\[]$", "...")
                : simple(p.getParameterizedType());
        return type + (p.isNamePresent() ? " " + p.getName() : "");
    }

    private static String modifiers(int mod) {
        StringBuilder s = new StringBuilder();
        if (Modifier.isProtected(mod)) {
            s.append("protected ");
        }
        if (Modifier.isStatic(mod)) {
            s.append("static ");
        }
        if (Modifier.isAbstract(mod)) {
            s.append("abstract ");
        }
        if (Modifier.isFinal(mod) && !Modifier.isStatic(mod)) {
            s.append("final ");
        }
        return s.toString();
    }

    /// A type without its packages: `java.util.List<javafx.scene.Node>` is `List<Node>`.
    static String simple(Type type) {
        return type.getTypeName().replaceAll("(?:[a-z][a-z0-9_]*\\.)+", "").replace('$', '.');
    }

    private void copy(String text) {
        ClipboardContent c = new ClipboardContent();
        c.putString(text);
        Clipboard.getSystemClipboard().setContent(c);
    }

    /// For tests: the details' text.
    List<String> detailText() {
        List<String> out = new ArrayList<>();
        collect(details, out);
        return out;
    }

    private static void collect(Node n, List<String> out) {
        if (n instanceof Label l) {
            out.add(l.getText());
        }
        if (n instanceof javafx.scene.Parent p) {
            p.getChildrenUnmodifiable().forEach(c -> collect(c, out));
        }
    }
}
