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
        double[] initial = new double[file.decl().size()];
        for (var decl : file.decl()) {
            String name = decl.ID().getText();
            require(!name.equals("time_s") && !slots.containsKey(name), decl, "Duplicate or reserved name " + name);
            int i = slots.size();
            slots.put(name, i);
            if (decl.value() != null) initial[i] = number(decl.value());
            if (decl.kind.getText().equals("state")) pending.add(name);
            if (decl.kind.getText().equals("input")) inputs.add(name);
        }
        var states = Set.copyOf(pending);
        var rates = new LinkedHashMap<Integer,Model.Expr>();
        for (var eq : file.equation()) {
            String name = eq.ID().getText();
            require(pending.remove(name), eq, "Expected state without a previous equation: " + name);
            rates.put(slots.get(name), expression(eq.expr()));
        }
        var incoming = new LinkedHashMap<Integer, List<Model.Expr>>();
        for (var link : file.connection()) {
            String source = link.source.getText();
            String target = link.target.getText();
            require(slots.containsKey(source), link, "Unknown source " + source);
            int from = slots.get(source);
            Integer to = slots.get(target);
            require(states.contains(target),
                    link, "Expected state target " + target);
            pending.remove(target);
            double weight;
            if (link.parameter == null) {
                weight = number(link.value());
            } else {
                String name = link.parameter.getText();
                Integer slot = slots.get(name);
                require(slot != null && !inputs.contains(name) && !states.contains(name), link, "Expected weight parameter " + name);
                weight = initial[slot];
            }
            require(weight >= 0, link, "Weight must be non-negative");
            double gain = link.arrow.getText().equals("->") ? weight : -weight;
            incoming.computeIfAbsent(to, k -> new ArrayList<>()).add(v -> gain * v[from]);
        }
        // Lower links to derivatives so the simulator uses one shared snapshot.
        require(!states.isEmpty(), file, "Expected at least one state");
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
            String name = change.ID().getText();
            require(inputs.contains(name), change, "Expected input: " + name);
            int t = tick(change.duration(), step);
            require(t <= ticks, change, "Change after end");
            var row = changes.computeIfAbsent(t, k -> new HashMap<>());
            require(row.put(slots.get(name), number(change.value())) == null, change, "Duplicate input change");
        }
        var events = new LinkedHashSet<String>();
        var triggers = new ArrayList<Model.Trigger>();
        for (var t : file.trigger()) {
            String event = t.eventName.getText();
            events.add(event);
            if (t.duration() != null) {
                int at = tick(t.duration(), step);
                require(at <= ticks, t, "Event after end");
                triggers.add(new Model.Timer(event, at));
            } else {
                String name = t.ID(0).getText();
                require(slots.containsKey(name), t, "Unknown name " + name);
                triggers.add(new Model.Crossing(event, slots.get(name), number(t.value()),
                        t.direction.getText().equals("above")));
            }
        }
        var actions = new ArrayList<Model.Update>();
        for (var h : file.handler()) {
            String event = h.ID().getText();
            require(events.contains(event), h, "No trigger for " + event);
            for (var a : h.action()) {
                Integer i = slots.get(a.ID().getText());
                require(i != null && rates.containsKey(i), a, "Expected state " + a.ID().getText());
                actions.add(new Model.Update(event, i, expression(a.expr())));
            }
        }
        return new Model(List.copyOf(slots.keySet()), initial, rates, changes, step, ticks,
                List.copyOf(events), triggers, actions);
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

    private Model.Expr expression(ExprContext e) {
        if (e.NUM() != null) {
            double x = number(e);
            return v -> x;
        }
        if (e.ID() != null) {
            Integer i = slots.get(e.getText());
            require(i != null, e, "Unknown name " + e.getText());
            return v -> v[i];
        }
        var a = expression(e.expr(0));
        if (e.op == null) {
            if (e.start.getText().equals("-")) return v -> -a.eval(v);
            return a;
        }
        var b = expression(e.expr(1));
        return switch (e.op.getText()) {
            case "+" -> v -> a.eval(v) + b.eval(v);
            case "-" -> v -> a.eval(v) - b.eval(v);
            case "*" -> v -> a.eval(v) * b.eval(v);
            case "/" -> v -> a.eval(v) / b.eval(v);
            default -> throw new AssertionError();
        };
    }
}
