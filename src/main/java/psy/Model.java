package psy;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.util.*;

record Model(List<String> names, double[] initial, Map<Integer, Expr> rates,
             Map<Integer, Map<Integer, Double>> changes, BigDecimal step, int ticks,
             List<String> events, List<Trigger> triggers, List<Update> actions,
             List<Schedule> schedules, List<Delay> delays, List<Pulse> pulses, Map<Integer,Integer> bindings, Map<Integer,Double> retention,
             Set<Integer> dynamicWeights, Map<Integer,Types.Range> ranges, Experiment experiment, List<Hypothesis> checks,
             List<Machine> machines, SocialGraph graph) {
    record Transition(int from, int to, Condition guard, int delay) {}
    record Machine(int initialSlot, List<Transition> transitions) {
        int select(int active, int elapsed, double[] values) {
            for (var t : transitions) {
                if (active != t.from()) continue;
                if (t.guard() == null ? elapsed >= t.delay() : t.guard().test(values, Set.of()))
                    return t.to();
            }
            return -1;
        }
    }

    record Experiment(long seed, int repeats, Map<Integer,Normal> samples) {}
    record Normal(double mean, double sigma) {}
    record Outcome(String event, double upperPercent, int lag) {}
    record Schedule(String cause, String event, int lag) {}
    record Pulse(String event, int target, int lag, int width) {}
    record Delay(int source, int hidden, int lag) {}

    sealed interface Trigger {
        List<Outcome> outcomes();

        default Outcome select(RunRandom random) {
            if (outcomes().size() == 1) return outcomes().getFirst();
            double draw = random.unit() * 100;
            for (var outcome : outcomes())
                if (draw < outcome.upperPercent()) return outcome;
            throw new IllegalStateException("Incomplete probability distribution");
        }

        boolean fires(int tick, double[] before, double[] now);
    }

    record Timer(List<Outcome> outcomes, int at) implements Trigger {
        public boolean fires(int tick, double[] before, double[] now) {
            return tick == at;
        }
    }

    record Crossing(List<Outcome> outcomes, int slot, double threshold, boolean above) implements Trigger {
        public boolean fires(int tick, double[] before, double[] now) {
            return above ? before[slot] <= threshold && now[slot] > threshold
                         : before[slot] >= threshold && now[slot] < threshold;
        }
    }

    record Update(String event, int slot, Expr delta) {}


    private double bounded(int i, double value, int tick) {
        var range = ranges.get(i);
        return range == null ? value : range.apply(value, names.get(i), tick);
    }

    private void propagate(double[] values, int tick) {
        bindings.forEach((target, source) -> values[target] = bounded(target, values[source], tick));
    }

    void simulate(PrintStream out) {
        if (experiment.repeats() > 1) out.print("run_id,");
        out.print("time_s," + String.join(",", names));
        for (String event : events) out.print(",event." + event);
        out.println();
        observe((run, tick, current, fired) -> {
            if (experiment.repeats() > 1) out.print(run + ",");
            out.print(step.multiply(BigDecimal.valueOf(tick)).toPlainString());
            for (int i = 0; i < names.size(); i++) out.print("," + current[i]);
            for (String event : events) out.print(fired.contains(event) ? ",1" : ",0");
            out.println();
        });
    }

    @FunctionalInterface
    interface Observer {
        void accept(int run, int tick, double[] values, Set<String> fired);
    }

    void observe(Observer observer) {
        var series = new RunRandom(experiment.seed());
        for (int i = 0; i < experiment.repeats(); i++)
            simulateRun(observer, i + 1, new RunRandom(series.nextLong()));
    }

    private void simulateRun(Observer observer, int run, RunRandom random) {
        double[] current = Arrays.copyOf(initial, initial.length + delays.size());
        // All arrivals on one input share an exclusive end time (logical OR).
        var arrivals = new HashMap<Integer,List<Pulse>>();
        var activeUntil = new LinkedHashMap<Integer,Long>();
        for (var pulse : pulses) activeUntil.put(pulse.target(), 0L);
        var pending = new HashMap<Integer,Set<String>>();
        double[][] history = new double[delays.size()][];
        for (int i = 0; i < delays.size(); i++) {
            int lag = delays.get(i).lag();
            if (lag <= ticks) history[i] = new double[lag];
        }
        for (var entry : experiment.samples().entrySet()) {
            int slot = entry.getKey();
            var dist = entry.getValue();
            double sample = dist.mean() + dist.sigma() * random.nextGaussian();
            sample = bounded(slot, sample, 0);
            if (!Double.isFinite(sample) || (dynamicWeights.contains(slot) && sample < 0))
                throw new IllegalArgumentException("Invalid sample for " + names.get(slot) + " in run " + run);
            current[slot] = sample;
        }
        double[] next = current.clone();
        int[] active = machines.stream().mapToInt(Machine::initialSlot).toArray();
        int[] entered = new int[active.length], targets = new int[active.length];
        var fired = new HashSet<String>();
        for (int tick = 0; tick <= ticks; tick++) {
            for (var change : changes.getOrDefault(tick, Map.of()).entrySet())
                current[change.getKey()] = change.getValue();

            for (int i = 0; i < delays.size(); i++) {
                var delay = delays.get(i);
                if (tick >= delay.lag()) current[delay.hidden()] = history[i][tick % delay.lag()];
            }
            var arriving = arrivals.remove(tick);
            if (arriving != null)
                for (var pulse : arriving)
                    activeUntil.merge(pulse.target(), (long) tick + pulse.width(), Math::max);
            for (var input : activeUntil.entrySet()) {
                int slot = input.getKey();
                current[slot] = bounded(slot, tick < input.getValue() ? 1 : 0, tick);
            }
            propagate(current, tick);

            if (!machines.isEmpty()) {
                // Decide from one shared snapshot, then commit all transitions.
                for (int i = 0; i < active.length; i++)
                    targets[i] = machines.get(i).select(active[i], tick - entered[i], current);
                for (int i = 0; i < active.length; i++) {
                    if (targets[i] < 0) continue;
                    current[active[i]] = 0;
                    active[i] = targets[i];
                    current[active[i]] = 1;
                    entered[i] = tick;
                }
                propagate(current, tick);
            }

            // After the buffer swap, next still holds the previous tick.
            fired.clear();
            var due = pending.remove(tick);
            if (due != null) fired.addAll(due);
            for (Trigger trigger : triggers) {
                if (!trigger.fires(tick, next, current)) continue;
                var selected = trigger.select(random);
                if (selected.lag() == 0) fired.add(selected.event());
                else if (selected.lag() <= ticks - tick)
                    pending.computeIfAbsent(tick + selected.lag(), k -> new HashSet<>()).add(selected.event());
            }
            for (var pulse : pulses) {
                if (fired.contains(pulse.event()) && pulse.lag() <= ticks - tick)
                    arrivals.computeIfAbsent(tick + pulse.lag(), k -> new ArrayList<>()).add(pulse);
            }
            for (var schedule : schedules) {
                if (fired.contains(schedule.cause()) && schedule.lag() <= ticks - tick)
                    pending.computeIfAbsent(tick + schedule.lag(), k -> new HashSet<>()).add(schedule.event());
            }
            if (!fired.isEmpty()) {
                double[] snapshot = current.clone();
                for (Update action : actions) {
                    if (!fired.contains(action.event())) continue;
                    int i = action.slot();
                    current[i] += action.delta().eval(snapshot);
                    if (!Double.isFinite(current[i]))
                        throw new IllegalArgumentException("Non-finite " + names.get(i) + " at tick " + tick);
                }
                for (var action : actions) {
                    int i = action.slot();
                    if (fired.contains(action.event())) current[i] = bounded(i, current[i], tick);
                }
                for (int i : dynamicWeights)
                    if (current[i] < 0)
                        throw new IllegalArgumentException("Negative weight " + names.get(i) + " at tick " + tick);
                propagate(current, tick);
            }

            observer.accept(run, tick, current, fired);
            if (tick == ticks) break;

            // Store the final sample after handlers and bounds, before integration.
            for (int i = 0; i < delays.size(); i++) {
                var delay = delays.get(i);
                if (delay.lag() <= ticks - tick) history[i][tick % delay.lag()] = current[delay.source()];
            }
            // All derivatives read the same snapshot.
            System.arraycopy(current, 0, next, 0, current.length);
            for (var memory : retention.entrySet()) {
                int i = memory.getKey();
                next[i] = bounded(i, current[i] * memory.getValue(), tick+1);
            }
            for (var rate : rates.entrySet()) {
                int i = rate.getKey();
                next[i] += step.doubleValue() * rate.getValue().eval(current);
                next[i] = bounded(i, next[i], tick+1);
                if (!Double.isFinite(next[i]))
                    throw new IllegalArgumentException("Non-finite " + names.get(i) + " at tick " + (tick+1));
            }
            double[] tmp = current;
            current = next;
            next = tmp;
        }
    }
}
