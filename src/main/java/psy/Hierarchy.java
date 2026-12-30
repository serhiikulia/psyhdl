package psy;

import java.util.*;
import java.util.function.Function;
import org.antlr.v4.runtime.ParserRuleContext;
import psy.PsyParser.*;

final class Hierarchy {
    record Scoped<T>(String prefix, T node) {}
    private final Imports imports;
    private final Map<String,SettingContext> settings = new HashMap<>();

    Types.Type type(DeclContext decl) { return imports.types((ComponentContext) decl.getParent()).resolve(decl); }

    SettingContext setting(String name) { return settings.get(name); }
    private final List<Scoped<ComponentContext>> instances = new ArrayList<>();

    Hierarchy(FileContext file, java.nio.file.Path directory) {
        imports = new Imports(directory);
        var modules = imports.register(file.inclusion(), file.component(), file.typeDef());
        String root = file.root == null ? file.component().getLast().identifier().getText() : file.root.getText();
        var entry = modules.get(root);
        if (entry == null) throw error(file, "Unknown module " + root);
        expand(entry, "", new HashSet<>(), file);
    }

    private void expand(ComponentContext module, String prefix, Set<ComponentContext> active, ParserRuleContext site) {
        if (!active.add(module)) throw error(site, "Recursive instance " + prefix);
        instances.add(new Scoped<>(prefix, module));
        var names = new HashSet<String>();
        for (var decl : module.decl()) names.add(decl.identifier().getText());
        for (var machine : module.machine()) {
            String name = machine.name.getText();
            if (!names.add(name) || name.equals("event"))
                throw error(machine, "Duplicate or reserved machine " + prefix + name);
        }
        for (var child : module.instance()) {
            String name = child.name.getText();
            if (!names.add(name) || name.equals("event"))
                throw error(child, "Duplicate or reserved instance " + prefix + name);
            var target = imports.resolve(module, child.type.getText());
            if (target == null) throw error(child, "Unknown module " + child.type.getText());
            String path = prefix + name + ".";
            for (var setting : child.setting()) {
                String key = setting.identifier().getText();
                boolean parameter = target.decl().stream().anyMatch(d ->
                        d.kind.getText().equals("parameter") && d.identifier().getText().equals(key));
                if (!parameter) throw error(setting, "Expected parameter " + path + key);
                if (settings.putIfAbsent(path + key, setting) != null)
                    throw error(setting, "Duplicate parameter override " + path + key);
            }
            expand(target, path, active, child);
        }
        active.remove(module);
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
