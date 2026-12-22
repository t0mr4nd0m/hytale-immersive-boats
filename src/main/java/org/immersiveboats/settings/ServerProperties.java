package org.immersiveboats.settings;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.Properties;
import java.util.Set;

/** Update the mod's numeric and boolean settings without rewriting unrelated entries. */
final class ServerProperties {
    private ServerProperties() {}

    static void write(Path source, Path target, Properties settings, Set<String> obsolete) throws IOException {
        // Match Properties.load(InputStream) and round-trip any non-ASCII bytes in comments.
        var encoding = StandardCharsets.ISO_8859_1;
        var missing = new TreeSet<>(settings.stringPropertyNames());
        String newline = System.lineSeparator();
        try (var out = Files.newBufferedWriter(target, encoding)) {
            if (Files.exists(source)) {
                String original = Files.readString(source, encoding);
                if (original.contains("\r\n")) newline = "\r\n";
                else if (original.contains("\n")) newline = "\n";
                else if (original.contains("\r")) newline = "\r";
                var lines = original.lines().toList();
                for (int i = 0; i < lines.size(); i++) {
                    int start = i;
                    String first = lines.get(i).stripLeading();
                    if (!first.startsWith("#") && !first.startsWith("!")) {
                        while (i + 1 < lines.size() && continues(lines.get(i))) i++;
                    }
                    var entry = lines.subList(start, i + 1);
                    var parsed = new Properties();
                    parsed.load(new StringReader(String.join("\n", entry)));
                    String key = parsed.stringPropertyNames().stream().findFirst().orElse(null);
                    if (key != null && obsolete.contains(key)) continue;
                    if (key != null && settings.containsKey(key)) {
                        if (!missing.remove(key)) continue;
                        out.write(key + "=" + settings.getProperty(key));
                        out.write(newline);
                    } else {
                        for (var line : entry) {
                            out.write(line);
                            out.write(newline);
                        }
                        // A trailing continuation at EOF must not consume the first appended setting.
                        if (continues(entry.getLast()) && key != null) out.write(newline);
                    }
                }
            } else {
                out.write("# Immersive Boats server settings");
                out.newLine();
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
