package psy;

import java.io.IOException;
import java.util.List;
import org.antlr.v4.runtime.CharStreams;

final class StandardLibrary {
    static final List<String> paths = List.of(
        "psy.emotions.Fear",
        "psy.emotions.Anger",
        "psy.cognition.Attention",
        "psy.cognition.Beliefs",
        "psy.memory.Association",
        "psy.personality.Attachment",
        "psy.personality.ConflictResponse",
        "psy.personality.Motivation",
        "psy.personality.MBTI",
        "psy.personality.DISC",
        "psy.regulation.Defenses",
        "psy.social.Mood",
        "psy.social.Opinion",
        "psy.social.Reputation",
        "psy.regulation.Inhibition"
    );

    static PsyParser.ComponentContext load(String path) {
        if (!paths.contains(path)) throw new IllegalArgumentException("Unknown library module " + path);
        String resource = "/stdlib/" + path.replace('.', '/') + ".psy";
        try (var stream = StandardLibrary.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IOException("Missing " + resource);
            var component = Compiler.parser(CharStreams.fromStream(stream)).library().component();
            if (!path.endsWith("." + component.identifier().getText()))
                throw new IllegalArgumentException("Unexpected module name in " + path);
            return component;
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read " + path, e);
        }
    }
}
