package psy;

import java.util.List;

sealed interface Expr {
    double eval(double[] values);

    record Constant(double value) implements Expr {
        public double eval(double[] values) { return value; }
    }

    record Slot(int index) implements Expr {
        public double eval(double[] values) { return values[index]; }
    }

    record Negate(Expr operand) implements Expr {
        public double eval(double[] values) { return -operand.eval(values); }
    }

    record Binary(String op, Expr left, Expr right) implements Expr {
        public double eval(double[] values) {
            double a = left.eval(values), b = right.eval(values);
            return switch (op) {
                case "+" -> a + b;
                case "-" -> a - b;
                case "*" -> a * b;
                case "/" -> a / b;
                default -> throw new AssertionError(op);
            };
        }
    }

    record Sum(Expr base, List<Expr> terms) implements Expr {
        public double eval(double[] values) {
            double result = base.eval(values);
            for (Expr term : terms) result += term.eval(values);
            return result;
        }
    }
}
