package com.myapp.quicknotes.reminders;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ReminderHealthTest {
    @Test
    public void noBannerWhenNoWaitingReminders() {
        assertNull(ReminderHealth.evaluate(false, false, false, false, false, false, false));
    }

    @Test
    public void reportsHighestPriorityBlockingIssue() {
        assertEquals(ReminderHealth.Issue.NOTIFICATIONS_OFF,
                ReminderHealth.evaluate(true, true, true, false, false, false, false));
        assertEquals(ReminderHealth.Issue.LOCATION_OFF,
                ReminderHealth.evaluate(true, true, true, true, false, false, false));
        assertEquals(ReminderHealth.Issue.LOCATION_PERMISSION_MISSING,
                ReminderHealth.evaluate(true, true, true, true, true, false, false));
        assertEquals(ReminderHealth.Issue.EXACT_ALARMS_OFF,
                ReminderHealth.evaluate(true, true, true, true, true, true, false));
        assertNull(ReminderHealth.evaluate(true, true, true, true, true, true, true));
    }

    @Test
    public void ignoresLocationIssuesWhenOnlyTimeRemindersWait() {
        assertNull(ReminderHealth.evaluate(true, true, false, true, false, false, true));
    }

    @Test
    public void ignoresExactAlarmIssueWhenOnlyLocationRemindersWait() {
        assertNull(ReminderHealth.evaluate(true, false, true, true, true, true, false));
    }
}
