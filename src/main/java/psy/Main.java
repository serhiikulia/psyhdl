package psy;

import java.nio.file.Path;
import org.antlr.v4.runtime.CharStreams;

public class Main {
    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--version")) {
            var version = Main.class.getPackage().getImplementationVersion();
            System.out.println("PsyHDL " + (version == null ? "dev" : version));
            return;
        }
        if (args.length >= 1 && args.length <= 2 && args[0].equals("studio")) {
            try { Studio.start(args.length == 2 ? Path.of(args[1]) : null); }
            catch (java.io.IOException e) { System.err.println(e); System.exit(1); }
            return;
        }
        boolean compile = args.length == 4 && args[0].equals("compile")
                && args[2].equals("--target") && args[3].equals("c");
        if (!compile && (args.length != 2 || !java.util.Set.of("check", "run", "view", "test").contains(args[0]))) {
            System.err.println("Usage: psyhdl check|run|view|test file.psy");
            System.err.println("       psyhdl studio [file.psy]");
            System.err.println("       psyhdl compile file.psy --target c");
            System.exit(2);
        }
        try {
            Path source = Path.of(args[1]);
            var model = Compiler.compile(CharStreams.fromPath(source), source.toAbsolutePath().getParent());
            if (compile) System.out.println(CGenerator.write(model, Path.of(args[1])));
            else if (args[0].equals("check")) System.out.println("OK");
            else if (args[0].equals("test")) {
                var report = Hypothesis.test(model);
                System.out.print(report.text());
                if (report.exitCode() != 0) System.exit(report.exitCode());
            }
            else if (args[0].equals("view")) Viewer.open(model, Path.of(args[1]));
            else model.simulate(System.out);
        } catch (IllegalArgumentException | java.io.IOException e) {
            System.err.println(args[1] + ":" + e.getMessage());
            System.exit(args[0].equals("test") ? 2 : 1);
        }
    }
}
