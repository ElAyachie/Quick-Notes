package com.myapp.quicknotes.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;

// One kind of place ("pharmacy") looked up from OpenStreetMap in one tile of the map (see
// places.Tiles). A lookup that found nothing still counts, so it isn't repeated. Nearby reminders
// are watched from what is stored here; the tiles around the user are looked up as they move.
@Entity(tableName = "kind_lookups", primaryKeys = {"tile", "kind"})
public class KindLookup {
    @NonNull
    private final String tile;
    @NonNull
    private final String kind;
    @ColumnInfo(name = "looked_up_at")
    private final long lookedUpAt;

    public KindLookup(@NonNull String tile, @NonNull String kind, long lookedUpAt) {
        this.tile = tile;
        this.kind = kind;
        this.lookedUpAt = lookedUpAt;
    }

    @NonNull
    public String getTile() {
        return tile;
    }

    @NonNull
    public String getKind() {
        return kind;
    }

    public long getLookedUpAt() {
        return lookedUpAt;
    }
}
