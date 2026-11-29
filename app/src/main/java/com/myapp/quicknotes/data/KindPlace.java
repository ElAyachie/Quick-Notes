package com.myapp.quicknotes.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.Objects;

// A place of one kind found in one tile of the map: a pharmacy, a gift shop. A nearby reminder
// can fire near it. A place that is two kinds at once (a supermarket with a pharmacy counter) is
// stored once for each.
@Entity(
        tableName = "kind_places",
        foreignKeys = @ForeignKey(
                entity = KindLookup.class,
                parentColumns = {"tile", "kind"},
                childColumns = {"tile", "kind"},
                onDelete = ForeignKey.CASCADE),
        indices = {@Index({"tile", "kind"}), @Index("osm_id")})
public class KindPlace {
    @PrimaryKey(autoGenerate = true)
    private final long id;
    @NonNull
    private final String tile;
    @NonNull
    private final String kind;
    // OpenStreetMap's id for it ("n123" for a node, "w45" for a way, "r6" for a relation). Stays
    // the same when the tile is looked up again, so what the user said about the place sticks.
    @ColumnInfo(name = "osm_id")
    @NonNull
    private final String osmId;
    // Its name or brand; null for an unnamed one, which is then called by its kind.
    @Nullable
    private final String name;
    private final double latitude;
    private final double longitude;
    // As OpenStreetMap writes them ("Mo-Sa 09:00-21:00; Su 10:00-18:00"); null when unknown.
    @ColumnInfo(name = "opening_hours")
    @Nullable
    private final String openingHours;

    public KindPlace(long id, @NonNull String tile, @NonNull String kind, @NonNull String osmId,
                     @Nullable String name, double latitude, double longitude,
                     @Nullable String openingHours) {
        this.id = id;
        this.tile = tile;
        this.kind = kind;
        this.osmId = osmId;
        this.name = name;
        this.latitude = latitude;
        this.longitude = longitude;
        this.openingHours = openingHours;
    }

    public long getId() {
        return id;
    }

    @NonNull
    public String getTile() {
        return tile;
    }

    @NonNull
    public String getKind() {
        return kind;
    }

    @NonNull
    public String getOsmId() {
        return osmId;
    }

    @Nullable
    public String getName() {
        return name;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    @Nullable
    public String getOpeningHours() {
        return openingHours;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof KindPlace)) return false;
        KindPlace other = (KindPlace) o;
        return id == other.id
                && Double.compare(latitude, other.latitude) == 0
                && Double.compare(longitude, other.longitude) == 0
                && tile.equals(other.tile)
                && kind.equals(other.kind)
                && osmId.equals(other.osmId)
                && Objects.equals(name, other.name)
                && Objects.equals(openingHours, other.openingHours);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, tile, kind, osmId, name, latitude, longitude, openingHours);
    }
}
