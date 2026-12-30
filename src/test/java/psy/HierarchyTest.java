package psy;

import java.io.*;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class HierarchyTest {
    private static final String CELL = """
        module Cell {
            input signal u;
            state x = 0;
            u -> x;
            when x crosses above 0.5 { emit hit; }
        }
        """;

    private String simulate(String source) {
        var out = new ByteArrayOutputStream();
        Compiler.compile(CharStreams.fromString(source)).simulate(new PrintStream(out));
        return out.toString().replace("\r", "");
    }

    @Test void independentNestedInstancesAndScopedEvents() {
        assertEquals("""
            time_s,a.cell.u,a.cell.x,b.cell.u,b.cell.x,event.a.cell.hit,event.b.cell.hit
            0,1.0,0.0,0.0,0.0,0,0
            1,1.0,1.0,0.0,2.0,1,0
            """, simulate("""
            module Pair {
                Box a; Box b;
                on a.cell.hit { b.cell.x += a.cell.x * 2; }
            }
            module Box { Cell cell; }
            """ + CELL + """
            experiment Test for Pair { at 0s a.cell.u = 1; run 1s step 1s; }
            """));
    }

    @Test void chainedBindingsSeeEventUpdatesImmediately() {
        assertTrue(simulate(CELL + """
            module Root {
                state drive = 1;
                Cell a; Cell b;
                continuous { d(drive)/dt = 0; }
                a.u -> b.u;
                drive -> a.u;
                b.x -| a.x;
                after 0s { emit start; }
                on start { drive += 1; }
            }
            experiment Test { run 2s step 1s; }
            """).endsWith("2,2.0,2.0,2.0,2.0,4.0,0,0,0\n"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Unknown a;", "Root a;", "Cell a; Cell a;", "Cell a; a.x -> a.bad;",
        "Cell a; a.x -> a.u weight 2;", "Cell a; a.x -> a.u; a.x -> a.u;",
        "Cell a; Cell b; a.u -> b.u; b.u -> a.u;"})
    void invalidHierarchy(String body) {
        assertThrows(IllegalArgumentException.class, () -> simulate(CELL + "module Root { " + body
                + " } experiment Test { run 1s step 1s; }"));
    }

    @Test void experimentCannotOverrideBinding() {
        assertThrows(IllegalArgumentException.class, () -> simulate(CELL + """
            module Root { Cell a; a.x -> a.u; }
            experiment Test { at 0s a.u = 1; run 1s step 1s; }
            """));
    }
}
