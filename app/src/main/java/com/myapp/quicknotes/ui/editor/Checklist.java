package com.myapp.quicknotes.ui.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Parses and serializes Markdown-style interactive checklists stored inside a note's plain text
// content ("- [ ] Milk", "- [x] Eggs"). Plain lines stay plain text so prose and checklists
// coexist and remain searchable by existing word and meaning search.
public final class Checklist {
    private static final Pattern TASK_LINE = Pattern.compile("^\\s*[-*]\\s*\\[([ xX])]\\s?(.*)$");

    public static final class Line {
        public final boolean task;
        public final boolean checked;
        public final String text;

        public Line(boolean task, boolean checked, String text) {
            this.task = task;
            this.checked = checked;
            this.text = text;
        }

        public static Line task(boolean checked, String text) {
            return new Line(true, checked, text);
        }

        public static Line plain(String text) {
            return new Line(false, false, text);
        }

        public Line withChecked(boolean isChecked) {
            return new Line(task, isChecked, text);
        }

        public Line withText(String newText) {
            return new Line(task, checked, newText);
        }
    }

    private Checklist() {
    }

    public static List<Line> parse(String content) {
        List<Line> lines = new ArrayList<>();
        if (content == null || content.isEmpty()) {
            return lines;
        }
        String[] rawLines = content.split("\n", -1);
        for (String raw : rawLines) {
            Matcher m = TASK_LINE.matcher(raw);
            if (m.matches()) {
                boolean checked = !" ".equals(m.group(1));
                String text = m.group(2) != null ? m.group(2) : "";
                lines.add(Line.task(checked, text));
            } else {
                lines.add(Line.plain(raw));
            }
        }
        return lines;
    }

    public static String serialize(List<Line> lines) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            Line line = lines.get(i);
            if (line.task) {
                out.append(line.checked ? "- [x] " : "- [ ] ").append(line.text);
            } else {
                out.append(line.text);
            }
        }
        return out.toString();
    }

    public static boolean hasChecklist(String content) {
        for (Line line : parse(content)) {
            if (line.task) {
                return true;
            }
        }
        return false;
    }

    // Converts plain non-empty lines into unchecked checklist items, preserving existing items.
    // Blank content starts with one empty checklist item ready for typing.
    public static String convertTextToChecklist(String content) {
        if (content == null || content.trim().isEmpty()) {
            return "- [ ] ";
        }
        List<Line> converted = new ArrayList<>();
        for (Line line : parse(content)) {
            if (line.task) {
                converted.add(line);
            } else if (!line.text.trim().isEmpty()) {
                converted.add(Line.task(false, line.text.trim()));
            }
        }
        if (converted.isEmpty()) {
            converted.add(Line.task(false, ""));
        }
        return serialize(converted);
    }

    // True when the note contains at least one checklist item and every item is checked off.
    public static boolean allChecked(String content) {
        int tasks = 0;
        for (Line line : parse(content)) {
            if (line.task) {
                tasks++;
                if (!line.checked) {
                    return false;
                }
            }
        }
        return tasks > 0;
    }

    // Formats checklist markers with compact ballot boxes for note cards and previews.
    public static String previewText(String content) {
        if (content == null || content.isEmpty() || !hasChecklist(content)) {
            return content != null ? content : "";
        }
        StringBuilder out = new StringBuilder();
        List<Line> lines = parse(content);
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            Line line = lines.get(i);
            if (line.task) {
                out.append(line.checked ? "\u2611 " : "\u2610 ").append(line.text);
            } else {
                out.append(line.text);
            }
        }
        return out.toString();
    }
}
