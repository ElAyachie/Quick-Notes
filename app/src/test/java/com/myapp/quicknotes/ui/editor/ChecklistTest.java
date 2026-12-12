package com.myapp.quicknotes.ui.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class ChecklistTest {
    @Test
    public void parsesAndSerializesMixedLines() {
        String content = "Errands\n- [ ] Milk\n- [x] Eggs\n- [X] Bread";
        List<Checklist.Line> lines = Checklist.parse(content);
        assertEquals(4, lines.size());
        assertFalse(lines.get(0).task);
        assertEquals("Errands", lines.get(0).text);
        assertTrue(lines.get(1).task);
        assertFalse(lines.get(1).checked);
        assertEquals("Milk", lines.get(1).text);
        assertTrue(lines.get(2).task);
        assertTrue(lines.get(2).checked);
        assertTrue(lines.get(3).checked);
        assertEquals("Errands\n- [ ] Milk\n- [x] Eggs\n- [x] Bread", Checklist.serialize(lines));
    }

    @Test
    public void convertsPlainLinesToChecklist() {
        assertEquals("- [ ] Milk\n- [ ] Bread",
                Checklist.convertTextToChecklist("Milk\n\nBread"));
        assertEquals("- [ ] ", Checklist.convertTextToChecklist("   "));
    }

    @Test
    public void detectsWhenAllItemsAreChecked() {
        assertFalse(Checklist.allChecked("Just a plain note"));
        assertFalse(Checklist.allChecked("- [x] Milk\n- [ ] Eggs"));
        assertTrue(Checklist.allChecked("Header\n- [x] Milk\n- [x] Eggs"));
    }

    @Test
    public void previewTextFormatsCheckboxesNicely() {
        assertEquals("Plain note", Checklist.previewText("Plain note"));
        assertEquals("\u2610 Milk\n\u2611 Eggs",
                Checklist.previewText("- [ ] Milk\n- [x] Eggs"));
    }
}
