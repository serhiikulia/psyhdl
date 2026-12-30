package psy;

import java.math.BigDecimal;
import java.util.*;

record Hypothesis(Kind kind, int line, String text, Condition condition, String event,
                  int window, String operator, BigDecimal threshold) {
    enum Kind { ALWAYS, EVENTUALLY, ON, PROBABILITY }

    @FunctionalInterface
    interface Condition {
        boolean test(double[] values, Set<String> fired);
    }

    static boolean compare(int order, String op) {
        return switch (op) {
            case "<" -> order < 0;
            case ">" -> order > 0;
            case "<=" -> order <= 0;
            case ">=" -> order >= 0;
            case "==" -> order == 0;
            case "!=" -> order != 0;
            default -> throw new AssertionError(op);
        };
    }

    record Report(int exitCode, String text) {}

    static Report test(Model model) {
        if (model.checks().isEmpty()) return new Report(3, "INCONCLUSIVE: no assertions\n");
        var monitors = model.checks().stream().map(h -> h.new Monitor(model)).toList();
        model.observe((run, tick, values, fired) -> {
            for (var monitor : monitors) monitor.observe(run, tick, values, fired);
        });
        int failed = 0, incomplete = 0;
        var output = new StringBuilder();
        for (var monitor : monitors) {
            output.append(monitor.result()).append('\n');
            if (monitor.failure != null) failed++;
            else if (monitor.incomplete != null) incomplete++;
        }
        output.append("PASS ").append(monitors.size()-failed-incomplete)
            .append(" | FAIL ").append(failed).append(" | INCONCLUSIVE ").append(incomplete)
            .append(" | runs ").append(model.experiment().repeats()).append('\n');
        return new Report(failed > 0 ? 1 : incomplete > 0 ? 3 : 0, output.toString());
    }

    private final class Monitor {
        private final Model model;
        private int pending = -1;
        private long occurrences;
        private int successes;
        private String failure, incomplete;

        Monitor(Model model) { this.model = model; }

        private String time(int tick) {
            return model.step().multiply(BigDecimal.valueOf(tick)).stripTrailingZeros().toPlainString() + "s";
        }

        void observe(int run, int tick, double[] values, Set<String> fired) {
            if (failure != null) return;
            switch (kind) {
                case PROBABILITY -> {
                    if (tick == model.ticks() && condition.test(values, fired)) successes++;
                }
                case ALWAYS -> {
                    if (!condition.test(values, fired)) failure = "run " + run + " at " + time(tick);
                }
                case EVENTUALLY, ON -> {
                    if (tick == 0) pending = -1;
                    if (event == null ? tick == 0 : fired.contains(event)) {
                        occurrences++;
                        if (pending < 0) pending = tick;
                    }
                    if (pending < 0) return;
                    // All open windows include this sample. Only the earliest deadline can fail first.
                    if (condition.test(values, fired)) pending = -1;
                    else if (tick - pending == window)
                        failure = "run " + run + " from " + time(pending) + " to " + time(tick);
                    else if (tick == model.ticks() && incomplete == null)
                        incomplete = "run " + run + " ended at " + time(tick) + ", window opened at " + time(pending);
                }
            }
        }

        String result() {
            String label = "line " + line + " " + kind + (event == null ? "" : " " + event)
                    + (kind == Kind.EVENTUALLY || kind == Kind.ON ? " within " + time(window) : "") + " " + text;
            if (kind == Kind.PROBABILITY) {
                int total = model.experiment().repeats();
                int order = BigDecimal.valueOf(successes).compareTo(threshold.multiply(BigDecimal.valueOf(total)));
                label += " (" + successes + "/" + total + " " + operator + " " + threshold + ")";
                if (!compare(order, operator)) failure = "threshold missed";
            }
            if (kind == Kind.ON && occurrences == 0) incomplete = "event never fired";
            if (failure != null) return "FAIL " + label + " — " + failure;
            if (incomplete != null) return "INCONCLUSIVE " + label + " — " + incomplete;
            return "PASS " + label;
        }
    }
}
