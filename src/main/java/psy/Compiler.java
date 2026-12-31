package psy;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.*;
import org.antlr.v4.runtime.*;
import psy.PsyParser.*;

final class Compiler {
    private final Map<String,Integer> slots = new LinkedHashMap<>();
    private final Map<String,DurationContext> times = new HashMap<>();
    private final Set<String> inputs = new HashSet<>();
    private final Set<String> pending = new LinkedHashSet<>();

    static Model compile(CharStream source) {
        return compile(source, null);
    }

    static Model compile(CharStream source, Path directory) {
        return new Compiler().build(parse(source), directory);
    }

    static FileContext parse(CharStream source) {
        return parser(source).file();
    }

    static PsyParser parser(CharStream source) {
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
        return parser;
    }

    static void require(boolean ok, ParserRuleContext ctx, String message) {
        if (!ok) throw new IllegalArgumentException(ctx.start.getLine() + ":" +
                (ctx.start.getCharPositionInLine()+1) + " " + message);
    }

    static double number(ParserRuleContext ctx) {
        double x = Double.parseDouble(ctx.getText());
        require(Double.isFinite(x), ctx, "Number out of range");
        return x;
    }

    private Model build(FileContext file, Path directory) {
        long seed = integer(file.seedValue, 0, Long.MAX_VALUE);
        var graph = SocialGraph.expand(file, seed);
        var hierarchy = new Hierarchy(file, directory);
        int repeats = (int) integer(file.repetitions, 1, Integer.MAX_VALUE);
        require(repeats > 0, file, "repeat must be positive");
        var samples = new LinkedHashMap<Integer,Model.Normal>();
        var declarations = hierarchy.collect(ComponentContext::decl);
        var memories = new HashSet<Integer>();
        var dynamicWeights = new LinkedHashSet<Integer>();
        var ranges = new LinkedHashMap<Integer,Types.Range>();
        var definitions = hierarchy.collect(ComponentContext::machine);
        int modeCount = definitions.stream().mapToInt(d -> d.node().modeDecl().size()).sum();
        double[] initial = new double[declarations.size() + modeCount];
        for (var item : declarations) {
            var decl = item.node();
            String name = item.prefix() + decl.identifier().getText();
            require(repeats == 1 || !name.equals("run_id"), decl, "Reserved CSV column run_id");
            require(!name.equals("time_s") && !slots.containsKey(name), decl, "Duplicate or reserved name " + name);
            int i = slots.size();
            slots.put(name, i);
            var setting = hierarchy.setting(name);
            var value = setting == null ? decl.value() : setting.value();
            var dist = setting == null ? decl.distribution() : setting.distribution();
            var type = hierarchy.type(decl);
            var duration = setting == null ? decl.duration() : setting.duration();
            require(type.time() == (decl.duration() != null), decl, "Only time parameters take duration literals");
            require(type.time() == (duration != null), setting == null ? decl : setting, "Unit mismatch for " + name);
            if (duration != null) {
                times.put(name, duration);
                initial[i] = seconds(duration).doubleValue();
                require(Double.isFinite(initial[i]), duration, "Invalid time");
            }
            if (value != null) initial[i] = number(value);
            if (type.min() != null) {
                var mode = decl.annotation().modeName;
                var range = new Types.Range(type.min(), type.max(), mode != null && mode.getText().equals("clamp"));
                ranges.put(i, range);
                if (value != null) initial[i] = range.apply(initial[i], name, 0);
            }
            if (dist != null) {
                double sigma = number(dist.value(1));
                require(sigma >= 0, dist, "Negative standard deviation");
                samples.put(i, new Model.Normal(number(dist.value(0)), sigma));
            }
            if (decl.kind.getText().equals("state")) pending.add(name);
            if (decl.kind.getText().equals("memory")) memories.add(i);
            if (decl.kind.getText().equals("input")) inputs.add(name);
        }
        // Allocate all flags before compiling guards so sibling machines can refer to each other.
        for (var item : definitions) {
            var machine = item.node();
            String path = item.prefix() + machine.name.getText() + ".";
            for (var mode : machine.modeDecl()) {
                String key = path + mode.identifier().getText();
                require(slots.putIfAbsent(key, slots.size()) == null, mode, "Duplicate state " + key);
            }
            String start = path + machine.startState.getText();
            require(slots.containsKey(start), machine, "Unknown initial state " + start);
            initial[slots.get(start)] = 1;
        }
        var states = Set.copyOf(pending);
        var rates = new LinkedHashMap<Integer,Expr>();
        for (var item : hierarchy.collect(ComponentContext::equation)) {
            var eq = item.node();
            String prefix = item.prefix();
            String name = prefix + eq.identifier().getText();
            require(pending.remove(name), eq, "Expected state without a previous equation: " + name);
            rates.put(slots.get(name), expression(eq.expr(), prefix));
        }
        BigDecimal step = seconds(file.duration(1));
        require(step.doubleValue() > 0 && Double.isFinite(step.doubleValue()), file.duration(1), "Invalid step");
        int ticks = tick(file.duration(0), step);
        var machines = new ArrayList<Model.Machine>();
        for (var item : definitions) {
            var machine = item.node();
            String path = item.prefix() + machine.name.getText() + ".";
            var transitions = new ArrayList<Model.Transition>();
            for (var t : machine.transition()) {
                Integer from = slots.get(path + t.source.getText());
                Integer to = slots.get(path + t.target.getText());
                require(from != null && to != null, t, "Unknown state in " + t.getText());
                Condition guard = t.condition() == null ? null : condition(t.condition(), item.prefix(), Set.of());
                int wait = t.interval() == null ? 0 : tick(interval(t.interval(), item.prefix()), step);
                transitions.add(new Model.Transition(from, to, guard, wait));
            }
            machines.add(new Model.Machine(slots.get(path + machine.startState.getText()), transitions));
        }
        var events = new LinkedHashSet<String>();
        var triggers = new ArrayList<Model.Trigger>();
        for (var item : hierarchy.collect(ComponentContext::trigger)) {
            var t = item.node();
            String prefix = item.prefix();
            var outcomes = new ArrayList<Model.Outcome>();
            if (t.eventName != null) {
                outcomes.add(new Model.Outcome(prefix + t.eventName.getText(), 100, delay(t.deferred(), prefix, step)));
            } else {
                BigDecimal total = BigDecimal.ZERO;
                for (var branch : t.branch()) {
                    total = total.add(new BigDecimal(branch.NUM().getText()));
                    outcomes.add(new Model.Outcome(prefix + branch.identifier().getText(), total.doubleValue(),
                            delay(branch.deferred(), prefix, step)));
                }
                require(total.compareTo(BigDecimal.valueOf(100)) == 0, t, "Probabilities must sum to 100%");
            }
            for (var outcome : outcomes) events.add(outcome.event());
            if (t.interval() != null) {
                int at = tick(interval(t.interval(), prefix), step);
                require(at <= ticks, t, "Event after end");
                triggers.add(new Model.Timer(outcomes, at));
            } else {
                String name = prefix + t.path().getText();
                require(slots.containsKey(name), t, "Unknown name " + name);
                triggers.add(new Model.Crossing(outcomes, slots.get(name), number(t.value()),
                        t.direction.getText().equals("above")));
            }
        }
        var actions = new ArrayList<Model.Update>();
        var schedules = new ArrayList<Model.Schedule>();
        var handlers = hierarchy.collect(ComponentContext::handler);
        // Collect scheduled names before validating listeners, regardless of source order.
        for (var item : handlers) {
            for (var action : item.node().action()) {
                if (action.deferred() != null) events.add(item.prefix() + action.identifier().getText());
            }
        }
        if (graph != null) {
            var s = file.social();
            String first = graph.group() + "0.";
            String destination = s.destination == null ? "level" : s.destination.getText();
            require(slots.containsKey(first + graph.signal()), s, "Unknown spread signal " + graph.signal());
            require(states.contains(first + destination), s, "Spread target must be a state: " + destination);
        }
        var pulses = new ArrayList<Model.Pulse>();
        var driven = new LinkedHashSet<Integer>();
        var delays = new ArrayList<Model.Delay>();
        var incoming = new LinkedHashMap<Integer, List<Expr>>();
        var bindings = new LinkedHashMap<Integer,Integer>();
        for (var item : hierarchy.collect(ComponentContext::connection)) {
            var link = item.node();
            String prefix = item.prefix();
            String source = prefix + link.source.getText();
            String target = prefix + link.target.getText();
            Integer to = slots.get(target);
            boolean event = events.contains(source) && (!slots.containsKey(source) || link.width != null);
            int lag = link.lag == null ? (event ? 1 : 0) : tick(interval(link.lag, prefix), step);
            if (event) {
                require(inputs.contains(target) && link.target.identifier().size() > 1
                        && link.arrow.getText().equals("->") && link.value() == null && link.parameter == null,
                        link, "Events require an unweighted -> to a child input");
                int width = link.width == null ? 1 : tick(interval(link.width, prefix), step);
                require(lag > 0 && width > 0, link, "Event delay and pulse must be positive");
                require(!bindings.containsKey(to), link, "Mixed drivers for " + target);
                driven.add(to);
                pulses.add(new Model.Pulse(source, to, lag, width));
                continue;
            }
            require(slots.containsKey(source), link, "Unknown source " + source);
            require(link.width == null, link, "pulse requires an event source");
            int from = slots.get(source);
            if (lag > 0) {
                int hidden = slots.size() + delays.size();
                delays.add(new Model.Delay(from, hidden, lag));
                from = hidden;
            }
            if (inputs.contains(target)) {
                require(link.target.identifier().size() > 1 && link.arrow.getText().equals("->")
                        && link.value() == null && link.parameter == null,
                        link, "Use an unweighted -> to drive a child input");
                require(driven.add(to) && bindings.put(to, from) == null, link, "Multiple drivers for " + target);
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
                require(slot != null && slot < declarations.size() && !inputs.contains(name) && !states.contains(name) && !times.containsKey(name), link, "Expected parameter or memory for weight " + name);
                weight = initial[slot];
                if (memories.contains(slot) || samples.containsKey(slot)) {
                    require(weight >= 0, link, "Negative initial weight " + name);
                    dynamicWeights.add(slot);
                    var gain = new Expr.Binary("*", new Expr.Constant(sign), new Expr.Slot(slot));
                    terms.add(new Expr.Binary("*", gain, new Expr.Slot(from)));
                    continue;
                }
            }
            require(weight >= 0, link, "Weight must be non-negative");
            terms.add(new Expr.Binary("*", new Expr.Constant(sign * weight), new Expr.Slot(from)));
        }
        // Lower links to derivatives so the simulator uses one shared snapshot.
        require(!states.isEmpty() || !memories.isEmpty() || !pulses.isEmpty() || !machines.isEmpty(), file, "Expected state, memory, machine or event link");
        incoming.forEach((slot, terms) -> {
            Expr base = rates.getOrDefault(slot, new Expr.Constant(0));
            rates.put(slot, new Expr.Sum(base, List.copyOf(terms)));
        });
        require(pending.isEmpty(), file, "Expected equation or incoming link for each state " + pending);
        var changes = new HashMap<Integer, Map<Integer, Double>>();
        for (var change : file.change()) {
            String name = change.path().getText();
            require(inputs.contains(name) && !driven.contains(slots.get(name)), change, "Expected input: " + name);
            int t = tick(change.duration(), step);
            require(t <= ticks, change, "Change after end");
            var row = changes.computeIfAbsent(t, k -> new HashMap<>());
            int slot = slots.get(name);
            double input = number(change.value());
            if (ranges.containsKey(slot)) input = ranges.get(slot).apply(input, name, t);
            require(row.put(slot, input) == null, change, "Duplicate input change");
        }
        for (String name : inputs) {
            int i = slots.get(name);
            if (ranges.containsKey(i) && !driven.contains(i) && !changes.getOrDefault(0, Map.of()).containsKey(i))
                initial[i] = ranges.get(i).apply(0, name, 0);
        }
        for (var item : handlers) {
            var h = item.node();
            String prefix = item.prefix();
            String event = prefix + h.path().getText();
            require(events.contains(event), h, "No trigger for " + event);
            for (var a : h.action()) {
                if (a.deferred() != null) {
                    schedules.add(new Model.Schedule(event, prefix + a.identifier().getText(),
                            delay(a.deferred(), prefix, step)));
                    continue;
                }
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
            double halfLife = seconds(interval(rule.interval(), item.prefix())).doubleValue();
            require(halfLife > 0 && Double.isFinite(halfLife), rule, "Invalid half-life");
            retention.put(slot, Math.pow(0.5, step.doubleValue() / halfLife));
        }
        var checks = new ArrayList<Hypothesis>();
        for (var assertion : file.assertion()) {
            var kind = Hypothesis.Kind.valueOf(assertion.kind.getText().toUpperCase(Locale.ROOT));
            String event = assertion.path() == null ? null : assertion.path().getText();
            require(event == null || events.contains(event), assertion, "Unknown event " + event);
            int window = assertion.interval() == null ? 0 : tick(interval(assertion.interval(), ""), step);
            String comparison = assertion.comparison() == null ? null : assertion.comparison().getText();
            BigDecimal threshold = assertion.NUM() == null ? null : new BigDecimal(assertion.NUM().getText());
            require(threshold == null || threshold.compareTo(BigDecimal.ONE) <= 0, assertion, "Probability must be in [0,1]");
            var predicate = assertion.predicate().condition();
            checks.add(new Hypothesis(kind, assertion.start.getLine(), predicate.getText(),
                    condition(predicate, "", events), event, window, comparison, threshold));
        }
        return new Model(List.copyOf(slots.keySet()), initial, rates, changes, step, ticks,
                List.copyOf(events), triggers, actions, schedules, delays, pulses, resolve(bindings, file), retention, dynamicWeights, ranges,
                new Model.Experiment(seed, repeats, samples), List.copyOf(checks), machines, graph);
    }

    static long integer(Token token, long fallback, long max) {
        if (token == null) return fallback;
        try {
            long value = Long.parseLong(token.getText());
            if (value <= max) return value;
        } catch (NumberFormatException ignored) {
            // Report the source line for both malformed and oversized integers.
        }
        throw new IllegalArgumentException(token.getLine() + ": Expected an integer up to " + max);
    }

    // Apply intermediate input bounds in driver-first order.
    private static Map<Integer,Integer> resolve(Map<Integer,Integer> bindings, FileContext file) {
        var resolved = new LinkedHashMap<Integer,Integer>();
        for (int target : bindings.keySet()) {
            int source = target;
            var chain = new LinkedHashSet<Integer>();
            while (bindings.containsKey(source) && !resolved.containsKey(source)) {
                require(chain.add(source), file, "Cyclic input bindings");
                source = bindings.get(source);
            }
            for (int slot : chain.reversed()) resolved.put(slot, bindings.get(slot));
        }
        return resolved;
    }

    private int delay(DeferredContext ctx, String prefix, BigDecimal step) {
        if (ctx == null) return 0;
        int ticks = tick(interval(ctx.interval(), prefix), step);
        require(ticks > 0, ctx, "Deferred event requires a positive delay");
        return ticks;
    }

    private DurationContext interval(IntervalContext ctx, String prefix) {
        if (ctx.duration() != null) return ctx.duration();
        String name = prefix + ctx.path().getText();
        require(times.containsKey(name), ctx, "Expected time parameter " + name);
        return times.get(name);
    }

    static BigDecimal seconds(DurationContext ctx) {
        var value = new BigDecimal(ctx.NUM().getText());
        return switch (ctx.unit.getText()) {
            case "ms" -> value.movePointLeft(3);
            case "s" -> value;
            case "min" -> value.multiply(BigDecimal.valueOf(60));
            case "h" -> value.multiply(BigDecimal.valueOf(3600));
            case "day" -> value.multiply(BigDecimal.valueOf(86400));
            case "week" -> value.multiply(BigDecimal.valueOf(604800));
            case "year" -> value.multiply(BigDecimal.valueOf(31536000));
            default -> throw new IllegalArgumentException("Unknown time unit");
        };
    }

    private static int tick(DurationContext ctx, BigDecimal step) {
        try {
            return seconds(ctx).divide(step, 0, java.math.RoundingMode.UNNECESSARY).intValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(ctx.start.getLine() + ": Time must be a whole multiple of step within int range");
        }
    }

    private Condition condition(ConditionContext ctx, String prefix, Set<String> events) {
        if (ctx.path() != null) {
            String name = prefix + ctx.path().getText();
            require(events.contains(name), ctx, "Unknown event " + name + " (fired is available in assertions)");
            return new Condition.Fired(name);
        }
        if (ctx.comparison() != null) {
            return new Condition.Comparison(expression(ctx.expr(0), prefix), ctx.comparison().getText(),
                    expression(ctx.expr(1), prefix), ctx.start.getLine());
        }
        var left = condition(ctx.condition(0), prefix, events);
        if (ctx.op == null) return ctx.start.getText().equals("!") ? new Condition.Not(left) : left;
        return new Condition.Logical(left, ctx.op.getText(), condition(ctx.condition(1), prefix, events));
    }

    private Expr expression(ExprContext e, String prefix) {
        if (e.duration() != null) {
            double value = seconds(e.duration()).doubleValue();
            require(Double.isFinite(value), e, "Invalid duration");
            return new Expr.Constant(value);
        }
        if (e.NUM() != null) {
            double x = number(e);
            return new Expr.Constant(x);
        }
        if (e.path() != null) {
            Integer i = slots.get(prefix + e.getText());
            require(i != null, e, "Unknown name " + e.getText());
            return new Expr.Slot(i);
        }
        var a = expression(e.expr(0), prefix);
        if (e.op == null) {
            if (e.start.getText().equals("-")) return new Expr.Negate(a);
            return a;
        }
        var b = expression(e.expr(1), prefix);
        return new Expr.Binary(e.op.getText(), a, b);
    }
}
