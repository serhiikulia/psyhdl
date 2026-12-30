package psy;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.util.*;

record Model(List<String> names, double[] initial, Map<Integer, Expr> rates,
             Map<Integer, Map<Integer, Double>> changes, BigDecimal step, int ticks,
             List<String> events, List<Trigger> triggers, List<Update> actions,
             Map<Integer,Integer> bindings, Map<Integer,Double> retention,
             Set<Integer> dynamicWeights, Experiment experiment) {
    record Experiment(long seed, int repeats, Map<Integer,Normal> samples) {}
    record Normal(double mean, double sigma) {}
    record Outcome(String event, double upperPercent) {}

    sealed interface Trigger {
        List<Outcome> outcomes();

        default String select(SplittableRandom random) {
            if (outcomes().size() == 1) return outcomes().getFirst().event();
            double draw = random.nextDouble(100);
            for (var outcome : outcomes())
                if (draw < outcome.upperPercent()) return outcome.event();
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

    interface Expr { double eval(double[] values); }

    private void propagate(double[] values) {
        bindings.forEach((target, source) -> values[target] = values[source]);
    }

    void simulate(PrintStream out) {
        if (experiment.repeats() > 1) out.print("run_id,");
        out.print("time_s," + String.join(",", names));
        for (String event : events) out.print(",event." + event);
        out.println();
        var series = new SplittableRandom(experiment.seed());
        for (int i = 0; i < experiment.repeats(); i++)
            simulateRun(out, i + 1, series.split());
    }

    private void simulateRun(PrintStream out, int run, SplittableRandom random) {
        double[] current = initial.clone();
        for (var entry : experiment.samples().entrySet()) {
            int slot = entry.getKey();
            var dist = entry.getValue();
            double sample = dist.mean() + dist.sigma() * random.nextGaussian();
            if (!Double.isFinite(sample) || (dynamicWeights.contains(slot) && sample < 0))
                throw new IllegalArgumentException("Invalid sample for " + names.get(slot) + " in run " + run);
            current[slot] = sample;
        }
        double[] next = current.clone();
        var fired = new HashSet<String>();
        for (int tick = 0; tick <= ticks; tick++) {
            for (var change : changes.getOrDefault(tick, Map.of()).entrySet())
                current[change.getKey()] = change.getValue();

            propagate(current);

            // After the buffer swap, next still holds the previous tick.
            fired.clear();
            for (Trigger trigger : triggers)
                if (trigger.fires(tick, next, current)) fired.add(trigger.select(random));
            if (!fired.isEmpty()) {
                double[] snapshot = current.clone();
                for (Update action : actions) {
                    if (!fired.contains(action.event())) continue;
                    int i = action.slot();
                    current[i] += action.delta().eval(snapshot);
                    if (!Double.isFinite(current[i]))
                        throw new IllegalArgumentException("Non-finite " + names.get(i) + " at tick " + tick);
                }
                for (int i : dynamicWeights)
                    if (current[i] < 0)
                        throw new IllegalArgumentException("Negative weight " + names.get(i) + " at tick " + tick);
                propagate(current);
            }

            if (experiment.repeats() > 1) out.print(run + ",");
            out.print(step.multiply(BigDecimal.valueOf(tick)).toPlainString());
            for (double x : current) out.print("," + x);
            for (String event : events) out.print(fired.contains(event) ? ",1" : ",0");
            out.println();
            if (tick == ticks) break;

            // All derivatives read the same snapshot.
            System.arraycopy(current, 0, next, 0, current.length);
            for (var memory : retention.entrySet())
                next[memory.getKey()] *= memory.getValue();
            for (var rate : rates.entrySet()) {
                int i = rate.getKey();
                next[i] += step.doubleValue() * rate.getValue().eval(current);
                if (!Double.isFinite(next[i]))
                    throw new IllegalArgumentException("Non-finite " + names.get(i) + " at tick " + (tick+1));
            }
            double[] tmp = current;
            current = next;
            next = tmp;
        }
    }
}
