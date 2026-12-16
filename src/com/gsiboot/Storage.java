package com.gsiboot;

import java.util.ArrayList;
import java.util.List;

/** Listing and size helpers for the image storage manager. */
final class Storage {
    private Storage() {}

    static final class Item {
        final String name;
        final long size;
        final long modified;

        Item(String name, long size, long modified) {
            this.name = name;
            this.size = size;
            this.modified = modified;
        }
    }

    /** Reads name/size/mtime for direct children of {@code dir} with the given suffix. */
    static List<Item> list(String dir, String ext) {
        String script = "for f in " + dir + "/*" + ext + "; do "
                + "[ -f \"$f\" ] || continue; "
                + "n=${f##*/}; n=${n%" + ext + "}; "
                + "echo \"$n|$(stat -c %s \"$f\" 2>/dev/null)|$(stat -c %Y \"$f\" 2>/dev/null)\"; "
                + "done";
        return parse(Root.run(script));
    }

    static List<Item> parse(String output) {
        List<Item> out = new ArrayList<>();
        if (output == null) return out;
        for (String line : output.split("\\r?\\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] f = line.split("\\|", -1);
            if (f.length < 3 || f[0].isEmpty()) continue;
            try {
                out.add(new Item(f[0], Long.parseLong(f[1]), Long.parseLong(f[2])));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static String sizeOf(String dir, String name, String ext) {
        String v = Root.run("stat -c %s '" + dir + "/" + name + ext + "' 2>/dev/null").trim();
        try {
            return Names.humanBytes(Long.parseLong(v));
        } catch (NumberFormatException e) {
            return "";
        }
    }

    /** Parses `du -sk` output (`<kb> <path>` per line). */
    static List<Item> parseDu(String output) {
        List<Item> out = new ArrayList<>();
        if (output == null) return out;
        for (String line : output.split("\\r?\\n")) {
            String[] f = line.trim().split("\\s+", 2);
            if (f.length < 2) continue;
            try {
                long kb = Long.parseLong(f[0]);
                out.add(new Item(f[1], kb * 1024L, 0));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    /** Parses hash output (`<hash>  <path>`), returning paths that share a digest. */
    static List<List<String>> duplicateGroups(String hashOutput) {
        java.util.Map<String, List<String>> byHash = new java.util.LinkedHashMap<>();
        if (hashOutput != null) {
            for (String line : hashOutput.split("\\r?\\n")) {
                String s = line.trim();
                if (s.isEmpty()) continue;
                String[] f = s.split("\\s+", 2);
                if (f.length < 2 || !f[0].matches("[0-9a-fA-F]{32,128}")) continue;
                List<String> paths = byHash.get(f[0].toLowerCase(java.util.Locale.US));
                if (paths == null) {
                    paths = new ArrayList<>();
                    byHash.put(f[0].toLowerCase(java.util.Locale.US), paths);
                }
                paths.add(f[1].trim());
            }
        }
        List<List<String>> out = new ArrayList<>();
        for (List<String> paths : byHash.values()) if (paths.size() > 1) out.add(paths);
        return out;
    }

    /** First entry of `tar -tzf` output is a valid single userdata image entry. */
    static String backupImageEntry(String listingHead) {
        if (listingHead == null) return "";
        String s = listingHead.trim();
        if (s.endsWith(".img") && !s.contains("/") && !s.contains("..")) return s;
        return "";
    }

    /** Shell snippet that removes unfinished transfers older than the given number of days. */
    static String pruneCommand(String stage, int days) {
        int d = Math.max(1, days);
        return "find " + stage + "/images " + stage + "/userdata " + stage + "/backups -maxdepth 1 "
                + "-type f -name '*.part' -mtime +" + (d - 1) + " -delete 2>/dev/null; "
                + "find " + stage + "/images " + stage + "/userdata " + stage + "/backups -maxdepth 1 "
                + "-type f -name '*.part' -size 0 -delete 2>/dev/null";
    }
}
