package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ModularMonolithStructureTest {
    @Test
    void everyDomainHasAnOwnershipContract() throws Exception {
        Path root = Path.of("src/main/java/com/talentgraph/ai");
        try (var dirs = Files.list(root)) {
            assertThat(dirs.filter(Files::isDirectory).map(Path::getFileName).map(Path::toString))
                    .containsExactlyInAnyOrder("identity", "profiles", "recruitment", "resumes",
                            "discovery", "administration", "aiusage", "shared");
        }
        for (String module : java.util.List.of("identity", "profiles", "recruitment", "resumes",
                "discovery", "administration", "aiusage")) {
            assertThat(Files.readString(root.resolve(module).resolve("package-info.java")))
                    .contains("Owns", "package com.talentgraph.ai." + module + ";");
        }
    }
}
