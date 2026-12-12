package com.myapp.quicknotes.command;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.myapp.quicknotes.data.PlaceTrigger;
import com.myapp.quicknotes.data.Repeat;
import com.myapp.quicknotes.data.TimeWindow;

import java.util.Collections;
import java.util.List;

// What a spoken or typed request asks for: a note, and maybe a reminder of it at a time, at a
// place, or near any place of some kinds ("when I'm near a pharmacy"). A reminder whose time or place couldn't be read has it missing (null); the user then
// picks it.
public final class Command {
    public enum Kind {
        // Just a note.
        NOTE,
        TIME,
        LOCATION,
        NEARBY,
    }

    @NonNull
    public final Kind kind;
    // The note's text: what to be reminded of.
    @NonNull
    public final String text;
    // TIME: when, or null if no time was said.
    @Nullable
    public final Long triggerAt;
    // LOCATION: the place as said ("walgreens", "home"), or null if none was.
    @Nullable
    public final String place;
    @NonNull
    public final PlaceTrigger placeTrigger;
    // NONE, a time repeat, or EVERY_ARRIVAL for a place.
    @NonNull
    public final Repeat repeat;
    public final int repeatDays;
    // NEARBY: the kinds of place (PlaceKinds' words); empty otherwise.
    @NonNull
    public final List<String> kinds;
    // LOCATION or NEARBY: optional active time/day window (TimeWindow.NONE when unconstrained).
    @NonNull
    public final TimeWindow window;

    Command(@NonNull Kind kind, @NonNull String text, @Nullable Long triggerAt,
            @Nullable String place, @NonNull PlaceTrigger placeTrigger, @NonNull Repeat repeat,
            int repeatDays) {
        this(kind, text, triggerAt, place, placeTrigger, repeat, repeatDays,
                Collections.emptyList(), TimeWindow.NONE);
    }

    Command(@NonNull Kind kind, @NonNull String text, @Nullable Long triggerAt,
            @Nullable String place, @NonNull PlaceTrigger placeTrigger, @NonNull Repeat repeat,
            int repeatDays, @NonNull List<String> kinds) {
        this(kind, text, triggerAt, place, placeTrigger, repeat, repeatDays, kinds,
                TimeWindow.NONE);
    }

    Command(@NonNull Kind kind, @NonNull String text, @Nullable Long triggerAt,
            @Nullable String place, @NonNull PlaceTrigger placeTrigger, @NonNull Repeat repeat,
            int repeatDays, @NonNull List<String> kinds, @NonNull TimeWindow window) {
        this.kind = kind;
        this.text = text;
        this.triggerAt = triggerAt;
        this.place = place;
        this.placeTrigger = placeTrigger;
        this.repeat = repeat;
        this.repeatDays = repeatDays;
        this.kinds = kinds;
        this.window = window;
    }

    @NonNull
    @Override
    public String toString() {
        return kind + " \"" + text + "\" at=" + triggerAt + " place=" + place + " "
                + placeTrigger + " " + repeat + " " + repeatDays + " kinds=" + kinds
                + " window=" + window.startMin + ".." + window.endMin + "/" + window.daysMask;
    }
}
