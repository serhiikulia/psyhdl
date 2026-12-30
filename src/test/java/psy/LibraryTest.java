package psy;

import java.io.*;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class LibraryTest {
    private static final String SOURCE = """
        import psy.emotions.Fear;
        agent Pair { Fear a; Fear b; }
        experiment Test { at 0s a.threat = 1; run 2s step 100ms; }
        """;

    @Test void independentInstancesAndScopedAlerts() {
        var model = Compiler.compile(CharStreams.fromString(SOURCE));
        var bytes = new ByteArrayOutputStream();
        model.simulate(new PrintStream(bytes));
        var rows = bytes.toString().lines().toList();
        assertTrue(rows.getFirst().endsWith("event.a.alert,event.b.alert"));
        assertEquals(1, rows.stream().filter(row -> row.endsWith(",1,0")).count());
        var last = rows.getLast().split(",");
        assertTrue(Double.parseDouble(last[model.names().indexOf("a.level")+1]) > 0.5);
        assertEquals(0.0, Double.parseDouble(last[model.names().indexOf("b.level")+1]));
    }

    @Test void importsStaySeparateFromEditableModules() {
        var graph = Studio.graph(SOURCE);
        assertTrue(graph.startsWith("import\tpsy.emotions.Fear\nmodule\tPair"));
        assertFalse(graph.contains("module\tFear"));
    }

    @ParameterizedTest
    @ValueSource(strings={"import psy.emotions.Fear;", "import psy.emotions.Unknown;",
        "module Fear { memory x = 0; }", ""})
    void invalidImports(String extra) {
        String source = extra.isEmpty() ? SOURCE.substring(SOURCE.indexOf("agent"))
                : SOURCE.replace("agent Pair",extra+"\nagent Pair");
        assertThrows(IllegalArgumentException.class, () -> Compiler.compile(CharStreams.fromString(source)));
    }
}
