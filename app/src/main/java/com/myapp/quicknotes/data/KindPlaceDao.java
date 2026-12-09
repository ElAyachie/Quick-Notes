package com.myapp.quicknotes.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.Collection;
import java.util.List;

// Places of the kinds nearby reminders wait for, and what those reminders did near them.
@Dao
public interface KindPlaceDao {
    @Query("SELECT * FROM kind_lookups WHERE tile IN (:tiles) AND kind IN (:kinds) "
            + "AND looked_up_at >= :freshSince")
    List<KindLookup> getLookups(Collection<String> tiles, Collection<String> kinds,
                                long freshSince);

    @Query("SELECT * FROM kind_places WHERE tile IN (:tiles) AND kind IN (:kinds)")
    List<KindPlace> getPlaces(Collection<String> tiles, Collection<String> kinds);

    @Query("SELECT * FROM kind_places WHERE kind IN (:kinds)")
    List<KindPlace> getPlacesForKinds(Collection<String> kinds);

    @Query("SELECT * FROM kind_places WHERE osm_id IN (:osmIds)")
    List<KindPlace> getPlacesByOsmId(Collection<String> osmIds);

    // Replacing a lookup deletes the places stored with it (the foreign key cascades).
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertLookups(List<KindLookup> lookups);

    @Insert
    void insertPlaces(List<KindPlace> places);

    // Stores what one request found, in place of anything found before for the same tiles and
    // kinds.
    @Transaction
    default void saveLookups(List<KindLookup> lookups, List<KindPlace> places) {
        insertLookups(lookups);
        insertPlaces(places);
    }

    // Forgets kinds no waiting reminder wants any more, and lookups old enough that the shops
    // may have changed; they are looked up again when needed.
    @Query("DELETE FROM kind_lookups "
            + "WHERE kind NOT IN (:kindsInUse) OR looked_up_at < :staleBefore")
    void deleteLookupsExcept(Collection<String> kindsInUse, long staleBefore);

    @Query("DELETE FROM kind_lookups")
    void deleteAllLookups();

    @Query("SELECT * FROM nearby_alerts WHERE reminder_id IN (:reminderIds)")
    List<NearbyAlert> getAlerts(Collection<Long> reminderIds);

    @Insert
    void insertAlerts(List<NearbyAlert> alerts);
}
