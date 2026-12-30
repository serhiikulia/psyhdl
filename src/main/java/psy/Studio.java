package psy;

import com.sun.net.httpserver.*;
import java.awt.Desktop;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import org.antlr.v4.runtime.*;
import psy.PsyParser.*;

final class Studio {
    static void start(Path file) throws IOException {
        String source = file == null ? "" : Files.readString(file);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String host = "127.0.0.1:" + server.getAddress().getPort();
        String url = "http://" + host;
        server.createContext("/", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                String path = exchange.getRequestURI().getPath();
                if (!host.equals(headers.getFirst("Host"))) {
                    reply(exchange, 403, "text/plain", "Invalid host");
                } else if (path.equals("/") && exchange.getRequestMethod().equals("GET")) {
                    try (var in = Studio.class.getResourceAsStream("/studio.html")) {
                        reply(exchange, 200, "text/html", new String(in.readAllBytes(), UTF_8)
                                .replace("@LIBRARY@", String.join(",", StandardLibrary.paths)));
                    }
                } else if (!exchange.getRequestMethod().equals("POST") ||
                        !url.equals(headers.getFirst("Origin")) || !"1".equals(headers.getFirst("X-Psy"))) {
                    reply(exchange, 403, "text/plain", "Local Studio requests only");
                } else if (path.equals("/source")) {
                    reply(exchange, 200, "text/plain", file == null ? "" : file.getFileName() + "\n" + source);
                } else {
                    String text = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
                    try {
                        if (path.equals("/graph")) {
                            reply(exchange, 200, "text/plain", graph(text));
                        } else if (path.equals("/simulate") || path.equals("/test")) {
                            var model = Compiler.compile(CharStreams.fromString(text),
                                    file == null ? null : file.toAbsolutePath().getParent());
                            if (path.equals("/test")) {
                                reply(exchange, 200, "text/plain", Hypothesis.test(model).text());
                                return;
                            }
                            var buffer = new ByteArrayOutputStream();
                            Viewer.render(model, "Studio", new PrintStream(buffer, false, UTF_8));
                            reply(exchange, 200, "text/html", buffer.toString(UTF_8));
                        } else reply(exchange, 404, "text/plain", "Unknown endpoint");
                    } catch (IllegalArgumentException e) {
                        reply(exchange, 400, "text/plain", e.getMessage());
                    }
                }
            }
        });
        server.start();
        System.out.println(url + "/");
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            try { Desktop.getDesktop().browse(URI.create(url)); }
            catch (IOException | UnsupportedOperationException ignored) { /* URL printed above */ }
        }
    }

    private static void reply(HttpExchange ex, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(UTF_8);
        ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("X-Frame-Options", "DENY");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
    }

    // Offsets are Unicode code points. Only grammar identifiers and numbers enter this protocol.
    static String graph(String text) {
        var file = Compiler.parse(CharStreams.fromString(text));
        var out = new StringBuilder();
        for (var inclusion : file.inclusion())
            out.append("import\t").append(inclusion.qualified().getText()).append('\n');
        for (var module : file.component()) {
            int declarations = 0, links = 0, triggers = 0;
            for (var child : module.children) {
                if (child instanceof DeclContext || child instanceof InstanceContext || child instanceof MachineContext)
                    declarations = ((ParserRuleContext) child).stop.getStopIndex() + 1;
                if (child instanceof TriggerContext t) triggers = t.stop.getStopIndex() + 1;
                if (child instanceof ConnectionContext link) links = link.stop.getStopIndex() + 1;
                if (child instanceof org.antlr.v4.runtime.tree.TerminalNode token
                        && token.getText().equals("}") && token.getSymbol() != module.stop)
                    links = token.getSymbol().getStopIndex() + 1;
            }
            links = Math.max(declarations, links);
            out.append("module\t").append(module.identifier().getText()).append('\t')
                .append(declarations).append('\t').append(links).append('\t').append(Math.max(links, triggers))
                .append('\t').append(module.start.getText()).append('\n');
            for (var child : module.children) {
                if (child instanceof MachineContext m)
                    entry(out, m, "machine", m.name.getText(), m.startState.getText());
                if (child instanceof DeclContext d)
                    entry(out, d, d.kind.getText(), d.identifier().getText(),
                        d.value() != null ? d.value().getText() : d.distribution() != null ? d.distribution().getText()
                            : d.duration() != null ? d.duration().getText() : "",
                        d.annotation() == null ? "" : annotation(d.annotation()));
                if (child instanceof InstanceContext i)
                    entry(out, i, "instance", i.name.getText(), i.type.getText(),
                            i.setting().stream().map(SettingContext::getText)
                                .collect(java.util.stream.Collectors.joining(" ")));
                if (child instanceof ConnectionContext c)
                    entry(out, c, "link", c.source.getText(), c.target.getText(), c.arrow.getText(),
                            c.value() != null ? c.value().getText() : c.parameter != null ? c.parameter.getText() : "",
                            c.lag == null ? "" : c.lag.getText(), c.width == null ? "" : c.width.getText());
                if (child instanceof TriggerContext t) {
                    String from = t.path() == null ? "" : t.path().getText();
                    if (t.eventName != null) entry(out, t, "event", t.eventName.getText(), from);
                    for (var b : t.branch()) entry(out, t, "event", b.identifier().getText(), from);
                }
            }
            for (var m : module.machine()) {
                int declEnd = m.modeDecl().getLast().stop.getStopIndex() + 1;
                out.append("module\t").append(module.identifier().getText()).append('.').append(m.name.getText())
                        .append('\t').append(declEnd).append('\t').append(m.stop.getStartIndex())
                        .append("\t0\tmachine\n");
                for (var mode : m.modeDecl()) {
                    String name = mode.identifier().getText();
                    entry(out, mode, "mode", name, name.equals(m.startState.getText()) ? "initial" : "");
                }
                for (var t : m.transition())
                    entry(out, t, "transition", t.source.getText(), t.target.getText(), "->",
                            t.condition() == null ? "after " + t.interval().getText() : t.condition().getText());
            }
        }
        return out.toString();
    }

    private static String annotation(AnnotationContext a) {
        String type = a.baseType() != null ? a.baseType().getText() : a.identifier().getText();
        return type + (a.modeName == null ? "" : " " + a.modeName.getText());
    }

    private static void entry(StringBuilder out, ParserRuleContext rule, String... fields) {
        out.append(rule.start.getStartIndex()).append('\t').append(rule.stop.getStopIndex()+1)
            .append('\t').append(String.join("\t", fields)).append('\n');
    }
}
