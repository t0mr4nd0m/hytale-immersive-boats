package org.immersiveboats.settings;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;

/** Parse logical entries once so loading and rewriting agree on continuation lines. */
record ServerProperties(String original, Properties values, List<Entry> entries, List<Integer> damagedLines) {
    private record Entry(String key, List<String> lines) {}

    static ServerProperties read(Path source) throws IOException {
        var values = new Properties();
        var entries = new ArrayList<Entry>();
        var damaged = new ArrayList<Integer>();
        if (Files.notExists(source)) return new ServerProperties(null, values, entries, damaged);
        // Match Properties.load(InputStream) and round-trip non-ASCII bytes in comments.
        String original = Files.readString(source, StandardCharsets.ISO_8859_1);
        var lines = original.lines().toList();
        for (int i = 0; i < lines.size(); i++) {
            int start = i;
            String first = lines.get(i).stripLeading();
            if (!first.startsWith("#") && !first.startsWith("!")) {
                while (i + 1 < lines.size() && continues(lines.get(i))) i++;
            }
            var block = lines.subList(start, i + 1);
            var parsed = new Properties();
            try {
                parsed.load(new StringReader(String.join("\n", block)));
            } catch (IllegalArgumentException malformedEscape) {
                damaged.add(start + 1);
                continue;
            }
            values.putAll(parsed);
            entries.add(new Entry(parsed.stringPropertyNames().stream().findFirst().orElse(null), block));
        }
        return new ServerProperties(original, values, entries, damaged);
    }

    void backup(Path source, boolean removesUnknown) throws IOException {
        if (original == null) return;
        // A previous migration backup may predate the damage. Keep both versions.
        for (int index = 0; ; index++) {
            String suffix = index == 0 ? ".bak" : ".bak." + index;
            Path backup = source.resolveSibling(source.getFileName() + suffix);
            try {
                Files.writeString(backup, original, StandardCharsets.ISO_8859_1, StandardOpenOption.CREATE_NEW);
                return;
            } catch (FileAlreadyExistsException exists) {
                if (!Files.isRegularFile(backup)) throw exists;
                if (!removesUnknown && damagedLines.isEmpty()) return;
                if (original.equals(Files.readString(backup, StandardCharsets.ISO_8859_1))) return;
            }
        }
    }

    void write(Path target, Properties settings) throws IOException {
        var missing = new TreeSet<>(settings.stringPropertyNames());
        String newline = System.lineSeparator();
        if (original != null) {
            if (original.contains("\r\n")) newline = "\r\n";
            else if (original.contains("\n")) newline = "\n";
            else if (original.contains("\r")) newline = "\r";
        }
        try (var out = Files.newBufferedWriter(target, StandardCharsets.ISO_8859_1)) {
            if (original == null) {
                out.write("# Immersive Boats server settings");
                out.newLine();
            }
            for (var entry : entries) {
                String key = entry.key();
                if (key != null) {
                    // Only emit supported settings, once per key.
                    if (!missing.remove(key)) continue;
                    out.write(key + "=" + settings.getProperty(key));
                    out.write(newline);
                } else {
                    for (var line : entry.lines()) {
                        out.write(line);
                        out.write(newline);
                    }
                }
            }
            for (var key : missing) {
                out.write(key + "=" + settings.getProperty(key));
                out.write(newline);
            }
        }
    }

    private static boolean continues(String line) {
        int end = line.length();
        while (end > 0 && line.charAt(end - 1) == '\\') end--;
        return (line.length() - end) % 2 != 0;
    }
}
