package psy;

import java.io.*;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class TypesTest {
    private Model compile(String body) {
        return Compiler.compile(CharStreams.fromString("type Unit = real [0..1]; module M { " + body
                + " } experiment E { run 1s step 500ms; }"));
    }

    private String simulate(Model model) {
        var out = new ByteArrayOutputStream();
        model.simulate(new PrintStream(out));
        return out.toString().replace("\r", "");
    }

    @Test void updatesUseOneCombinedRangeCheck() {
        var model = compile("""
            memory x: Unit clamp = 0.5;
            after 0s { emit start; }
            on start { x += 2; x += -1.75; }
            """);
        assertTrue(simulate(model).endsWith(",0.75,0\n"));
    }

    @Test void strictStopsAtFirstOffendingTick() {
        var model = compile("state x: Unit = 0; continuous { d(x)/dt = 2; }");
        var error = assertThrows(IllegalArgumentException.class, () -> simulate(model));
        assertTrue(error.getMessage().contains("x = 2.0 outside [0.0..1.0] at tick 2"));
    }

    @Test void timeOverrideAndDecay() {
        var model = Compiler.compile(CharStreams.fromString("""
            type Interval = time;
            module Cell {
                parameter tau: Interval = 2s;
                memory weightValue: real [0.3..1] clamp = 1;
                after tau { emit ready; }
                decay weightValue half_life tau;
            }
            module Pair { Cell a { tau = 500ms; } Cell b; }
            experiment Test { run 2s step 500ms; }
            """));
        String csv = simulate(model);
        assertTrue(csv.lines().toList().get(2).endsWith(",1,0"));
        assertTrue(csv.lines().toList().getLast().startsWith("2.000,0.5,0.3,2.0,"));
    }

    @Test void intermediateInputClampIsPreserved() {
        var model = Compiler.compile(CharStreams.fromString("""
            module Child { input signal u: real [0..1] clamp; memory x = 0; }
            module Parent {
                input signal raw;
                Child a; Child b;
                a.u -> b.u;
                raw -> a.u;
            }
            experiment Test { at 0s raw = 3; run 0s step 1s; }
            """));
        assertTrue(simulate(model).endsWith("0,3.0,1.0,0.0,1.0,0.0\n"));
    }

    @Test void boundedGaussianAndInitialValue() {
        assertTrue(simulate(compile("parameter p: Unit clamp = normal(2, 0); memory x: Unit clamp = -1;"))
                .endsWith(",1.0,0.0\n"));
    }

    @ParameterizedTest
    @ValueSource(strings={"memory x: Unit = 2;", "memory x: Unknown = 0;", "memory x: real [1..0] = 0;",
        "memory x: real clamp = 0;", "memory x: time = 1;", "parameter t: time = 2; memory x = 0;",
        "parameter t: real = 1s; memory x = 0;", "memory x = 0; after x { emit bad; }"})
    void invalidDeclarations(String body) {
        assertThrows(IllegalArgumentException.class, () -> compile(body));
    }
}
