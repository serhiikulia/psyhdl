package psy;

import java.io.*;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class MemoryTest {
    private static Model compile(String body) {
        return Compiler.compile(CharStreams.fromString("module Root { " + body
                + " } experiment Test { run 2s step 1s; }"));
    }

    private static String csv(Model model) {
        var out = new ByteArrayOutputStream();
        model.simulate(new PrintStream(out));
        return out.toString().replace("\r", "");
    }

    @Test void learningAffectsBothSignsAndResetsOnRerun() {
        var model = compile("""
            parameter pulse = 1;
            memory gain = 1;
            state x = 0;
            state y = 0;
            pulse -> x weight gain;
            pulse -| y weight gain;
            after 1s { emit learn; }
            on learn { gain += 2; }
            """);
        assertEquals("""
            time_s,pulse,gain,x,y,event.learn
            0,1.0,1.0,0.0,0.0,0
            1,1.0,3.0,1.0,-1.0,1
            2,1.0,3.0,4.0,-4.0,0
            """, csv(model));
        assertEquals(csv(model), csv(model));
    }

    @Test void halfLifeIndependentOfGrid() {
        var model = compile("memory m = 8; decay m half_life 1500ms;");
        double result = Double.parseDouble(csv(model).lines().toList().getLast().split(",")[1]);
        assertEquals(8 * Math.pow(0.5, 2.0 / 1.5), result, 1e-12);
    }

    @Test void independentMemories() {
        var model = Compiler.compile(CharStreams.fromString("""
            module Cell { memory m = 2; decay m half_life 1s; }
            module Pair {
                Cell a; Cell b;
                after 0s { emit learn; }
                on learn { a.m += 2; }
            }
            experiment Test { run 1s step 1s; }
            """));
        assertTrue(csv(model).endsWith("1,2.0,1.0,0\n"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"decay m half_life 0s;", "decay x half_life 1s;",
        "decay m half_life 1s; decay m half_life 2s;", "x -> m;", "decay missing half_life 1s;"})
    void rejectsInvalidRules(String rule) {
        assertThrows(IllegalArgumentException.class,
            () -> compile("memory m = 1; state x = 0; x -> x; " + rule));
    }

    @Test void rejectsNegativeWeight() {
        assertThrows(IllegalArgumentException.class,
            () -> compile("memory m = -1; state x = 0; x -> x weight m;"));
        var model = compile("""
            memory m = 1; state x = 0; x -> x weight m;
            after 2s { emit end; }
            on end { m += -2; }
            """);
        assertTrue(assertThrows(IllegalArgumentException.class,
            () -> csv(model)).getMessage().contains("Negative weight m"));
    }
}
