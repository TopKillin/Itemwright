package com.example.itemwright.item;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** When a skill of an item goes off. The item has to be in its slot, like a helmet on a head. */
public enum Trigger {
    /** Whoever has the item damaged something. */
    ATTACK,
    /** Whoever has the item took damage and survived. */
    HURT,
    /** Whoever has the item killed something. */
    KILL,
    /** A player right-clicked with it. */
    USE,
    /** A player reeled in someone who was on the hook of this fishing rod. */
    HOOK,
    /** It was eaten or drunk. */
    CONSUME,
    /** Again and again, every few seconds. */
    TIMER;

    public static final List<String> IDS = Arrays.stream(values()).map(Trigger::id).toList();

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
