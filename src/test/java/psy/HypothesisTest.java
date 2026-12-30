package psy;

import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class HypothesisTest {
    private Hypothesis.Report test(String checks) {
        String source = """
            module Clock {
                parameter window = 1;
                parameter deadline: time = 1000ms;
                state x = 0;
                continuous { d(x)/dt = 1; }
                after 0s { emit start; }
                after 1s { emit start; }
                after 2s { emit end; }
                when x crosses below 0 { emit absent; }
            }
            experiment Check {
                repeat 2;
                run 2s step 500ms;
                %s
            }
            """.formatted(checks);
        return Hypothesis.test(Compiler.compile(CharStreams.fromString(source)));
    }

    @Test void inclusiveWindowsAndLogicalPrecedence() {
        var result = test("""
            assert always { !(x < 0 || x > 2) && deadline == 1s; }
            assert eventually within deadline { x == 1; }
            assert on start { eventually within 1s { x == 1; } }
            assert on end { eventually within 0s { fired(end); } }
            assert probability { x == 2 || x < 0 && x > 0; } == 1;
            """);
        assertEquals(0, result.exitCode(), result.text());
        assertTrue(result.text().contains("2/2"));
    }

    @Test void overlapAndRepeatedObligations() {
        assertEquals(0,test("assert on start { eventually within 2s { x == 2; } }").exitCode());
        var result = test("assert on start { eventually within 1s { x == 0; } }");
        assertEquals(1,result.exitCode());
        assertTrue(result.text().contains("from 1s to 2s"));
    }

    @Test void failureOverridesIncomplete() {
        var result = test("""
            assert always { x < 1; }
            assert eventually within 500ms { x >= 1; }
            assert probability { x == 1; } >= 0.1;
            assert on end { eventually within 1s { x > 3; } }
            """);
        assertEquals(1,result.exitCode());
        assertTrue(result.text().contains("run 1 at 1s"));
        assertTrue(result.text().contains("FAIL 3 | INCONCLUSIVE 1"));
    }

    @ParameterizedTest
    @ValueSource(strings={"", "assert on absent { eventually within 1s { x == 0; } }",
        "assert eventually within 3s { x > 2; }", "assert on end { eventually within 1s { x > 2; } }"})
    void incomplete(String checks) {
        assertEquals(3,test(checks).exitCode());
    }

    @ParameterizedTest
    @ValueSource(strings={"assert always { unknown == 1; }", "assert eventually within 1ms { x == 0; }",
        "assert always { fired(ghost); }", "assert probability { x == 0; } >= 1.1;",
        "assert on ghost { eventually within 1s { x > 0; } }", "assert always { 1 / x > 0; }"})
    void invalid(String checks) {
        assertThrows(IllegalArgumentException.class, () -> test(checks));
    }
}
