package com.gsiboot;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Guest slots: a named pointer to a system image and its own userdata partition, plus an
 * optional compressed snapshot of that userdata. Slots are stored as JSON in the app
 * preferences; the actual files live in the image store so the Storage manager can show
 * and prune them like any other image/userdata file.
 */
final class GuestSlots {
    static final String KEY = "guestSlots";

    private GuestSlots() {}

    static final class Slot {
        String name = "";
        String image = "";
        String udata = "";
        long created;
        long lastUsed;
        long snapshot;

        Slot copy() {
            Slot s = new Slot();
            s.name = name;
            s.image = image;
            s.udata = udata;
            s.created = created;
            s.lastUsed = lastUsed;
            s.snapshot = snapshot;
            return s;
        }

        boolean hasSnapshot() { return snapshot > 0; }
    }

    static String safeName(String name) {
        return Names.clean(name == null ? "" : name);
    }

    static String udataName(String slotName) {
        return "slot-" + safeName(slotName);
    }

    static String dir(String stage, String slotName) {
        return stage + "/slots/" + safeName(slotName);
    }

    static String snapshotPath(String stage, String slotName) {
        return dir(stage, slotName) + "/snapshot.tgz";
    }

    static List<Slot> decode(String json) {
        List<Slot> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json == null ? "[]" : json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Slot s = new Slot();
                s.name = o.optString("name", "");
                if (s.name.isEmpty()) continue;
                s.image = o.optString("image", "");
                s.udata = o.optString("udata", "");
                s.created = o.optLong("created", 0);
                s.lastUsed = o.optLong("lastUsed", 0);
                s.snapshot = o.optLong("snapshot", 0);
                out.add(s);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static String encode(List<Slot> list) {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (Slot s : list) {
                if (s == null || s.name == null || s.name.isEmpty()) continue;
                try {
                    JSONObject o = new JSONObject();
                    o.put("name", s.name);
                    o.put("image", s.image == null ? "" : s.image);
                    o.put("udata", s.udata == null ? "" : s.udata);
                    o.put("created", s.created);
                    o.put("lastUsed", s.lastUsed);
                    o.put("snapshot", s.snapshot);
                    arr.put(o);
                } catch (Exception ignored) {
                }
            }
        }
        return arr.toString();
    }

    static Slot find(List<Slot> list, String name) {
        if (list == null || name == null) return null;
        for (Slot s : list) if (name.equals(s.name)) return s;
        return null;
    }

    /** Inserts or replaces the slot with the same name. */
    static void upsert(List<Slot> list, Slot slot) {
        if (list == null || slot == null || slot.name == null || slot.name.isEmpty()) return;
        slot.name = slot.name.trim();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equals(slot.name)) {
                list.set(i, slot.copy());
                return;
            }
        }
        list.add(slot.copy());
    }

    static boolean remove(List<Slot> list, String name) {
        if (list == null || name == null) return false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).name.equals(name)) {
                list.remove(i);
                return true;
            }
        }
        return false;
    }

    static String summary(Slot s, long usageKb) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append(s.image.isEmpty() ? "no image" : s.image);
        if (!s.udata.isEmpty()) sb.append(" · ").append(s.udata);
        if (usageKb > 0) sb.append(" · ").append(Names.humanBytes(usageKb * 1024L));
        if (s.hasSnapshot()) sb.append(" · snapshot saved");
        return sb.toString();
    }
}
