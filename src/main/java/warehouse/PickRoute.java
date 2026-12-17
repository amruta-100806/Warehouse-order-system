package warehouse;

import java.util.*;

/**
 * Orders the shelves a picker visits. Finding the best order is the Travelling Salesman
 * Problem, so we use a heuristic: nearest neighbour, then 2-opt improvement.
 * Layout: parallel aisles, joined by a cross-aisle at the front (shelf 0) and the back.
 */
public class PickRoute {
    public record Spot(String sku, int aisle, int shelf) {}

    public static final int AISLE_LENGTH = 20;
    public static final int AISLE_GAP = 3;
    private static final Spot DOOR = new Spot("DOOR", 0, 0);

    public static int distance(Spot a, Spot b) {
        if (a.aisle() == b.aisle()) return Math.abs(a.shelf() - b.shelf());
        int viaFront = a.shelf() + b.shelf();
        int viaBack = (AISLE_LENGTH - a.shelf()) + (AISLE_LENGTH - b.shelf());
        return Math.abs(a.aisle() - b.aisle()) * AISLE_GAP + Math.min(viaFront, viaBack);
    }

    /** Total walk: door, every spot in order, back to the door. */
    public static int length(List<Spot> route) {
        int total = 0;
        Spot here = DOOR;
        for (Spot next : route) {
            total += distance(here, next);
            here = next;
        }
        return total + distance(here, DOOR);
    }

    public static List<Spot> optimise(List<Spot> spots) {
        return twoOpt(nearestNeighbour(spots));
    }

    static List<Spot> nearestNeighbour(List<Spot> spots) {
        List<Spot> left = new ArrayList<>(spots);
        List<Spot> route = new ArrayList<>();
        Spot here = DOOR;
        while (!left.isEmpty()) {
            Spot from = here;
            here = Collections.min(left, Comparator.comparingInt(s -> distance(from, s)));
            left.remove(here);
            route.add(here);
        }
        return route;
    }

    /** Keep reversing segments of the route while that makes it shorter. */
    static List<Spot> twoOpt(List<Spot> start) {
        List<Spot> route = new ArrayList<>(start);
        boolean improved = true;
        while (improved) {
            improved = false;
            for (int i = 0; i < route.size() - 1; i++) {
                for (int j = i + 1; j < route.size(); j++) {
                    int before = length(route);
                    Collections.reverse(route.subList(i, j + 1));
                    if (length(route) < before) improved = true;
                    else Collections.reverse(route.subList(i, j + 1));
                }
            }
        }
        return route;
    }
}
