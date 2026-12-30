package psy;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

final class CGenerator {
    private final Model m;
    private final StringBuilder code = new StringBuilder();

    CGenerator(Model model) { m = model; }

    static Path write(Model model, Path source) throws IOException {
        Path dir = Files.createDirectories(Path.of("build", "c"));
        String name = source.getFileName().toString().replaceFirst("[.]psy$", "");
        Path target = dir.resolve(name + ".c");
        Path temp = Files.createTempFile(dir, "psy-", ".tmp");
        try {
            Files.writeString(temp, new CGenerator(model).generate());
            return Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void line(String text) { code.append(text).append('\n'); }

    private static String literal(double x) { return "(" + Double.toString(x) + ")"; }

    private String expr(Expr e, String array) {
        return switch (e) {
            case Expr.Constant c -> literal(c.value());
            case Expr.Slot s -> array + "[" + s.index() + "]";
            case Expr.Negate n -> "(-" + expr(n.operand(), array) + ")";
            case Expr.Binary b -> "(" + expr(b.left(), array) + " " + b.op() + " "
                    + expr(b.right(), array) + ")";
            case Expr.Sum sum -> "(" + expr(sum.base(), array) + sum.terms().stream()
                    .map(t -> " + " + expr(t, array)).collect(Collectors.joining()) + ")";
        };
    }

    private void propagate() {
        m.bindings().forEach((to, from) -> {
            line("            v[" + to + "] = v[" + from + "];");
            bound(to, "tick");
        });
    }

    private void bound(int slot, String tick) {
        var range = m.ranges().get(slot);
        if (range == null) return;
        String x = "v[" + slot + "]";
        String lo = literal(range.min()), hi = literal(range.max());
        if (range.clamp()) {
            line("            if (" + x + " < " + lo + ") " + x + " = " + lo + ";");
            line("            if (" + x + " > " + hi + ") " + x + " = " + hi + ";");
        } else {
            line("            if (" + x + " < " + lo + " || " + x + " > " + hi
                    + ") { fprintf(stderr, \"Out of range: " + m.names().get(slot)
                    + " at run %lld tick %lld\\n\", run, " + tick + "); return 1; }");
        }
    }

    private void trigger(Model.Trigger trigger) {
        String condition = switch (trigger) {
            case Model.Timer timer -> "tick == " + timer.at();
            case Model.Crossing c -> {
                String threshold = literal(c.threshold());
                yield "prev[" + c.slot() + "] " + (c.above() ? "<= " : ">= ") + threshold
                    + " && v[" + c.slot() + "] " + (c.above() ? "> " : "< ") + threshold;
            }
        };
        line("            if (" + condition + ") {");
        var options = trigger.outcomes();
        if (options.size() > 1) line("                double draw = unit(&rng) * 100;");
        for (int i = 0; i < options.size(); i++) {
            var option = options.get(i);
            String branch = i == 0 ? "" : "else ";
            if (i < options.size()-1) branch += "if (draw < " + literal(option.upperPercent()) + ") ";
            line("                " + branch + "fired[" + m.events().indexOf(option.event()) + "] = 1;");
        }
        line("            }");
    }

    private void check(String slot, int i, boolean weight) {
        String condition = "!isfinite(" + slot + ")" + (weight ? " || " + slot + " < 0" : "");
        line("            if (" + condition + ") { fprintf(stderr, \"Invalid " + m.names().get(i)
                + " at run %lld tick %lld\\n\", run, tick); return 1; }");
    }

    String generate() throws IOException {
        var exp = m.experiment();
        boolean multi = exp.repeats() > 1;
        boolean stochastic = !exp.samples().isEmpty() || m.triggers().stream().anyMatch(t -> t.outcomes().size()>1);
        line("""
                // PsyHDL C23. Compile with -ffp-contract=off and link with -lm.
                #include <math.h>
                #include <stdint.h>
                #include <stdio.h>
                #include <string.h>
                """);
        if (stochastic) {
            try (var in = CGenerator.class.getResourceAsStream("/random.c")) {
                if (in == null) throw new IOException("Missing random.c");
                line(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        line("enum { N = " + m.names().size() + " };");
        line("static const double initial[N] = {" + Arrays.stream(m.initial())
                .mapToObj(Double::toString).collect(Collectors.joining(", ")) + "};");
        line("int main(void) {");
        line("    static double v[N], prev[N];");
        String header = (multi ? "run_id," : "") + "time_s," + String.join(",", m.names());
        line("    puts(\"" + header + m.events().stream().map(s -> ",event." + s)
                .collect(Collectors.joining()) + "\");");
        if (stochastic) line("    uint64_t series = UINT64_C(" + exp.seed() + ");");
        line("    for (long long run = 1; run <= " + exp.repeats() + "; ++run) {");
        line("        long long tick = 0;");
        if (stochastic) line("        uint64_t rng = next_word(&series);");
        line("        memcpy(v, initial, sizeof v);");
        exp.samples().forEach((i, dist) -> {
            line("        v[" + i + "] = " + literal(dist.mean()) + " + " + literal(dist.sigma()) + " * gaussian(&rng);");
            check("v[" + i + "]", i, false);
            bound(i, "tick");
            if (m.dynamicWeights().contains(i)) check("v[" + i + "]", i, true);
        });
        line("        memcpy(prev, v, sizeof v);");
        line("        for (;; ++tick) {");
        if (!m.events().isEmpty()) line("            int fired[" + m.events().size() + "] = {0};");
        changes();
        propagate();
        m.triggers().forEach(this::trigger);
        // prev can be reused for the event snapshot after all crossings are evaluated.
        if (!m.actions().isEmpty()) {
            line("            memcpy(prev, v, sizeof v);");
            for (var action : m.actions()) {
                int i = action.slot();
                line("            if (fired[" + m.events().indexOf(action.event()) + "]) v[" + i
                        + "] += " + expr(action.delta(), "prev") + ";");
                check("v[" + i + "]", i, false);
            }
            m.actions().stream().map(Model.Update::slot).distinct().forEach(i -> bound(i, "tick"));
            for (int i : m.dynamicWeights()) check("v[" + i + "]", i, true);
            propagate();
        }
        if (multi) line("            printf(\"%lld,\", run);");
        line("            printf(\"%.17g\", tick * " + literal(m.step().doubleValue()) + ");");
        line("            for (int i = 0; i < N; ++i) printf(\",%.17g\", v[i]);");
        if (!m.events().isEmpty())
            line("            for (int i = 0; i < " + m.events().size() + "; ++i) printf(\",%d\", fired[i]);");
        line("            putchar('\\n');");
        line("            if (tick == " + m.ticks() + ") break;");
        line("            memcpy(prev, v, sizeof v);");
        m.retention().forEach((i, factor) -> {
            line("            v[" + i + "] *= " + literal(factor) + ";");
            bound(i, "tick + 1");
        });
        m.rates().forEach((i, rate) -> {
            line("            v[" + i + "] += " + literal(m.step().doubleValue()) + " * " + expr(rate, "prev") + ";");
            check("v[" + i + "]", i, false);
            bound(i, "tick + 1");
        });
        line("        }\n    }\n    return fflush(stdout) || ferror(stdout);\n}");
        return code.toString();
    }

    private void changes() {
        if (m.changes().isEmpty()) return;
        line("            switch (tick) {");
        new TreeMap<>(m.changes()).forEach((tick, changes) -> {
            line("            case " + tick + ":");
            changes.forEach((i, x) -> line("                v[" + i + "] = " + literal(x) + ";"));
            line("                break;");
        });
        line("            }");
    }
}
