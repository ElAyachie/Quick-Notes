package com.myapp.quicknotes.ui.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.Repeat;

import org.junit.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collections;

public class NoteReminderSuggestionsTest {
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final long NOW = ZonedDateTime.of(2026, 10, 27, 14, 0, 0, 0, NEW_YORK)
            .toInstant().toEpochMilli();

    @Test
    public void suggestsTimeAndNearbyKindsFromNoteText() {
        NoteReminderSuggestions.Result result = NoteReminderSuggestions.analyze(
                "Pick up prescription tomorrow at 9am", NOW, NEW_YORK, Collections.emptyList());
        assertNotNull(result.time);
        assertEquals(Repeat.NONE, result.time.repeat);
        assertNotNull(result.nearby);
        assertEquals(Collections.singletonList("pharmacy"), result.nearby.kinds);
    }

    @Test
    public void skipsSuggestionsAlreadyCoveredByActiveReminders() {
        NoteReminderSuggestions.Result initial = NoteReminderSuggestions.analyze(
                "Pick up prescription tomorrow at 9am", NOW, NEW_YORK, Collections.emptyList());
        assertNotNull(initial.time);
        assertNotNull(initial.nearby);

        Reminder existingTime = Reminder.atTime(1, initial.time.triggerAt, Repeat.NONE);
        Reminder existingNearby = Reminder.nearAny(1, Collections.singletonList("pharmacy"));

        NoteReminderSuggestions.Result after = NoteReminderSuggestions.analyze(
                "Pick up prescription tomorrow at 9am", NOW, NEW_YORK,
                java.util.Arrays.asList(existingTime, existingNearby));
        assertNull(after.time);
        assertNull(after.nearby);
    }

    @Test
    public void returnsEmptyForPlainTextWithoutTimesOrErrands() {
        NoteReminderSuggestions.Result result = NoteReminderSuggestions.analyze(
                "Ideas for the living room layout", NOW, NEW_YORK, Collections.emptyList());
        assertNull(result.time);
        assertNull(result.nearby);
    }
}
