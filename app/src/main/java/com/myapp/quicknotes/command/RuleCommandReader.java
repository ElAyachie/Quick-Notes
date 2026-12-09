package com.myapp.quicknotes.command;

import androidx.annotation.Nullable;

import com.myapp.quicknotes.data.DaysOfWeek;
import com.myapp.quicknotes.data.PlaceTrigger;
import com.myapp.quicknotes.data.Repeat;
import com.myapp.quicknotes.data.TimeWindow;

import com.myapp.quicknotes.places.PlaceKinds;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Reads a request with patterns, on the phone, in English: how it opens ("set me a location
// reminder", "remind me", "note to self"), then when (SpokenTime), then where ("when I get to
// Walgreens", "when I leave work", "at Target"). What is left is the note. A place said with an
// arriving or leaving phrase wins over a time, since a reminder has one or the other. A kind of
// place said with "a", "any" or in the plural ("when I'm near a pharmacy", "when I pass any
// gift shop or mall", "near drugstores") means any place of that kind: a nearby reminder.
//
// It reads common phrasings, not every one; the screen shows what it understood before anything
// is saved.
public class RuleCommandReader implements CommandReader {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final String POLITE = "^(?:(?:hey|hi|ok|okay|so)[,!]?\\s+)?"
            + "(?:(?:please|can\\s+you|could\\s+you|would\\s+you|will\\s+you|i\\s+want\\s+you\\s+to|"
            + "i'?d\\s+like\\s+you\\s+to)\\s+)*(?:please\\s+)?";
    private static final Pattern SET_REMINDER = Pattern.compile(POLITE
            + "(?:set|create|make|add|give|schedule|put\\s+in|put)\\s+(?:(?:me|up|myself)\\s+)*"
            + "(?:an?\\s+|another\\s+)?(?:new\\s+)?(?:(location|place|time)(?:[- ]based)?\\s+)?"
            + "reminder(?:\\s+for\\s+me)?\\b[:,]?", FLAGS);
    private static final Pattern REMIND_ME = Pattern.compile(POLITE
            + "remind\\s+(?:me|us)\\b[:,]?", FLAGS);
    private static final Pattern NOTE = Pattern.compile(POLITE
            + "(?:(?:take|make|add|create|write|jot)\\s+(?:down\\s+)?(?:an?\\s+)?"
            + "(?:new\\s+|quick\\s+)?note|note\\s+to\\s+self|new\\s+note|note)\\b[:,]?", FLAGS);

    // A place runs up to whatever introduces the note ("to", "that", "remind me") or to the end.
    private static final String PLACE = "(.+?)(?=\\s+(?:to|so|that|because|about|remind|"
            + "and\\s+(?:remind|tell))\\b|\\s*[,;.!?]|$)";
    private static final String WHEN = "(when(?:ever)?|once|as\\s+soon\\s+as|every\\s+time|"
            + "each\\s+time|after|(?:the\\s+)?next\\s+time)\\s+(?:i|we)";
    private static final Pattern LEAVING = Pattern.compile("\\b" + WHEN
            + "(?:'m|'re|\\s+am|\\s+are)?\\s+(?:leave|leaving|exit|exiting|get\\s+out\\s+of|"
            + "head\\s+out\\s+of|walk\\s+out\\s+of|depart(?:\\s+from)?)\\s+(?:the\\s+|my\\s+)?"
            + PLACE, FLAGS);
    // "When I'm at", "when I get to", "once I arrive at", "when I get home". Being somewhere
    // needs a preposition ("when I'm hungry" is no place); getting somewhere doesn't, except
    // after words that make it something else ("get up", "get ready").
    private static final Pattern ARRIVING = Pattern.compile("\\b" + WHEN
            + "(?:(?:'m|'re|\\s+am|\\s+are)(?:\\s+back)?\\s+(?:at|in|near|by|close\\s+to|around)"
            + "|\\s+(?:get|arrive|reach|go|stop|pass|come|walk|drive|head|swing|make\\s+it|"
            + "pull\\s+up)(?!\\s+(?:up|off|out|ready|done|a\\s+chance|the\\s+chance|bored|tired|"
            + "hungry|sick|time|paid|there|a\\s+minute)\\b)(?:\\s+by)?(?:\\s+back)?"
            + "(?:\\s+(?:to|at|in|near|into|over\\s+to|past|up\\s+to|by))?)"
            + "\\s+(?:the\\s+|my\\s+)?" + PLACE, FLAGS);
    // After "location reminder": "for Walgreens to ...".
    private static final Pattern FOR_PLACE = Pattern.compile(
            "^\\s*(?:for|at|near|by)\\s+(?:the\\s+|my\\s+)?" + PLACE, FLAGS);
    // "Buy milk at Target". Only taken as a place when nothing else is: after "location
    // reminder", or when the place has a capital letter, as names do ("look at the report" is
    // not a place).
    private static final Pattern AT_PLACE = Pattern.compile(
            "\\b(?:at|near)\\s+(?:the\\s+)?" + PLACE, FLAGS);
    // "a gift shop or a mall", "any pharmacy, supermarket or bakery".
    private static final Pattern KIND_LIST_SEPARATOR = Pattern.compile(
            "\\s*(?:,\\s*(?:or\\s+)?|\\s+or\\s+)\\s*", FLAGS);
    // More of a list of kinds, after the place: ", a supermarket or a bakery".
    private static final Pattern MORE_KINDS = Pattern.compile("\\s*,\\s*(?:or\\s+|and\\s+)?"
            + PLACE, FLAGS);
    private static final Pattern ANY_ARTICLE =Pattern.compile("^(?:a|an|any|some)\\s+", FLAGS);
    private static final Pattern EVERY_VISIT = Pattern.compile(
            "\\b(?:every\\s+time|each\\s+time|every\\s+visit|whenever)\\b", FLAGS);

    private static final Pattern LEADING = Pattern.compile("^(?:\\s|[,:;-]|(?:to|that|about|"
            + "for|and|then|please|me\\s+to|me|remind\\s+me\\s+to|remind\\s+me|tell\\s+me\\s+to|"
            + "i\\s+(?:need|have|want|should|must|gotta|got)\\s+to|i\\s+need|"
            + "(?:we\\s+)?need\\s+to|have\\s+to)\\b)+", FLAGS);
    private static final Pattern TRAILING = Pattern.compile("(?:\\s|[,:;.!?-]|\\b(?:please|"
            + "thanks|thank\\s+you|for\\s+me|to|and|remind\\s+me)\\b)+$", FLAGS);

    private enum Hint {
        NONE,
        REMINDER,
        TIME,
        LOCATION,
        NOTE,
    }

    @Override
    public Command read(String request, long now, ZoneId zone) {
        String body = request.replaceAll("\\s+", " ").trim();
        Hint hint = Hint.NONE;
        Matcher head;
        if ((head = SET_REMINDER.matcher(body)).find()) {
            String kind = head.group(1);
            if (kind == null) {
                hint = Hint.REMINDER;
            } else {
                hint = kind.equalsIgnoreCase("time") ? Hint.TIME : Hint.LOCATION;
            }
        } else if ((head = REMIND_ME.matcher(body)).find()) {
            hint = Hint.REMINDER;
        } else if ((head = NOTE.matcher(body)).find()) {
            hint = Hint.NOTE;
        } else {
            head = null;
        }
        if (head != null) {
            body = body.substring(head.end());
        }
        if (hint == Hint.NOTE) {
            return new Command(Command.Kind.NOTE, task(body), null, null, PlaceTrigger.ARRIVING,
                    Repeat.NONE, DaysOfWeek.NONE);
        }

        // If the sentence names a place or nearby trigger, extract an optional time/day window
        // ("after 6pm", "on weekdays", "between 9am and 5pm") before SpokenTime strips those words.
        TimeWindow window = TimeWindow.NONE;
        if (hasPlaceCue(body, hint)) {
            SpokenWindow.Found foundWindow = SpokenWindow.find(body);
            if (!foundWindow.window.isEmpty()) {
                window = foundWindow.window;
                body = foundWindow.rest;
            }
        }

        SpokenTime.Found time = SpokenTime.find(body, now, zone);
        body = time.rest;

        String place = null;
        PlaceTrigger trigger = PlaceTrigger.ARRIVING;
        boolean everyVisit = false;
        Matcher m = find(LEAVING, body);
        if (m != null) {
            trigger = PlaceTrigger.LEAVING;
        } else {
            m = find(ARRIVING, body);
        }
        if (m != null) {
            String starter = m.group(1).toLowerCase(Locale.ROOT);
            everyVisit = starter.startsWith("every") || starter.startsWith("each")
                    || starter.equals("whenever");
        } else if (hint == Hint.LOCATION) {
            m = find(FOR_PLACE, body);
        }
        if (m == null && time.triggerAt == null) {
            Matcher at = find(AT_PLACE, body);
            if (at != null && (hint == Hint.LOCATION || looksLikeAName(at.group(1))
                    || !kindsSaid(at.group(1), true).isEmpty())) {
                m = at;
            }
        }
        List<String> kinds = new ArrayList<>();
        if (m != null) {
            place = placeName(m.group(m.groupCount()));
            int end = m.end();
            // Leaving any shop at all isn't something to be reminded of.
            if (place != null && trigger == PlaceTrigger.ARRIVING) {
                kinds.addAll(kindsSaid(place, true));
                // A place stops at a comma, but a list of kinds goes on past it: "a grocery
                // store, a supermarket or a bakery".
                Matcher more = MORE_KINDS.matcher(body);
                while (!kinds.isEmpty() && more.region(end, body.length()).lookingAt()) {
                    List<String> listed = kindsSaid(more.group(1), false);
                    if (listed.isEmpty()) {
                        break;
                    }
                    for (String kind : listed) {
                        if (!kinds.contains(kind)) {
                            kinds.add(kind);
                        }
                    }
                    end = more.end();
                }
            }
            body = body.substring(0, m.start()) + " " + body.substring(end);
        }
        Matcher visit = EVERY_VISIT.matcher(body);
        if (visit.find()) {
            everyVisit = true;
            body = body.substring(0, visit.start()) + " " + body.substring(visit.end());
        }
        String text = task(body);

        if (!kinds.isEmpty()) {
            return new Command(Command.Kind.NEARBY, text, null, null, PlaceTrigger.ARRIVING,
                    Repeat.NONE, DaysOfWeek.NONE, kinds, window);
        }
        if (place != null || hint == Hint.LOCATION) {
            return new Command(Command.Kind.LOCATION, text, null, place, trigger,
                    everyVisit ? Repeat.EVERY_ARRIVAL : Repeat.NONE, DaysOfWeek.NONE,
                    Collections.emptyList(), window);
        }
        if (time.triggerAt != null || hint == Hint.TIME || hint == Hint.REMINDER) {
            return new Command(Command.Kind.TIME, text, time.triggerAt, null,
                    PlaceTrigger.ARRIVING, time.repeat, time.repeatDays);
        }
        return new Command(Command.Kind.NOTE, text, null, null, PlaceTrigger.ARRIVING,
                Repeat.NONE, DaysOfWeek.NONE);
    }

    private static final Pattern CLOCK_START = Pattern.compile(
            "^\\d{1,2}(?::\\d{2})?(?:\\s*[ap]\\.?\\s?m\\.?|\\s*o'?\\s?clock)?\\b", FLAGS);

    private static boolean hasPlaceCue(String body, Hint hint) {
        if (hint == Hint.LOCATION || find(LEAVING, body) != null || find(ARRIVING, body) != null) {
            return true;
        }
        Matcher at = find(AT_PLACE, body);
        if (at != null) {
            String candidate = SpokenWindow.find(at.group(1)).rest;
            if (!CLOCK_START.matcher(candidate).find()
                    && (looksLikeAName(candidate) || !kindsSaid(candidate, true).isEmpty())) {
                return true;
            }
        }
        return false;
    }

    // The note's text: the words left over, without the joining words around them, starting
    // with a capital.
    static String task(String words) {
        String text = words.replaceAll("\\s+", " ").trim();
        text = LEADING.matcher(text).replaceFirst("");
        text = TRAILING.matcher(text).replaceFirst("").trim();
        if (text.isEmpty()) {
            return text;
        }
        return text.substring(0, 1).toUpperCase(Locale.getDefault()) + text.substring(1);
    }

    @Nullable
    private static Matcher find(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher : null;
    }

    @Nullable
    private static String placeName(String said) {
        String name = TRAILING.matcher(said.trim()).replaceFirst("").trim();
        return name.isEmpty() ? null : name;
    }

    // The kinds of place said as any place of them, or none. "A pharmacy", "any gift shop or
    // mall" and "drugstores" name kinds; "the pharmacy" or "Walgreens" is one place. Further on
    // in a list (`first` false), "bakery" is enough.
    static List<String> kindsSaid(String said, boolean first) {
        String phrase = placeName(said);
        if (phrase == null) {
            return Collections.emptyList();
        }
        boolean article = !first || ANY_ARTICLE.matcher(phrase).find();
        boolean allPlural = true;
        List<String> kinds = new ArrayList<>();
        for (String part : KIND_LIST_SEPARATOR.split(phrase)) {
            String words = ANY_ARTICLE.matcher(part.trim()).replaceFirst("");
            String kind = PlaceKinds.errandKindNamed(words);
            if (kind == null) {
                return Collections.emptyList();
            }
            allPlural &= !PlaceKinds.namesOf(kind).contains(words.toLowerCase(Locale.ROOT));
            if (!kinds.contains(kind)) {
                kinds.add(kind);
            }
        }
        return article || allPlural ? kinds : Collections.emptyList();
    }

    private static boolean looksLikeAName(String said) {
        for (String word : said.trim().split("\\s+")) {
            if (!word.isEmpty() && (Character.isUpperCase(word.charAt(0))
                    || Character.isDigit(word.charAt(0)))) {
                return true;
            }
        }
        return false;
    }
}
