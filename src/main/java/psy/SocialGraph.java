package psy;

import java.util.*;
import org.antlr.v4.runtime.CharStreams;
import static psy.Compiler.require;

/** Lower a seeded, undirected network to ordinary instances and weighted links. */
record SocialGraph(String group, String signal, int size, List<Edge> edges) {
    record Edge(int a, int b) {}

    static SocialGraph expand(PsyParser.FileContext file, long seed) {
        var s = file.social();
        if (s == null) return null;
        String group = s.group.getText();
        require(group.equals(s.target.getText()), s, "Unknown population " + s.target.getText());
        require(file.root == null || file.root.getText().equals(s.name.getText()), s,
                "Select network " + s.name.getText() + " as experiment root");
        int size = (int) Compiler.integer(s.size, 0, 256);
        require(size > 0, s, "Population must contain at least one member");
        double chance = Double.parseDouble(s.chance.getText());
        require(chance <= 1, s, "Probability must be in [0,1]");
        var factors = new HashMap<String,Double>();
        for (var setting : s.setting()) {
            String key = setting.identifier().getText();
            require(Set.of("trust", "influence", "affinity").contains(key) && setting.value() != null,
                    setting, "Expected numeric trust, influence or affinity");
            double v = Compiler.number(setting.value());
            require(v >= 0 && v <= 1, setting, "Relationship values must be in [0,1]");
            require(factors.put(key, v) == null, setting, "Duplicate " + key);
        }
        double gain = factors.getOrDefault("trust", 1.0) * factors.getOrDefault("influence", 1.0)
                    * factors.getOrDefault("affinity", 1.0);
        if (s.period != null) {
            double period = Compiler.seconds(s.period).doubleValue();
            require(period > 0 && Double.isFinite(period) && Double.isFinite(gain / period),
                    s.period, "Expected a positive finite spread period");
            gain /= period;
        }
        String source = s.source == null ? "level" : s.source.getText();
        String target = s.destination == null ? "level" : s.destination.getText();
        var random = new Random(seed);
        var edges = new ArrayList<Edge>();
        int[] degree = new int[size];
        for (int a = 0; a < size; a++) for (int b = a + 1; b < size; b++) {
            if (random.nextDouble() >= chance) continue;
            edges.add(new Edge(a, b));
            degree[a]++;
            degree[b]++;
        }
        var body = new StringBuilder("environment " + s.name.getText() + " {\n");
        for (var input : s.shared) body.append("input signal ").append(input.getText()).append(";\n");
        for (int i = 0; i < size; i++)
            body.append(s.member.getText()).append(" ").append(group).append(i).append(";\n");
        for (var input : s.shared) for (int i = 0; i < size; i++)
            body.append(input.getText()).append(" -> ").append(group).append(i).append(".")
                .append(input.getText()).append(";\n");
        for (var edge : edges) {
            for (int to : new int[]{edge.a, edge.b}) {
                int from = to == edge.a ? edge.b : edge.a;
                String weight = java.math.BigDecimal.valueOf(gain / degree[to]).toPlainString();
                body.append(group).append(from).append(".").append(source).append(" -> ")
                    .append(group).append(to).append(".").append(target).append(" weight ")
                    .append(weight).append(";\n");
            }
        }
        var component = Compiler.parser(CharStreams.fromString(body.append("}").toString())).library().component();
        file.addChild(component);
        return new SocialGraph(group, source, size, List.copyOf(edges));
    }

    // Only grammar identifiers and integer indices enter the viewer.
    String json() {
        var links = new StringJoiner(",", "[", "]");
        for (var edge : edges) links.add("[" + edge.a + "," + edge.b + "]");
        return "{\"group\":\"" + group + "\",\"signal\":\"" + signal
             + "\",\"size\":" + size + ",\"edges\":" + links + "}";
    }
}
