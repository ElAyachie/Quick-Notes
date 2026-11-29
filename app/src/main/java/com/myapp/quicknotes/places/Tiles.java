package com.myapp.quicknotes.places;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// A fixed grid over the map, so places of a kind are looked up once per square and kept, and
// driving back through an area costs nothing. A tile is 0.05° on each side: about 5.5 km north to
// south, and 4 km east to west at New York's latitude. The grid doesn't wrap around at 180°
// longitude, which only matters in the middle of the Pacific.
public final class Tiles {
    static final double SIZE_DEGREES = 0.05;

    private Tiles() {
    }

    // The tile a point lies in, as "row,column".
    public static String of(double latitude, double longitude) {
        return key(row(latitude), column(longitude));
    }

    // The tile a point lies in and the eight around it. However the point lies within its own
    // tile, everything within one tile's width of it is covered.
    public static List<String> around(double latitude, double longitude) {
        int row = row(latitude);
        int column = column(longitude);
        List<String> tiles = new ArrayList<>();
        for (int dRow = -1; dRow <= 1; dRow++) {
            for (int dColumn = -1; dColumn <= 1; dColumn++) {
                tiles.add(key(row + dRow, column + dColumn));
            }
        }
        return tiles;
    }

    // South, west, north and east edges of a tile, in degrees.
    public static double[] bounds(String tile) {
        String[] parts = tile.split(",");
        int row = Integer.parseInt(parts[0]);
        int column = Integer.parseInt(parts[1]);
        return new double[]{row * SIZE_DEGREES, column * SIZE_DEGREES,
                (row + 1) * SIZE_DEGREES, (column + 1) * SIZE_DEGREES};
    }

    private static int row(double latitude) {
        return (int) Math.floor(latitude / SIZE_DEGREES);
    }

    private static int column(double longitude) {
        return (int) Math.floor(longitude / SIZE_DEGREES);
    }

    private static String key(int row, int column) {
        return String.format(Locale.US, "%d,%d", row, column);
    }
}
