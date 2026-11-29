package com.myapp.quicknotes.places;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// The kinds of place a note's errand could be done at, ticked in advance when the user sets a
// nearby reminder: "pick up the prescription" suggests a pharmacy, "gift for Sara" a gift shop or
// department store. Only a suggestion, which the user confirms or changes; nothing fires on a
// guess. Unlike PlaceKinds' other names, these words are things one goes to a place for.
public final class ErrandGuess {
    // Words, as a whole or with a plural ending, → kinds, in the order they are suggested.
    private static final Map<String, List<String>> NEEDS = new LinkedHashMap<>();

    static {
        need("prescription", "pharmacy");
        need("medicine", "pharmacy");
        need("pill", "pharmacy");
        need("vitamin", "pharmacy");
        need("gift", "gift shop", "department store", "mall");
        need("present", "gift shop", "department store", "mall");
        need("birthday", "gift shop", "department store");
        need("toy", "toy shop");
        need("flower", "florist");
        need("bouquet", "florist");
        need("milk", "supermarket", "grocery store", "convenience store");
        need("bread", "bakery", "supermarket", "grocery store");
        need("eggs", "supermarket", "grocery store");
        need("groceries", "supermarket", "grocery store");
        need("cake", "bakery");
        need("meat", "butcher", "supermarket");
        need("book", "bookshop");
        need("stamps", "post office");
        need("parcel", "post office");
        need("package", "post office");
        need("mail", "post office");
        need("cash", "cash machine", "bank");
        need("deposit", "bank");
        need("cheque", "bank");
        need("gas", "gas station");
        need("fuel", "gas station");
        need("petrol", "gas station");
        need("charge the car", "charging station");
        need("screw", "hardware store");
        need("paint", "hardware store");
        need("tools", "hardware store");
        need("light bulb", "hardware store");
        need("battery", "hardware store", "electronics shop");
        need("batteries", "hardware store", "electronics shop");
        need("charger", "electronics shop", "phone shop");
        need("cable", "electronics shop");
        need("dog food", "pet shop");
        need("cat food", "pet shop");
        need("shirt", "clothes shop", "department store");
        need("jacket", "clothes shop", "department store");
        need("shoes", "shoe shop");
        need("wine", "wine shop", "liquor store");
        need("beer", "liquor store");
        need("candy", "sweet shop");
        need("chocolate", "sweet shop");
        need("dry cleaning", "dry cleaner");
        need("laundry", "laundromat");
        need("glasses", "optician");
        need("plant", "garden centre");
        need("notebook", "stationery shop");
        need("pen", "stationery shop");
        need("library book", "library");
        need("coffee", "café");
    }

    private ErrandGuess() {
    }

    // The kinds suggested by the note's words, best first: kinds the note names ("pharmacy"),
    // then kinds its errand suggests.
    public static List<String> kindsFor(String noteText) {
        String text = " " + noteText.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}']+", " ")
                + " ";
        List<String> kinds = new ArrayList<>();
        for (String kind : PlaceKinds.errandKinds()) {
            for (String name : PlaceKinds.namesOf(kind)) {
                if (containsWords(text, name) || containsWords(text, name + "s")) {
                    addOnce(kinds, kind);
                }
            }
        }
        for (Map.Entry<String, List<String>> need : NEEDS.entrySet()) {
            if (containsWords(text, need.getKey()) || containsWords(text, need.getKey() + "s")
                    || containsWords(text, need.getKey() + "es")) {
                for (String kind : need.getValue()) {
                    addOnce(kinds, kind);
                }
            }
        }
        return kinds;
    }

    private static boolean containsWords(String text, String words) {
        return text.contains(" " + words + " ");
    }

    private static void addOnce(List<String> kinds, String kind) {
        if (!kinds.contains(kind)) {
            kinds.add(kind);
        }
    }

    private static void need(String word, String... kinds) {
        NEEDS.put(word, Arrays.asList(kinds));
    }
}
