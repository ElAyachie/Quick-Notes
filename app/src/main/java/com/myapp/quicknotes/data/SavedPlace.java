package com.myapp.quicknotes.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

import java.util.Locale;
import java.util.Objects;

// A place the user saved under a name of their own, such as Home or Work, so a location reminder
// can be set there with one tap. Only the spot is kept: how close counts as being there belongs to
// each reminder. A saved place can also act as a quiet zone that mutes nearby errand alerts while
// the user is there.
@Entity(tableName = "saved_places")
public class SavedPlace {
    @PrimaryKey(autoGenerate = true)
    private final long id;
    @NonNull
    private final String name;
    private final double latitude;
    private final double longitude;
    @ColumnInfo(name = "mute_nearby", defaultValue = "0")
    private final boolean muteNearby;

    public SavedPlace(long id, @NonNull String name, double latitude, double longitude,
                      boolean muteNearby) {
        this.id = id;
        this.name = name;
        this.latitude = latitude;
        this.longitude = longitude;
        this.muteNearby = muteNearby;
    }

    @Ignore
    public SavedPlace(long id, @NonNull String name, double latitude, double longitude) {
        this(id, name, latitude, longitude, isHomeName(name));
    }

    @Ignore
    public SavedPlace(@NonNull String name, double latitude, double longitude) {
        this(0, name, latitude, longitude, isHomeName(name));
    }

    public static boolean isHomeName(@NonNull String name) {
        return "home".equals(name.trim().toLowerCase(Locale.ROOT));
    }

    public SavedPlace renamed(@NonNull String newName) {
        return new SavedPlace(id, newName, latitude, longitude, muteNearby);
    }

    public SavedPlace withMuteNearby(boolean mute) {
        return new SavedPlace(id, name, latitude, longitude, mute);
    }

    public long getId() {
        return id;
    }

    @NonNull
    public String getName() {
        return name;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public boolean isMuteNearby() {
        return muteNearby;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SavedPlace)) return false;
        SavedPlace other = (SavedPlace) o;
        return id == other.id && name.equals(other.name) && latitude == other.latitude
                && longitude == other.longitude && muteNearby == other.muteNearby;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, latitude, longitude, muteNearby);
    }
}
