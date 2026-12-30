package psy;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.util.*;

record Model(List<String> names, double[] initial, Map<Integer, Expr> rates,
             Map<Integer, Map<Integer, Double>> changes, BigDecimal step, int ticks) {
    interface Expr { double eval(double[] values); }

    void simulate(PrintStream out) {
        double[] current = initial.clone();
        double[] next = new double[current.length];
        out.println("time_s," + String.join(",", names));
        for (int tick = 0; tick <= ticks; tick++) {
            for (var change : changes.getOrDefault(tick, Map.of()).entrySet())
                current[change.getKey()] = change.getValue();

            out.print(step.multiply(BigDecimal.valueOf(tick)).toPlainString());
            for (double x : current) out.print("," + x);
            out.println();
            if (tick == ticks) break;

            // All derivatives read the same snapshot.
            System.arraycopy(current, 0, next, 0, current.length);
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
