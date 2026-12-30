package psy;

import java.math.BigDecimal;
import java.util.*;
import org.antlr.v4.runtime.*;
import psy.PsyParser.*;

final class Compiler {
    private final Map<String,Integer> slots = new LinkedHashMap<>();
    private final Set<String> inputs = new HashSet<>();
    private final Set<String> pending = new LinkedHashSet<>();

    static Model compile(CharStream source) {
        var errors = new BaseErrorListener() {
            @Override public void syntaxError(Recognizer<?,?> r, Object token, int line,
                    int col, String msg, RecognitionException ex) {
                throw new IllegalArgumentException(line + ":" + (col+1) + " " + msg);
            }
        };
        var lexer = new PsyLexer(source);
        lexer.removeErrorListeners();
        lexer.addErrorListener(errors);
        var parser = new PsyParser(new CommonTokenStream(lexer));
        parser.removeErrorListeners();
        parser.addErrorListener(errors);
        return new Compiler().build(parser.file());
    }

    private static void require(boolean ok, ParserRuleContext ctx, String message) {
        if (!ok) throw new IllegalArgumentException(ctx.start.getLine() + ":" +
                (ctx.start.getCharPositionInLine()+1) + " " + message);
    }

    private static double number(ParserRuleContext ctx) {
        double x = Double.parseDouble(ctx.getText());
        require(Double.isFinite(x), ctx, "Number out of range");
        return x;
    }

    private Model build(FileContext file) {
        var hierarchy = new Hierarchy(file);
        var declarations = hierarchy.collect(ComponentContext::decl);
        var memories = new HashSet<Integer>();
        var dynamicWeights = new LinkedHashSet<Integer>();
        double[] initial = new double[declarations.size()];
        for (var item : declarations) {
            var decl = item.node();
            String name = item.prefix() + decl.identifier().getText();
            require(!name.equals("time_s") && !slots.containsKey(name), decl, "Duplicate or reserved name " + name);
            int i = slots.size();
            slots.put(name, i);
            if (decl.value() != null) initial[i] = number(decl.value());
            if (decl.kind.getText().equals("state")) pending.add(name);
            if (decl.kind.getText().equals("memory")) memories.add(i);
            if (decl.kind.getText().equals("input")) inputs.add(name);
        }
        var states = Set.copyOf(pending);
        var rates = new LinkedHashMap<Integer,Model.Expr>();
        for (var item : hierarchy.collect(ComponentContext::equation)) {
            var eq = item.node();
            String prefix = item.prefix();
            String name = prefix + eq.identifier().getText();
            require(pending.remove(name), eq, "Expected state without a previous equation: " + name);
            rates.put(slots.get(name), expression(eq.expr(), prefix));
        }
        var incoming = new LinkedHashMap<Integer, List<Model.Expr>>();
        var bindings = new LinkedHashMap<Integer,Integer>();
        for (var item : hierarchy.collect(ComponentContext::connection)) {
            var link = item.node();
            String prefix = item.prefix();
            String source = prefix + link.source.getText();
            String target = prefix + link.target.getText();
            require(slots.containsKey(source), link, "Unknown source " + source);
            int from = slots.get(source);
            Integer to = slots.get(target);
            if (inputs.contains(target)) {
                require(link.target.identifier().size() > 1 && link.arrow.getText().equals("->")
                        && link.value() == null && link.parameter == null,
                        link, "Use an unweighted -> to drive a child input");
                require(bindings.put(to, from) == null, link, "Multiple drivers for " + target);
                continue;
            }
            require(states.contains(target),
                    link, "Expected state target " + target);
            pending.remove(target);
            int sign = link.arrow.getText().equals("->") ? 1 : -1;
            var terms = incoming.computeIfAbsent(to, k -> new ArrayList<>());
            double weight;
            if (link.parameter == null) {
                weight = link.value() == null ? 1 : number(link.value());
            } else {
                String name = prefix + link.parameter.getText();
                Integer slot = slots.get(name);
                require(slot != null && !inputs.contains(name) && !states.contains(name), link, "Expected parameter or memory for weight " + name);
                weight = initial[slot];
                if (memories.contains(slot)) {
                    require(weight >= 0, link, "Negative initial weight " + name);
                    dynamicWeights.add(slot);
                    terms.add(v -> sign * v[slot] * v[from]);
                    continue;
                }
            }
            require(weight >= 0, link, "Weight must be non-negative");
            terms.add(v -> sign * weight * v[from]);
        }
        // Lower links to derivatives so the simulator uses one shared snapshot.
        require(!states.isEmpty() || !memories.isEmpty(), file, "Expected state or memory");
        incoming.forEach((slot, terms) -> {
            Model.Expr base = rates.getOrDefault(slot, v -> 0);
            rates.put(slot, values -> {
                double sum = base.eval(values);
                for (var term : terms) sum += term.eval(values);
                return sum;
            });
        });
        require(pending.isEmpty(), file, "Expected equation or incoming link for each state " + pending);
        BigDecimal step = seconds(file.duration(1));
        require(step.doubleValue() > 0 && Double.isFinite(step.doubleValue()), file.duration(1), "Invalid step");
        int ticks = tick(file.duration(0), step);
        var changes = new HashMap<Integer, Map<Integer, Double>>();
        for (var change : file.change()) {
            String name = change.path().getText();
            require(inputs.contains(name) && !bindings.containsKey(slots.get(name)), change, "Expected input: " + name);
            int t = tick(change.duration(), step);
            require(t <= ticks, change, "Change after end");
            var row = changes.computeIfAbsent(t, k -> new HashMap<>());
            require(row.put(slots.get(name), number(change.value())) == null, change, "Duplicate input change");
        }
        var events = new LinkedHashSet<String>();
        var triggers = new ArrayList<Model.Trigger>();
        for (var item : hierarchy.collect(ComponentContext::trigger)) {
            var t = item.node();
            String prefix = item.prefix();
            String event = prefix + t.eventName.getText();
            events.add(event);
            if (t.duration() != null) {
                int at = tick(t.duration(), step);
                require(at <= ticks, t, "Event after end");
                triggers.add(new Model.Timer(event, at));
            } else {
                String name = prefix + t.path().getText();
                require(slots.containsKey(name), t, "Unknown name " + name);
                triggers.add(new Model.Crossing(event, slots.get(name), number(t.value()),
                        t.direction.getText().equals("above")));
            }
        }
        var actions = new ArrayList<Model.Update>();
        for (var item : hierarchy.collect(ComponentContext::handler)) {
            var h = item.node();
            String prefix = item.prefix();
            String event = prefix + h.path().getText();
            require(events.contains(event), h, "No trigger for " + event);
            for (var a : h.action()) {
                Integer i = slots.get(prefix + a.path().getText());
                require(i != null && (rates.containsKey(i) || memories.contains(i)), a, "Expected state or memory " + a.path().getText());
                actions.add(new Model.Update(event, i, expression(a.expr(), prefix)));
            }
        }
        var retention = new LinkedHashMap<Integer,Double>();
        for (var item : hierarchy.collect(ComponentContext::fading)) {
            var rule = item.node();
            String name = item.prefix() + rule.path().getText();
            Integer slot = slots.get(name);
            require(slot != null && memories.contains(slot), rule, "Expected memory " + name);
            require(!retention.containsKey(slot), rule, "Duplicate decay for " + name);
            double halfLife = seconds(rule.duration()).doubleValue();
            require(halfLife > 0 && Double.isFinite(halfLife), rule, "Invalid half-life");
            retention.put(slot, Math.pow(0.5, step.doubleValue() / halfLife));
        }
        return new Model(List.copyOf(slots.keySet()), initial, rates, changes, step, ticks,
                List.copyOf(events), triggers, actions, resolve(bindings, file), retention, dynamicWeights);
    }

