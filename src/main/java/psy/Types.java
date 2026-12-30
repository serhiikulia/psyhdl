package psy;

import java.util.*;
import psy.PsyParser.*;

final class Types {
    record Type(boolean time, Double min, Double max) {}
    record Range(double min, double max, boolean clamp) {
        double apply(double value, String name, long tick) {
            if (!Double.isFinite(value))
                throw new IllegalArgumentException("Non-finite " + name + " at tick " + tick);
            if (value >= min && value <= max) return value;
            if (clamp) return Math.clamp(value, min, max);
            throw new IllegalArgumentException(name + " = " + value + " outside [" + min + ".." + max
                    + "] at tick " + tick);
        }
    }

    private static final Type REAL = new Type(false, null, null);
    private final Map<String,Type> aliases = new HashMap<>();

    Types(List<TypeDefContext> definitions) {
        for (var def : definitions) {
            String name = def.identifier().getText();
            Compiler.require(!name.equals("real") && !name.equals("time")
                && aliases.putIfAbsent(name, base(def.baseType())) == null, def, "Duplicate or reserved type " + name);
        }
    }

    private static Type base(BaseTypeContext ctx) {
        if (ctx.value().isEmpty()) return ctx.getText().equals("real") ? REAL : new Type(true, null, null);
        double min = Compiler.number(ctx.value(0)), max = Compiler.number(ctx.value(1));
        Compiler.require(min <= max, ctx, "Reversed range");
        return new Type(false, min, max);
    }

    Type resolve(DeclContext decl) {
        var a = decl.annotation();
        if (a == null) return REAL;
        Type type = a.baseType() == null ? aliases.get(a.identifier().getText()) : base(a.baseType());
        Compiler.require(type != null, a, "Unknown type " + a.getText());
        Compiler.require(type.min() != null || a.modeName == null, a, "Range policy requires bounds");
        Compiler.require(!type.time() || decl.kind.getText().equals("parameter"), a, "time requires a parameter");
        return type;
    }
}
