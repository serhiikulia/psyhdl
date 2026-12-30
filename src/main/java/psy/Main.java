package psy;

import java.nio.file.Path;
import org.antlr.v4.runtime.CharStreams;

public class Main {
    public static void main(String[] args) {
        if (args.length != 2 || !java.util.Set.of("check", "run", "view").contains(args[0])) {
            System.err.println("Usage: psyhdl check|run|view file.psy");
            System.exit(2);
        }
        try {
            var model = Compiler.compile(CharStreams.fromPath(Path.of(args[1])));
            if (args[0].equals("check")) System.out.println("OK");
            else if (args[0].equals("view")) Viewer.open(model, Path.of(args[1]));
            else model.simulate(System.out);
        } catch (IllegalArgumentException | java.io.IOException e) {
            System.err.println(args[1] + ":" + e.getMessage());
            System.exit(1);
        }
    }
}
