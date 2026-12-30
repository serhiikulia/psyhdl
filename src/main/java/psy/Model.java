package psy;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.util.*;

record Model(List<String> names, double[] initial, Map<Integer, Expr> rates,
             Map<Integer, Map<Integer, Double>> changes, BigDecimal step, int ticks,
             List<String> events, List<Trigger> triggers, List<Update> actions,
             Map<Integer,Integer> bindings, Map<Integer,Double> retention,
             Set<Integer> dynamicWeights) {
    sealed interface Trigger {
        String event();
        boolean fires(int tick, double[] before, double[] now);
    }

    record Timer(String event, int at) implements Trigger {
        public boolean fires(int tick, double[] before, double[] now) {
            return tick == at;
        }
    }

    record Crossing(String event, int slot, double threshold, boolean above) implements Trigger {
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
        double[] current = initial.clone();
        double[] next = new double[current.length];
        var fired = new HashSet<String>();
        out.print("time_s," + String.join(",", names));
        for (String event : events) out.print(",event." + event);
        out.println();
        for (int tick = 0; tick <= ticks; tick++) {
            for (var change : changes.getOrDefault(tick, Map.of()).entrySet())
                current[change.getKey()] = change.getValue();

            propagate(current);

            // After the buffer swap, next still holds the previous tick.
            fired.clear();
            for (Trigger trigger : triggers)
                if (trigger.fires(tick, next, current)) fired.add(trigger.event());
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
