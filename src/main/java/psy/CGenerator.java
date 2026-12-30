package psy;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

final class CGenerator {
    private final Model m;
    private final StringBuilder code = new StringBuilder();

    private final Set<Integer> pulseTargets = new LinkedHashSet<>();
    private final Map<Integer,Integer> queues = new TreeMap<>();

    CGenerator(Model model) {
        m = model;
        for (var pulse : m.pulses()) pulseTargets.add(pulse.target());
        for (var trigger : m.triggers())
            for (var outcome : trigger.outcomes()) reserve(outcome.event(), outcome.lag());
        for (var schedule : m.schedules()) reserve(schedule.event(), schedule.lag());
    }

    private void pulseStorage() {
        for (int target : pulseTargets) line("        long long until" + target + " = 0;");
        for (int i = 0; i < m.pulses().size(); i++) {
            var pulse = m.pulses().get(i);
            if (pulse.lag() > m.ticks()) continue;
            line("        static unsigned char channel" + i + "[" + pulse.lag() + "];");
            line("        memset(channel" + i + ", 0, sizeof channel" + i + ");");
        }
    }

    private void receivePulses() {
        for (int i = 0; i < m.pulses().size(); i++) {
            var pulse = m.pulses().get(i);
            if (pulse.lag() > m.ticks()) continue;
            String end = "until" + pulse.target();
            String arrival = "channel" + i + "[tick % " + pulse.lag() + "]";
            line("            if (" + arrival + " && tick + " + pulse.width() + " > " + end
                    + ") " + end + " = tick + " + pulse.width() + ";");
        }
        for (int target : pulseTargets) {
            line("            v[" + target + "] = tick < until" + target + ";");
            bound(target, "tick");
        }
    }

    private void sendPulses() {
        for (int i = 0; i < m.pulses().size(); i++) {
            var pulse = m.pulses().get(i);
            if (pulse.lag() > m.ticks()) continue;
            line("            channel" + i + "[tick % " + pulse.lag() + "] = fired["
                    + m.events().indexOf(pulse.event()) + "];");
        }
    }

    private void reserve(String event, int lag) {
        if (lag > 0 && lag <= m.ticks()) queues.merge(m.events().indexOf(event), lag, Math::max);
    }

    private String emit(String event, int lag) {
        int index = m.events().indexOf(event);
        if (lag == 0) return "fired[" + index + "] = 1;";
        if (lag > m.ticks()) return "(void)0;";
        return "queue" + index + "[(tick + " + lag + ") % " + queues.get(index) + "] = 1;";
    }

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

    private String guard(Condition condition) {
        return switch (condition) {
            case Condition.Comparison c -> "(finite_operand(" + expr(c.left(), "v") + ") " + c.op()
                    + " finite_operand(" + expr(c.right(), "v") + "))";
            case Condition.Logical c -> "(" + guard(c.left()) + " " + c.op() + " " + guard(c.right()) + ")";
            case Condition.Not c -> "(!" + guard(c.operand()) + ")";
            case Condition.Fired ignored -> throw new IllegalArgumentException("fired requires an assertion");
        };
    }

    private void advanceMachines() {
        if (m.machines().isEmpty()) return;
        for (int i = 0; i < m.machines().size(); i++) {
            line("            int target" + i + " = -1;");
            for (var t : m.machines().get(i).transitions()) {
                String test = t.guard() == null ? "tick - entered" + i + " >= " + t.delay() : guard(t.guard());
                line("            if (target" + i + " < 0 && active" + i + " == " + t.from() + " && "
                        + test + ") target" + i + " = " + t.to() + ";");
            }
        }
        for (int i = 0; i < m.machines().size(); i++) {
            line("            if (target" + i + " >= 0) {");
            line("                v[active" + i + "] = 0;");
            line("                active" + i + " = target" + i + ";");
            line("                v[active" + i + "] = 1;");
            line("                entered" + i + " = tick;");
            line("            }");
        }
        propagate();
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
            line("                " + branch + emit(option.event(), option.lag()));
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
                #include <stdlib.h>
                #include <string.h>
                """);
        if (!m.machines().isEmpty()) line("""
                [[maybe_unused]] static double finite_operand(double x) {
                    if (!isfinite(x)) {
                        fputs("Non-finite transition operand\\n", stderr);
                        exit(1);
                    }
                    return x;
                }
                """);
        if (stochastic) {
            try (var in = CGenerator.class.getResourceAsStream("/random.c")) {
                if (in == null) throw new IOException("Missing random.c");
                line(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        line("enum { N = " + m.names().size() + ", TOTAL = N + " + m.delays().size() + " };");
        line("static const double initial[TOTAL] = {" + Arrays.stream(m.initial())
                .mapToObj(Double::toString).collect(Collectors.joining(", ")) + "};");
        line("int main(void) {");
        line("    static double v[TOTAL], prev[TOTAL];");
        String header = (multi ? "run_id," : "") + "time_s," + String.join(",", m.names());
        line("    puts(\"" + header + m.events().stream().map(s -> ",event." + s)
                .collect(Collectors.joining()) + "\");");
        if (stochastic) line("    uint64_t series = UINT64_C(" + exp.seed() + ");");
        line("    for (long long run = 1; run <= " + exp.repeats() + "; ++run) {");
        line("        long long tick = 0;");
        if (stochastic) line("        uint64_t rng = next_word(&series);");
        for (int i = 0; i < m.machines().size(); i++) {
            line("        int active" + i + " = " + m.machines().get(i).initialSlot() + ";");
            line("        [[maybe_unused]] long long entered" + i + " = 0;");
        }
        pulseStorage();
        queues.forEach((id, size) -> {
            line("        static unsigned char queue" + id + "[" + size + "];");
            line("        memset(queue" + id + ", 0, sizeof queue" + id + ");");
        });
        for (var delay : m.delays()) {
            if (delay.lag() <= m.ticks())
                line("        static double history" + delay.hidden() + "[" + delay.lag() + "];");
        }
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
        for (var delay : m.delays()) {
            if (delay.lag() <= m.ticks())
                line("            if (tick >= " + delay.lag() + ") v[" + delay.hidden()
                    + "] = history" + delay.hidden() + "[tick % " + delay.lag() + "];");
        }
        receivePulses();
        propagate();
        advanceMachines();
        queues.forEach((id, size) -> {
            String cell = "queue" + id + "[tick % " + size + "]";
            line("            fired[" + id + "] = " + cell + ";");
            line("            " + cell + " = 0;");
        });
        m.triggers().forEach(this::trigger);
        sendPulses();
        for (var schedule : m.schedules())
            line("            if (fired[" + m.events().indexOf(schedule.cause()) + "]) "
                    + emit(schedule.event(), schedule.lag()));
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
        for (var delay : m.delays()) {
            if (delay.lag() <= m.ticks())
                line("            history" + delay.hidden() + "[tick % " + delay.lag() + "] = v[" + delay.source() + "];");
        }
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