    // Collapse input chains to their ultimate driver, independent of declaration order.
    private static Map<Integer,Integer> resolve(Map<Integer,Integer> bindings, FileContext file) {
        var resolved = new LinkedHashMap<Integer,Integer>();
        for (int target : bindings.keySet()) {
            int source = target;
            var chain = new LinkedHashSet<Integer>();
            while (bindings.containsKey(source) && !resolved.containsKey(source)) {
                require(chain.add(source), file, "Cyclic input bindings");
                source = bindings.get(source);
            }
            int driver = resolved.getOrDefault(source, source);
            for (int slot : chain) resolved.put(slot, driver);
        }
        return resolved;
    }

    private static BigDecimal seconds(DurationContext ctx) {
        return new BigDecimal(ctx.NUM().getText()).movePointLeft(ctx.unit.getText().equals("ms") ? 3 : 0);
    }

    private static int tick(DurationContext ctx, BigDecimal step) {
        try {
            return seconds(ctx).divide(step, 0, java.math.RoundingMode.UNNECESSARY).intValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(ctx.start.getLine() + ": Time must be a whole multiple of step within int range");
        }
    }

    private Model.Expr expression(ExprContext e, String prefix) {
        if (e.NUM() != null) {
            double x = number(e);
            return v -> x;
        }
        if (e.path() != null) {
            Integer i = slots.get(prefix + e.getText());
            require(i != null, e, "Unknown name " + e.getText());
            return v -> v[i];
        }
        var a = expression(e.expr(0), prefix);
        if (e.op == null) {
            if (e.start.getText().equals("-")) return v -> -a.eval(v);
            return a;
        }
        var b = expression(e.expr(1), prefix);
        return switch (e.op.getText()) {
            case "+" -> v -> a.eval(v) + b.eval(v);
            case "-" -> v -> a.eval(v) - b.eval(v);
            case "*" -> v -> a.eval(v) * b.eval(v);
            case "/" -> v -> a.eval(v) / b.eval(v);
            default -> throw new AssertionError();
        };
    }
}
