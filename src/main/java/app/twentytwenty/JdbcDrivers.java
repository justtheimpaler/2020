package app.twentytwenty;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.ServiceConfigurationError;
import java.util.Set;
import java.util.jar.JarFile;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class JdbcDrivers {
    private final Path library;
    private final Map<Path, URLClassLoader> loaders = new HashMap<>();
    private final Map<Class<?>, Driver> instances = new HashMap<>();

    @Autowired
    public JdbcDrivers() { this(Path.of("lib")); }

    JdbcDrivers(Path library) { this.library = library.toAbsolutePath().normalize(); }

    public List<String> availableLocations() {
        try {
            var root = library.toRealPath();
            // Do not follow directory symlinks: they can escape lib or introduce cycles.
            try (var paths = Files.walk(root)) {
                return paths.filter(Files::isRegularFile)
                        .map(path -> root.relativize(path).toString().replace(path.getFileSystem().getSeparator(), "/"))
                        .filter(this::availableLocation).sorted().toList();
            }
        } catch (NoSuchFileException exception) {
            return List.of();
        } catch (IOException | UncheckedIOException | SecurityException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Unable to list JDBC driver JARs under lib");
        }
    }

    private boolean availableLocation(String location) {
        try { jar(location); return true; }
        catch (IOException | IllegalArgumentException | SecurityException exception) { return false; }
    }

    static boolean validLocation(String location) {
        try { relative(location); return true; }
        catch (IllegalArgumentException exception) { return false; }
    }

    static boolean validClass(String name) {
        return name != null && name.length() <= 300 && name.matches("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*");
    }

    private static Path relative(String location) {
        if (location == null || location.isBlank() || location.length() > 4000 || !location.equals(location.trim())
                || !location.endsWith(".jar") || location.matches("(?s).*[\\\\:?#\\p{Cntrl}].*"))
            throw new IllegalArgumentException("A lib-relative JAR path is required");
        var path = Path.of(location);
        if (path.isAbsolute()) throw new IllegalArgumentException("Absolute driver paths are not allowed");
        for (String part : location.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals(".."))
                throw new IllegalArgumentException("Driver paths must stay inside lib");
        }
        return path;
    }

    public synchronized Driver resolve(String location, String driverClass, String url) {
        try {
            if (!validClass(driverClass)) throw new IllegalArgumentException("A JDBC driver class is required");
            var path = jar(location);
            var loader = loaders.get(path);
            if (loader == null) {
                loader = load(path);
                loaders.put(path, loader);
            }
            var type = Class.forName(driverClass, true, loader).asSubclass(Driver.class);
            if (type.getClassLoader() != loader) throw new IllegalArgumentException("Driver is not supplied by lib");
            var driver = instance(type);
            if (driver.acceptsURL(url)) return driver;
        } catch (ReflectiveOperationException | IOException | SQLException | RuntimeException
                 | ServiceConfigurationError | LinkageError exception) {
            // Do not expose paths, credentials, JDBC URLs, or driver diagnostics to callers.
            throw unavailable();
        }
        throw unavailable();
    }

    public synchronized void validate(String location, String driverClass) {
        try {
            if (!validClass(driverClass)) throw new IllegalArgumentException("A JDBC driver class is required");
            var path = jar(location);
            var loader = loaders.get(path);
            if (loader == null) {
                loader = load(path);
                loaders.put(path, loader);
            }
            var type = Class.forName(driverClass, true, loader).asSubclass(Driver.class);
            if (type.getClassLoader() != loader) throw new IllegalArgumentException("Driver is not supplied by lib");
            instance(type);
        } catch (ReflectiveOperationException | IOException | RuntimeException | ServiceConfigurationError | LinkageError exception) {
            throw unavailable();
        }
    }

    private Path jar(String location) throws IOException {
        var relative = relative(location);
        var root = library.toRealPath();
        var path = root.resolve(relative).toRealPath();
        if (!path.startsWith(root) || !Files.isRegularFile(path) || !Files.isReadable(path)
                || !path.toString().endsWith(".jar"))
            throw new IllegalArgumentException("A readable JAR inside lib is required");
        return path;
    }

    private URLClassLoader load(Path path) throws IOException {
        verifyDependencies(path, library.toRealPath(), new HashSet<>());
        return new URLClassLoader(new java.net.URL[]{path.toUri().toURL()}, getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                // JDBC interfaces and shared logging use the parent, but a bundled driver must
                // never shadow the driver actually installed under lib.
                if (name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jakarta.")
                        || name.startsWith("org.slf4j.")) return super.loadClass(name, resolve);
                synchronized (getClassLoadingLock(name)) {
                    var type = findLoadedClass(name);
                    if (type == null) {
                        try { type = findClass(name); }
                        catch (ClassNotFoundException exception) { type = super.loadClass(name, false); }
                    }
                    if (resolve) resolveClass(type);
                    return type;
                }
            }
        };
    }

    private void verifyDependencies(Path path, Path root, Set<Path> visited) throws IOException {
        if (!visited.add(path)) return;
        try (var jar = new JarFile(path.toFile())) {
            var index = jar.getJarEntry("META-INF/INDEX.LIST");
            if (index != null) {
                try (var input = jar.getInputStream(index)) {
                    var lines = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
                    if (lines.isEmpty() || !lines.getFirst().equals("JarIndex-Version: 1.0"))
                        throw new IllegalArgumentException("Unsupported JAR index");
                    boolean reference = false;
                    for (String line : lines.subList(1, lines.size())) {
                        if (line.isBlank()) reference = true;
                        else if (reference) {
                            verifyReference(path, root, line, visited);
                            reference = false;
                        }
                    }
                }
            }
            var manifest = jar.getManifest();
            String dependencies = manifest == null ? null : manifest.getMainAttributes().getValue("Class-Path");
            if (dependencies == null || dependencies.isBlank()) return;
            for (String dependency : dependencies.trim().split("\\s+")) {
                verifyReference(path, root, dependency, visited);
            }
        }
    }

    private void verifyReference(Path path, Path root, String reference, Set<Path> visited) throws IOException {
        var uri = URI.create(reference);
        if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || uri.getPath() == null || uri.getPath().contains("\\"))
            throw new IllegalArgumentException("Driver dependencies must stay inside lib");
        var target = path.getParent().resolve(uri.getPath()).normalize();
        if (!target.startsWith(root)) throw new IllegalArgumentException("Driver dependency escapes lib");
        // Vendors may list optional JARs. If installed, they must also stay inside lib.
        if (Files.exists(target) || Files.isSymbolicLink(target)) {
            target = target.toRealPath();
            if (!target.startsWith(root) || !Files.isRegularFile(target))
                throw new IllegalArgumentException("Driver dependency escapes lib");
            verifyDependencies(target, root, visited);
        }
    }

    private Driver instance(Class<? extends Driver> type) throws ReflectiveOperationException {
        var driver = instances.get(type);
        if (driver == null) {
            driver = type.getDeclaredConstructor().newInstance();
            instances.put(type, driver);
        }
        return driver;
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "The configured JDBC driver class is unavailable or does not support this database URL");
    }

    @PreDestroy
    public synchronized void close() {
        for (var loader : loaders.values()) try { loader.close(); } catch (IOException ignored) { }
        loaders.clear();
        instances.clear();
    }
}