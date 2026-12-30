package psy;

import java.util.Set;

sealed interface Condition {
    boolean test(double[] values, Set<String> fired);

    record Fired(String event) implements Condition {
        public boolean test(double[] values, Set<String> fired) { return fired.contains(event); }
    }

    record Comparison(Expr left, String op, Expr right, int line) implements Condition {
        public boolean test(double[] values, Set<String> fired) {
            double a = left.eval(values), b = right.eval(values);
            if (!Double.isFinite(a) || !Double.isFinite(b))
                throw new IllegalArgumentException(line + ": Non-finite condition operand");
            return Hypothesis.compare(a == b ? 0 : Double.compare(a, b), op);
        }
    }

    record Not(Condition operand) implements Condition {
        public boolean test(double[] values, Set<String> fired) { return !operand.test(values, fired); }
    }

    record Logical(Condition left, String op, Condition right) implements Condition {
        public boolean test(double[] values, Set<String> fired) {
            return op.equals("&&") ? left.test(values, fired) && right.test(values, fired)
                                   : left.test(values, fired) || right.test(values, fired);
        }
    }
}
