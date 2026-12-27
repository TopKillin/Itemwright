package com.example.itemwright.config;

import java.util.ArrayList;
import java.util.List;

/**
 * Collects every mistake found while reading the item files, so they can all be shown at once
 * instead of stopping at the first one.
 */
public final class Problems {
    /** One mistake. {@code blocking} means the item it belongs to can't be loaded. */
    public record Problem(String file, int line, String where, String message, boolean blocking) {
        @Override
        public String toString() {
            if (file.isEmpty()) return message; // from another mod, which already says where it is
            String place = file + (line > 0 ? " line " + line : "");
            return place + (where.isEmpty() ? "" : " (" + where + ")") + ": " + message;
        }
    }

    private final List<Problem> list = new ArrayList<>();

    public void error(String file, int line, String where, String message) {
        list.add(new Problem(file, line, where, message, true));
    }

    public void warn(String file, int line, String where, String message) {
        list.add(new Problem(file, line, where, message, false));
    }

    /** A problem that another mod found, with the place already in the text. */
    public void add(String text, boolean blocking) { list.add(new Problem("", 0, "", text, blocking)); }

    public List<Problem> all() { return List.copyOf(list); }

    public boolean isEmpty() { return list.isEmpty(); }

    /** How many blocking problems so far. Compare before and after reading an item to see if it was fine. */
    public long errorCount() { return list.stream().filter(Problem::blocking).count(); }
}
