package psy;

import java.nio.file.*;
import java.io.IOException;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class ImportsTest {
    @TempDir Path dir;

    private void library(String name, String body) throws IOException {
        Files.createDirectories(dir.resolve("local"));
        Files.writeString(dir.resolve("local/" + name + ".psy"), body);
    }

    private Model compile(String body) {
        return Compiler.compile(CharStreams.fromString("import local.A; module Main { " + body
                + " } experiment Test { run 1s step 100ms; }"), dir);
    }

    @Test void independentOverridesAndDefaults() throws IOException {
        library("A", "module A { parameter gain = normal(1, 0.2); memory x = 1; }");
        var model = compile("A a { gain = 2; } A b; A c { gain = normal(3, 0.5); };");
        assertEquals(2, model.initial()[model.names().indexOf("a.gain")]);
        assertEquals(2, model.experiment().samples().size());
        assertEquals(1, model.experiment().samples().get(model.names().indexOf("b.gain")).mean());
        assertEquals(3, model.experiment().samples().get(model.names().indexOf("c.gain")).mean());
    }

    @Test void cycle() throws IOException {
        library("A", "import local.B; module A { B b; }");
        library("B", "import local.A; module B { A a; }");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> compile("A a;"))
                .getMessage().contains("local.A -> local.B -> local.A"));
    }

    @Test void importsAreFileScoped() throws IOException {
        library("A", "import local.B; module A { B b; }");
        library("B", "module B { memory x = 0; }");
        assertEquals("a.b.x", compile("A a;").names().getFirst());
        assertThrows(IllegalArgumentException.class, () -> compile("A a; B b;"));
    }

    @Test void missingAndMismatchedModules() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> compile("A a;"));
        library("A", "module Other { memory x = 0; }");
        assertThrows(IllegalArgumentException.class, () -> compile("A a;"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"gain = 1; gain = 2;", "x = 42;", "missing = 0;", "gain = normal(1, -1);"})
    void badOverride(String setting) throws IOException {
        library("A", "module A { parameter gain = 1; state x = 0; x -> x weight gain; }");
        assertThrows(IllegalArgumentException.class, () -> compile("A a { " + setting + " }"));
    }
}
