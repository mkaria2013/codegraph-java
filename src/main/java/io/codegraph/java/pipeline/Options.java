package io.codegraph.java.pipeline;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Command line options. */
public final class Options {
    public Path root;                       // project folder (required)
    public Path out;                        // graph JSON output file, or null
    public String productId;
    public String sourceId;
    public boolean publish;
    public String uploadUrl;                // from --url-file or env CODEGRAPH_UPLOAD_URL. Never logged.
    public Path urlFile;                    // --url-file, or null
    public int maxCommits = 300;
    public int chunkBytes = 1024 * 1024; // upload chunk size limit. Clamped to 16 KiB .. 2 MiB when publishing.
    public boolean includeTests = true;
    public boolean git = true;
    public List<Path> classpathJars = new ArrayList<>();   // optional --classpath for better symbol resolution
    public boolean verbose;
}
