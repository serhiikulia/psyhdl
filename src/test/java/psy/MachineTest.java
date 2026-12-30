package psy;

import java.io.*;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class MachineTest {
    private Model compile(String body) {
        return Compiler.compile(CharStreams.fromString("module M { " + body
            + " } experiment E { run 4s step 1s; }"));
    }

    private String csv(Model model) {
        var bytes = new ByteArrayOutputStream();
        model.simulate(new PrintStream(bytes));
        return bytes.toString().replace("\r", "");
    }

    @Test void firstMatchAndNoCascades() {
        var model = compile("""
            machine phase {
                initial A; state A; state B; state C;
                transition A -> B when (1 < 2 && !(2 < 0)) || 1 / 0 > 0;
                transition A -> C after 0s;
                transition B -> C after 0s;
            }
            """);
        assertTrue(csv(model).startsWith("time_s,phase.A,phase.B,phase.C\n0,0.0,1.0,0.0\n1,0.0,0.0,1.0\n"));
    }

    @Test void simultaneousTransitionsAndEntryEvents() {
        var model = compile("""
            machine first {
                initial A; state A; state B;
                transition A -> B after 1s;
            }
            machine second {
                initial X; state X; state Y;
                transition X -> Y when first.B == 1;
            }
            when second.Y crosses above 0.5 { emit entry; }
            """);
        assertTrue(csv(model).contains("1,0.0,1.0,1.0,0.0,0\n2,0.0,1.0,0.0,1.0,1\n"));
    }

    @Test void timerResetsOnEveryEntry() {
        var model = compile("""
            machine clock {
                initial A; state A; state B;
                transition A -> B after 1s;
                transition B -> A after 2s;
            }
            """);
        assertEquals("""
            time_s,clock.A,clock.B
            0,1.0,0.0
            1,0.0,1.0
            2,0.0,1.0
            3,1.0,0.0
            4,0.0,1.0
            """, csv(model));
    }

    @Test void instantiatedTimersAreIsolated() {
        var model = Compiler.compile(CharStreams.fromString("""
            agent A {
                parameter delayTime: time = 1s;
                machine phase {
                    initial Idle; state Idle; state Done;
                    transition Idle -> Done after delayTime;
                }
            }
            environment Pair { A a; A b { delayTime = 2s; } }
            experiment Test {
                repeat 2;
                run 2s step 1s;
                assert eventually within 1s { a.phase.Done == 1 && b.phase.Idle == 1; }
            }
            """));
        assertEquals(0,Hypothesis.test(model).exitCode());
        assertTrue(csv(model).endsWith("2,2,1.0,2.0,0.0,1.0,0.0,1.0\n"));
    }

    @ParameterizedTest
    @ValueSource(strings={
        "machine x { initial Unknown; state A; }",
        "machine x { initial A; state A; state A; }",
        "machine x { initial A; state A; transition A -> B after 1s; }",
        "machine x { initial A; state A; transition B -> A after 1s; }",
        "machine x { initial A; state A; transition A -> A after 5ms; }",
        "machine x { initial A; state A; transition A -> A when missing > 1; }",
        "machine x { initial A; state A; } after 1s { emit update; } on update { x.A += 1; }",
        "input signal x; machine x { initial A; state A; }"
    })
    void invalidMachine(String body) {
        assertThrows(IllegalArgumentException.class, () -> compile(body));
    }
}
