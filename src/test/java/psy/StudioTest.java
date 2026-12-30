package psy;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StudioTest {
    @Test void unicodeRangesAndInsertionPoints() {
        String text = """
            // 🧠 Тест
            module M {
                state x = 1;
                continuous { d(x)/dt = -x; }
                after 1s { emit pulse; }
                on pulse { x += 1; }
            }
            experiment Test { run 2s step 1s; }
            """;
        var lines = Studio.graph(text).lines().toList();
        String[] module = lines.getFirst().split("\t");
        String[] node = lines.get(1).split("\t");
        int from = text.offsetByCodePoints(0, Integer.parseInt(node[0]));
        int end = text.offsetByCodePoints(0, Integer.parseInt(node[1]));
        assertEquals("state x = 1;", text.substring(from,end));
        assertEquals(node[1],module[2]);
        int link = text.offsetByCodePoints(0,Integer.parseInt(module[3]));
        assertTrue(text.substring(link).stripLeading().startsWith("after"));
        int trigger = text.offsetByCodePoints(0,Integer.parseInt(module[4]));
        assertTrue(text.substring(trigger).stripLeading().startsWith("on"));
    }

    @Test void nestedLinksAndChoiceEvents() {
        var graph = Studio.graph("""
            module Unit { state x = 0; x -| x weight 1; }
            module Root {
                Unit a; Unit b;
                a.x -> b.x;
                when b.x crosses above 1 { choose { 50%: emit yes; 50%: emit no; } }
            }
            experiment Test { run 2s step 1s; }
            """);
        assertTrue(graph.contains("link\ta.x\tb.x\t->"));
        assertTrue(graph.contains("event\tyes\tb.x"));
        assertTrue(graph.contains("event\tno\tb.x"));
    }
}
