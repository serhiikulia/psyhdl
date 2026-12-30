package psy;

import java.util.*;
import java.util.function.Function;
import org.antlr.v4.runtime.ParserRuleContext;
import psy.PsyParser.*;

final class Hierarchy {
    record Scoped<T>(String prefix, T node) {}
    private final Map<String, ComponentContext> modules = new HashMap<>();
    private final List<Scoped<ComponentContext>> instances = new ArrayList<>();

    Hierarchy(FileContext file) {
        for (var inclusion : file.inclusion()) {
            String path = inclusion.qualified().getText();
            if (!StandardLibrary.paths.contains(path))
                throw error(inclusion, "Unknown library module " + path);
            var imported = StandardLibrary.load(path);
            if (modules.putIfAbsent(imported.identifier().getText(), imported) != null)
                throw error(inclusion, "Duplicate import " + path);
        }
        for (var module : file.component()) {
            String type = module.identifier().getText();
            if (modules.put(type, module) != null) throw error(module, "Duplicate module " + type);
        }
        String root = file.root == null ? file.component().getLast().identifier().getText() : file.root.getText();
        expand(root, "", new HashSet<>(), file);
    }

    private void expand(String type, String prefix, Set<String> active, ParserRuleContext site) {
        var module = modules.get(type);
        if (module == null) throw error(site, "Unknown module " + type);
        if (!active.add(type)) throw error(site, "Recursive instance " + prefix + type);
        instances.add(new Scoped<>(prefix, module));
        var names = new HashSet<String>();
        for (var decl : module.decl()) names.add(decl.identifier().getText());
        for (var child : module.instance()) {
            String name = child.name.getText();
            if (!names.add(name) || name.equals("event"))
                throw error(child, "Duplicate or reserved instance " + prefix + name);
            expand(child.type.getText(), prefix + name + ".", active, child);
        }
        active.remove(type);
    }

    <T> List<Scoped<T>> collect(Function<ComponentContext,List<T>> select) {
        var result = new ArrayList<Scoped<T>>();
        for (var instance : instances)
            for (var node : select.apply(instance.node()))
                result.add(new Scoped<>(instance.prefix(), node));
        return result;
    }

    private static IllegalArgumentException error(ParserRuleContext site, String message) {
        return new IllegalArgumentException(site.start.getLine() + ": " + message);
    }
}
