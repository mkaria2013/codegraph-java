package io.codegraph.java.model;

import java.util.ArrayList;
import java.util.List;

/** One recent git commit. author is the display name only. No email. */
public final class GraphCommit {
    public String sha;
    public String author;
    public String date;
    public String message;
    public List<String> issueKeys = new ArrayList<>();
    public List<String> files = new ArrayList<>();
    public List<String> methods = new ArrayList<>();
}
