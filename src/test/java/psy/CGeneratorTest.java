package psy;

import java.io.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class CGeneratorTest {
    @TempDir Path dir;

    @ParameterizedTest
    @ValueSource(strings = {"behavior", "conditioning", "connections", "events", "fear", "feedback", "person", "library", "project/main", "types", "delays", "relationship", "broadcast", "hypotheses", "emotional_state"})
    void nativeMatchesJava(String example) throws Exception {
        Path input = Path.of("examples", example + ".psy");
        var model = Compiler.compile(CharStreams.fromPath(input), input.getParent());
        String cc = System.getenv().getOrDefault("CC", "cc");
        Path source = dir.resolve("model.c"), exe = dir.resolve("model");
        Path log = dir.resolve("cc.log"), actual = dir.resolve("native.csv"), expected = dir.resolve("java.csv");
        Files.writeString(source, "int main(void) { return 0; }");
        var builder = new ProcessBuilder(cc, "-std=c23", "-O2", "-ffp-contract=off",
                source.toString(), "-lm", "-o", exe.toString())
                .redirectErrorStream(true).redirectOutput(log.toFile());
        Process probe;
        try {
            probe = builder.start();
        } catch (IOException e) {
            assumeTrue(false, "No C compiler: " + cc);
            return;
        }
        assumeTrue(probe.waitFor() == 0, "Requires C23 and -ffp-contract=off");
        Files.writeString(source, new CGenerator(model).generate());
        assertEquals(0, builder.start().waitFor(), () -> read(log));
        var process = new ProcessBuilder(exe.toString()).redirectOutput(actual.toFile())
                .redirectError(log.toFile()).start();
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            fail("Native simulation timed out");
        }
        assertEquals(0, process.exitValue(), () -> read(log));
        try (var out = new PrintStream(expected.toFile())) {
            model.simulate(out);
        }
        try (var java = Files.newBufferedReader(expected); var nativeCsv = Files.newBufferedReader(actual)) {
            String header = java.readLine();
            assertEquals(header, nativeCsv.readLine());
            String[] columns = header.split(",");
            String row;
            int line = 1;
            while ((row = java.readLine()) != null) {
                line++;
                String other = nativeCsv.readLine();
                assertNotNull(other);
                String[] a = row.split(","), b = other.split(",");
                assertEquals(columns.length, b.length);
                for (int i = 0; i < a.length; i++) {
                    if (columns[i].startsWith("event.") || columns[i].equals("run_id")) {
                        assertEquals(a[i], b[i]);
                    } else {
                        double x = Double.parseDouble(a[i]);
                        assertEquals(x, Double.parseDouble(b[i]), 1e-12 * Math.max(1, Math.abs(x)),
                                columns[i] + " at row " + line);
                    }
                }
            }
            assertNull(nativeCsv.readLine());
        }
    }

    private static String read(Path log) {
        try { return Files.readString(log); }
        catch (IOException e) { return e.toString(); }
    }
}
