package psy;

import java.io.*;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class StochasticTest {
    private static final String STUDY = """
        module Cell {
            parameter gain = normal(3, 0.1);
            parameter one = 1;
            state x = 0;
            one -> x weight gain;
            after 1s { choose { 33.3%: emit left; 66.7%: emit right; } }
        }
        experiment Test { seed 42; repeat 50; run 1s step 1s; }
        """;

    private Model compile(String source) {
        return Compiler.compile(CharStreams.fromString(source));
    }

    private String csv(Model model) {
        var out = new ByteArrayOutputStream();
        model.simulate(new PrintStream(out));
        return out.toString().replace("\r", "");
    }

    @Test void reproducibleSeriesAndIndependentSamples() {
        var model = compile(STUDY);
        String result = csv(model);
        assertEquals(result, csv(model));
        assertNotEquals(result, csv(compile(STUDY.replace("seed 42", "seed 43"))));
        var lines = result.lines().toList();
        assertEquals(101, lines.size());
        assertEquals("run_id,time_s,gain,one,x,event.left,event.right", lines.getFirst());
        assertNotEquals(lines.get(1).split(",")[2], lines.get(3).split(",")[2]);
        for (int i = 1; i <= 50; i++) {
            var first = lines.get(2*i-1).split(",");
            var last = lines.get(2*i).split(",");
            assertEquals(String.valueOf(i), last[0]);
            assertEquals("0.0", first[4]);
            assertEquals(first[2], last[2]);
            assertEquals(first[2], last[4]);
            assertEquals(1, Integer.parseInt(last[5]) + Integer.parseInt(last[6]));
        }
    }

    @Test void certainChoiceAndConstantParameter() {
        var model = compile(STUDY.replace("33.3%", "0%").replace("66.7%", "100%")
                .replace("3, 0.1", "3, 0").replace("repeat 50;", "repeat 1;"));
        assertTrue(csv(model).endsWith("1,3.0,1.0,3.0,0,1\n"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"repeat 0;", "repeat 1.5;", "repeat 2147483648;", "seed 1.5;"})
    void invalidExperiment(String options) {
        assertThrows(IllegalArgumentException.class, () -> compile(STUDY.replace("seed 42; repeat 50;", options)));
    }

    @Test void invalidDistributions() {
        assertThrows(IllegalArgumentException.class, () -> compile(STUDY.replace("33.3%", "33%")));
        assertThrows(IllegalArgumentException.class, () -> compile(STUDY.replace("0.1", "-1")));
        assertThrows(IllegalArgumentException.class, () -> csv(compile(STUDY.replace("3, 0.1", "-1, 0"))));
    }
}
