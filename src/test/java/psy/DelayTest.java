package psy;

import java.io.*;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class DelayTest {
    private String simulate(String source) {
        var model = Compiler.compile(CharStreams.fromString(source));
        var out = new ByteArrayOutputStream();
        model.simulate(new PrintStream(out));
        return out.toString().replace("\r", "");
    }

    @Test void overlappingEventsAndCoalescing() {
        String csv = simulate("""
            module Clock {
                memory count = 0;
                after 0s { emit pulse after 2s; }
                after 1s { emit pulse after 1s; }
                after 1s { emit pulse after 2s; }
                on pulse { count += 1; emit echo after 1s; }
            }
            experiment Test { run 4s step 1s; }
            """);
        assertEquals("""
            time_s,count,event.pulse,event.echo
            0,0.0,0,0
            1,0.0,0,0
            2,1.0,1,0
            3,2.0,1,1
            4,2.0,0,1
            """, csv);
    }

    @Test void delayedInputAndDerivativeUsePostEventSample() {
        String csv = simulate("""
            module Cell { input signal u; state x = 0; u -> x delay 1s; }
            module Root {
                memory source = 0;
                Cell cell;
                source -> cell.u delay 1s;
                after 0s { emit start; }
                on start { source += 2; }
            }
            experiment Test { run 3s step 1s; }
            """);
        assertEquals("""
            time_s,source,cell.u,cell.x,event.start
            0,2.0,0.0,0.0,1
            1,2.0,2.0,0.0,0
            2,2.0,2.0,0.0,0
            3,2.0,2.0,2.0,0
            """, csv);
    }

    @Test void repeatedRunsAndPositiveFeedback() {
        String csv = simulate("""
            module M {
                memory count = 0;
                after 0s { choose { 100%: emit pulse after 1s; 0%: emit other; } }
                on pulse { emit pulse after 1s; count += 1; }
            }
            experiment Test { repeat 2; run 2s step 1s; }
            """);
        assertTrue(csv.endsWith("2,0,0.0,0,0\n2,1,1.0,1,0\n2,2,2.0,1,0\n"));
    }

    @Test void delayPastHorizonNeverArrives() {
        assertTrue(simulate("""
            module M {
                state x = 1;
                x -> x delay 20s;
                after 0s { emit ignored after 5s; }
            }
            experiment Test { run 1s step 1s; }
            """).endsWith("1,1.0,0\n"));
    }

    @ParameterizedTest
    @ValueSource(strings={"x -> x delay 50ms;", "after 0s { emit ping after 0s; }",
        "after 0s { emit ping; } on ping { emit ping after 0s; }", "x -> x delay x;"})
    void rejectInvalidTiming(String rule) {
        assertThrows(IllegalArgumentException.class, () -> simulate(
            "module M { state x = 0; x -> x; " + rule + " } experiment T { run 1s step 100ms; }"));
    }
}
