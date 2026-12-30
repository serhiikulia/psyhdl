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
}
