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
}
