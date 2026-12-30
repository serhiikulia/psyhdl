package psy;

import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.*;
import static org.junit.jupiter.api.Assertions.*;

class SimulationTest {
    private static final String SOURCE = """
        module Pair {
            input signal u;
            state x = 1;
            state y = 0;
            continuous {
                d(x)/dt = -x + u * 2;
                d(y)/dt = x;
            }
        }
        experiment Test {
            at 500ms u = 2;
            run 1s step 0.5s;
        }
        """;

    private String run(String source) {
        var out = new ByteArrayOutputStream();
        Compiler.compile(CharStreams.fromString(source)).simulate(new PrintStream(out));
        return out.toString().replace("\r", "");
    }

    @Test void simultaneousUpdateAndInputTiming() {
        String csv = run(SOURCE);
        assertEquals("""
            time_s,u,x,y
            0.0,0.0,1.0,0.0
            0.5,2.0,0.5,0.5
            1.0,2.0,2.25,0.75
            """, csv);
        assertEquals(csv, run(SOURCE.replace("d(x)/dt = -x + u * 2;", "")
            .replace("d(y)/dt = x;", "d(y)/dt = x; d(x)/dt = -x + u * 2;")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "x @", "x / 0", "x; d(x)/dt = 1"})
    void invalidExpressionOrEquation(String rhs) {
        assertThrows(IllegalArgumentException.class, () -> run(SOURCE.replace("-x + u * 2", rhs)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"at 501ms u", "at 2s u", "at 0s x", "at 0s u = 1; at 0s u"})
    void invalidChange(String change) {
        assertThrows(IllegalArgumentException.class, () -> run(SOURCE.replace("at 500ms u", change)));
    }

    private String events(String rules) {
        return run(SOURCE.replace("}\nexperiment", rules + "\n}\nexperiment"));
    }

    @Test void crossingsAndSimultaneousUpdates() {
        assertEquals("""
            time_s,u,x,y,event.start,event.low,event.high
            0.0,0.0,1.0,0.0,1,0,0
            0.5,2.0,1.5,1.0,0,1,1
            1.0,2.0,2.75,1.75,0,0,0
            """, events("""
                after 0ms { emit start; }
                when x crosses below 1 { emit low; }
                when u crosses above 0 { emit high; }
                after 500ms { emit high; }
                on high { x += 1; }
                on low { y += x; }
                """));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "on missing { x += 1; }",
        "after 1s { emit end; } on end { u += 1; }",
        "after 501ms { emit end; }",
        "when missing crosses above 1 { emit end; }"
    })
    void invalidEvents(String rules) {
        assertThrows(IllegalArgumentException.class, () -> events(rules));
    }

    private String linked(String body) {
        return run("""
            module Test {
                input signal u;
                parameter gain = 2;
                state x = 1;
                state y = 0;
                %s
            }
            experiment Pulse { at 0s u = 1; run 1s step 500ms; }
            """.formatted(body));
    }

    @Test void feedbackMatchesEquations() {
        assertEquals(linked("continuous { d(x)/dt = u * gain - y; d(y)/dt = x; }"),
                linked("u -> x weight gain; y -| x weight 1; x -> y weight 1;"));
    }

    @Test void linksAddToExplicitDerivative() {
        assertEquals(linked("continuous { d(x)/dt = -x + u; d(y)/dt = x; }"),
                linked("continuous { d(x)/dt = -x; } u -> x weight 1; x -> y weight 1;"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"u -> x weight -1;", "z -> x weight 1;", "x -> u weight 1;",
            "x -> gain weight 1;", "x -> y weight x;", "x -> y weight missing;"})
    void invalidLink(String link) {
        assertThrows(IllegalArgumentException.class,
                () -> linked("x -> y weight 1; x -| x weight 1; " + link));
    }
}
