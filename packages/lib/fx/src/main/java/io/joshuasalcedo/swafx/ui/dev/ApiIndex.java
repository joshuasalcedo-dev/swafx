package io.joshuasalcedo.swafx.ui.dev;

import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// ModernFX's packages and classes, read from where the library was loaded (its classes folder or its jar): for
/// the developer tools' API tab, and for anything else that lists the library.
@NullMarked
public final class ApiIndex {

    /// The library's root package.
    public static final String ROOT = "io.joshuasalcedo.swafx";

    private static volatile @Nullable Map<String, List<String>> packages;

    private ApiIndex() {
    }

    /// Every package under [#ROOT] (as `ui.core.button`) with its top-level classes' simple names, sorted;
    /// read-only.
    /// Packages that only hold other packages are there too, with no classes.
    public static Map<String, List<String>> packages() {
        Map<String, List<String>> found = packages;
        if (found == null) {
            found = scan();
            packages = found;
        }
        return found;
    }

    /// The public top-level classes of a package (as `ui.core.button`), loaded without initialising them.
    public static List<Class<?>> classes(String pkg) {
        List<Class<?>> out = new ArrayList<>();
        for (String name : packages().getOrDefault(pkg, List.of())) {
            try {
                Class<?> type = Class.forName(ROOT + "." + pkg + "." + name, false, ApiIndex.class.getClassLoader());
                if (Modifier.isPublic(type.getModifiers())) {
                    out.add(type);
                }
            } catch (ClassNotFoundException | LinkageError e) {
                // listed but not loadable here: leave it out
            }
        }
        return out;
    }

    private static Map<String, List<String>> scan() {
        Map<String, List<String>> found = new TreeMap<>();
        String base = ROOT.replace('.', '/') + "/";
        try {
            Path where = Path.of(ApiIndex.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (Files.isDirectory(where)) {
                Path root = where.resolve(base);
                try (Stream<Path> files = Files.walk(root)) {
                    files.forEach(f -> {
                        String rel = root.relativize(f).toString().replace('\\', '/');
                        if (Files.isDirectory(f)) {
                            if (!rel.isEmpty()) {
                                found.computeIfAbsent(rel.replace('/', '.'), k -> new ArrayList<>());
                            }
                        } else {
                            add(found, rel);
                        }
                    });
                }
            } else {
                try (JarFile jar = new JarFile(where.toFile())) {
                    jar.stream().map(JarEntry::getName).filter(n -> n.startsWith(base) && !n.endsWith("/"))
                            .forEach(n -> add(found, n.substring(base.length())));
                }
            }
        } catch (Exception e) {
            // no index: the caller shows what it can
        }
        found.replaceAll((pkg, classes) -> classes.stream().sorted().toList());
        return java.util.Collections.unmodifiableMap(found);
    }

    private static void add(Map<String, List<String>> found, String rel) {
        int slash = rel.lastIndexOf('/');
        if (slash < 0 || !rel.endsWith(".class") || rel.contains("$")) {
            return;
        }
        List<String> classes = found.computeIfAbsent(rel.substring(0, slash).replace('/', '.'), k -> new ArrayList<>());
        String name = rel.substring(slash + 1, rel.length() - ".class".length());
        if (!name.equals("package-info") && !name.equals("module-info")) {
            classes.add(name);
        }
    }
}
