package com.myapp.quicknotes.places;

import androidx.annotation.WorkerThread;

import com.myapp.quicknotes.data.KindLookup;
import com.myapp.quicknotes.data.KindPlace;
import com.myapp.quicknotes.data.KindPlaceDao;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

// The places of the kinds nearby reminders wait for, tile by tile: looked up from OpenStreetMap
// the first time a tile is needed and kept a month, after which shops may have opened or closed.
// Called from the background (see reminders.NearbyWatcher).
public class KindPlacesRepository {
    static final long FRESH_MILLIS = TimeUnit.DAYS.toMillis(30);

    private final KindPlaceDao dao;
    private final OverpassClient client;

    public KindPlacesRepository(KindPlaceDao dao, OverpassClient client) {
        this.dao = dao;
        this.client = client;
    }

    // Whether every kind has been looked up recently in every tile.
    @WorkerThread
    public boolean hasAll(Collection<String> tiles, Collection<String> kinds) {
        return missingTiles(tiles, kinds).isEmpty();
    }

    // Looks up the tiles where some kind is missing or old, in one request. Returns false when
    // the servers couldn't be reached; what was stored before stays.
    @WorkerThread
    public boolean lookUpMissing(Collection<String> tiles, Collection<String> kinds) {
        Set<String> missing = missingTiles(tiles, kinds);
        if (missing.isEmpty()) {
            return true;
        }
        List<KindPlace> found = client.placesOfKinds(missing, kinds);
        if (found == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        List<KindLookup> lookups = new ArrayList<>();
        for (String tile : missing) {
            for (String kind : kinds) {
                lookups.add(new KindLookup(tile, kind, now));
            }
        }
        dao.saveLookups(lookups, found);
        return true;
    }

    @WorkerThread
    public List<KindPlace> placesIn(Collection<String> tiles, Collection<String> kinds) {
        return dao.getPlaces(tiles, kinds);
    }

    @WorkerThread
    public List<KindPlace> allPlacesFor(Collection<String> kinds) {
        return kinds.isEmpty() ? new ArrayList<>() : dao.getPlacesForKinds(kinds);
    }

    @WorkerThread
    public List<KindPlace> placesByOsmId(Collection<String> osmIds) {
        return dao.getPlacesByOsmId(osmIds);
    }

    @WorkerThread
    public List<com.myapp.quicknotes.data.NearbyAlert> alertsFor(Collection<Long> reminderIds) {
        return reminderIds.isEmpty() ? new ArrayList<>() : dao.getAlerts(reminderIds);
    }

    // Drops kinds no waiting reminder wants, and lookups too old to trust.
    @WorkerThread
    public void forgetAllBut(Collection<String> kindsInUse) {
        if (kindsInUse.isEmpty()) {
            dao.deleteAllLookups();
        } else {
            dao.deleteLookupsExcept(kindsInUse, System.currentTimeMillis() - FRESH_MILLIS);
        }
    }

    private Set<String> missingTiles(Collection<String> tiles, Collection<String> kinds) {
        Set<String> have = new HashSet<>();
        for (KindLookup lookup : dao.getLookups(tiles, kinds,
                System.currentTimeMillis() - FRESH_MILLIS)) {
            have.add(lookup.getTile() + "|" + lookup.getKind());
        }
        Set<String> missing = new LinkedHashSet<>();
        for (String tile : tiles) {
            for (String kind : kinds) {
                if (!have.contains(tile + "|" + kind)) {
                    missing.add(tile);
                }
            }
        }
        return missing;
    }
}
