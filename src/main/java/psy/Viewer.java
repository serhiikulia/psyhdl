package psy;

import java.awt.Desktop;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

final class Viewer {
    static void render(Model model, String name, PrintStream out) throws IOException {
        try (var stream = Viewer.class.getResourceAsStream("/viewer.html")) {
            if (stream == null) throw new IOException("Missing viewer template");
            String template = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            int marker = template.indexOf("<!--CSV-->");
            String escaped = name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
            out.print(template.substring(0, marker).replace("@GRAPH@", model.graph() == null ? "null" : model.graph().json()).replace("@FILE@", escaped));
            // Simulator output contains only identifiers, numeric fields and delimiters.
            model.simulate(out);
            out.print(template.substring(marker + "<!--CSV-->".length()));
            if (out.checkError()) throw new IOException("Cannot write HTML");
        }
    }

    static void open(Model model, Path source) throws IOException {
        Path directory = Files.createDirectories(Path.of("build", "viewer"));
        String name = source.getFileName().toString();
        Path target = directory.resolve(name + ".html");
        Path temp = Files.createTempFile(directory, "view-", ".tmp");
        try {
            try (var out = new PrintStream(Files.newOutputStream(temp), false, StandardCharsets.UTF_8)) {
                render(model, name, out);
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
        System.out.println(target.toUri());
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            try {
                Desktop.getDesktop().browse(target.toUri());
            } catch (IOException | UnsupportedOperationException e) {
                System.err.println("Open the generated HTML in your browser.");
            }
        }
    }
}
