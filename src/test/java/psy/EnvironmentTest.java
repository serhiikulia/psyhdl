package psy;

import java.io.*;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class EnvironmentTest {
    private static final String SOURCE = """
        agent Sender {
            parameter latency: time = 0s;
            after latency { emit message; }
        }
        agent Receiver {
            input signal inbox;
            memory count = 0;
            when inbox crosses above 0.5 { emit received; }
            on received { count += 1; }
        }
        environment Room {
            Sender a;
            Sender b { latency = 1s; }
            Receiver receiver;
            %s
        }
        experiment Test for Room { repeat 2; run 4s step 1s; }
        """;

    private String run(String links) {
        var model = Compiler.compile(CharStreams.fromString(SOURCE.formatted(links)));
        var stream = new ByteArrayOutputStream();
        model.simulate(new PrintStream(stream));
        return stream.toString().replace("\r", "");
    }

    @Test void defaultPulseAndIndependentRuns() {
        String csv = run("a.message -> receiver.inbox;");
        assertTrue(csv.contains("1,1,0.0,1.0,1.0,1.0,0,1,1\n"));
        assertTrue(csv.contains("1,2,0.0,1.0,0.0,1.0,0,0,0\n"));
        assertTrue(csv.contains("2,0,0.0,1.0,0.0,0.0,1,0,0\n"));
    }

    @Test void simultaneousInputsExtendOnePulse() {
        var rows = run("""
            a.message -> receiver.inbox delay 1s pulse 2s;
            b.message -> receiver.inbox delay 1s pulse 2s;
            """).lines().toList();
        assertEquals("1,3,0.0,1.0,1.0,1.0,0,0,0", rows.get(4));
        assertEquals("1,4,0.0,1.0,0.0,1.0,0,0,0", rows.get(5));
    }

    @Test void scopedScheduledEventDeliveredOnLastTick() {
        var rows = run("b.message -> receiver.inbox delay 3s pulse b.latency;");
        assertTrue(rows.endsWith("2,4,0.0,1.0,1.0,1.0,0,0,1\n"));
    }

    @ParameterizedTest
    @ValueSource(strings={"a.message -> receiver.inbox delay 0s;", "a.message -> receiver.inbox pulse 0s;",
        "a.message -> receiver.inbox pulse 500ms;", "a.message -| receiver.inbox;",
        "a.message -> receiver.count;", "a.message -> receiver.inbox weight 2;",
        "a.latency -> receiver.inbox pulse 1s;",
        "a.message -> receiver.inbox; a.latency -> receiver.inbox;",
        "a.latency -> receiver.inbox; a.message -> receiver.inbox;"})
    void invalidLink(String link) {
        assertThrows(IllegalArgumentException.class, () -> run(link));
    }
}
