package psy;

import java.io.*;
import java.nio.charset.StandardCharsets;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ViewerTest {
    @Test void embedsExactSeriesAndEscapesFilename() throws IOException {
        var model = Compiler.compile(CharStreams.fromString("""
            module Test { memory value = 1; }
            experiment Example { repeat 2; run 0s step 1s; }
            """));
        var bytes = new ByteArrayOutputStream();
        Viewer.render(model, "<test>&.psy", new PrintStream(bytes, true, StandardCharsets.UTF_8));
        String html = bytes.toString(StandardCharsets.UTF_8).replace("\r","");
        assertTrue(html.contains("&lt;test&gt;&amp;.psy"));
        assertTrue(html.contains("run_id,time_s,value\n1,0,1.0\n2,0,1.0\n</script>"));
        assertFalse(html.contains("<!--CSV-->"));
    }
}
