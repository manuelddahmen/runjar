package one.empty3.dev.runjar;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MavenCentralClientTest {

    @Test
    void parsesRepo1DirectoryListing() {
        String html = """
                <pre id="contents">
                <a href="../">../</a>
                <a href="empty3-library-mp/" title="empty3-library-mp/">empty3-library-mp/</a>
                <a href="empty3-library-3d/" title="empty3-library-3d/">empty3-library-3d/</a>
                <a href="apps/" title="apps/">apps/</a>
                </pre>
                """;

        assertEquals(
                List.of("empty3-library-mp", "empty3-library-3d", "apps"),
                MavenCentralClient.parseDirectoryLinks(html)
        );
    }

    @Test
    void parsesMavenMetadataXml() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <metadata>
                  <groupId>one.empty3</groupId>
                  <artifactId>empty3-library-mp</artifactId>
                  <versioning>
                    <latest>2026.11.14</latest>
                    <release>2026.11.14</release>
                    <versions>
                      <version>2024.11.2</version>
                      <version>2026.11.5</version>
                      <version>2026.11.14</version>
                    </versions>
                    <lastUpdated>20261114100243</lastUpdated>
                  </versioning>
                </metadata>
                """;

        MavenCentralClient.ArtifactInfo info =
                MavenCentralClient.parseMetadataXml("one.empty3", "empty3-library-mp", xml);
        assertNotNull(info);
        assertEquals("one.empty3:empty3-library-mp:2026.11.14", info.coordinate());
        assertEquals(3, info.versionCount());
        assertEquals(20261114100243L, info.lastUpdated());
    }
}
