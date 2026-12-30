package psy;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.antlr.v4.runtime.CharStreams;
import psy.PsyParser.*;

final class Imports {
    private final Path root;
    private final Map<String,ComponentContext> loaded = new HashMap<>();
    private final Set<String> loading = new LinkedHashSet<>();
    private final Map<ComponentContext, Map<String,ComponentContext>> scopes = new IdentityHashMap<>();

    Imports(Path root) { this.root = root; }

    Map<String,ComponentContext> register(List<InclusionContext> imports, List<ComponentContext> local) {
        var scope = new HashMap<String,ComponentContext>();
        for (var inclusion : imports) {
            String path = inclusion.qualified().getText();
            var module = load(path);
            String type = module.identifier().getText();
            if (scope.putIfAbsent(type, module) != null)
                throw new IllegalArgumentException(inclusion.start.getLine() + ": Duplicate import " + type);
        }
        for (var module : local) {
            String type = module.identifier().getText();
            if (scope.putIfAbsent(type, module) != null)
                throw new IllegalArgumentException(module.start.getLine() + ": Duplicate module " + type);
            scopes.put(module, scope);
        }
        return scope;
    }

    ComponentContext resolve(ComponentContext parent, String type) {
        return scopes.get(parent).get(type);
    }

    private ComponentContext load(String path) {
        if (loaded.containsKey(path)) return loaded.get(path);
        if (!loading.add(path))
            throw new IllegalArgumentException("Import cycle: " + String.join(" -> ", loading) + " -> " + path);
        ComponentContext module;
        if (path.startsWith("psy.")) {
            module = StandardLibrary.load(path);
            register(List.of(), List.of(module));
        } else {
            if (root == null) throw new IllegalArgumentException("Local import " + path + " requires a project file");
            String relative = path.replace('.', '/') + ".psy";
            try {
                Path base = root.toRealPath();
                Path file = base.resolve(relative).toRealPath();
                if (!file.startsWith(base) || !Files.isRegularFile(file))
                    throw new IllegalArgumentException("Expected a file inside the project");
                var library = Compiler.parser(CharStreams.fromPath(file)).library();
                module = library.component();
                if (!path.endsWith("." + module.identifier().getText()))
                    throw new IllegalArgumentException("Module name must match filename");
                register(library.inclusion(), List.of(module));
            } catch (IOException | IllegalArgumentException e) {
                throw new IllegalArgumentException(relative + ": " + e.getMessage(), e);
            }
        }
        loading.remove(path);
        loaded.put(path, module);
        return module;
    }
}
