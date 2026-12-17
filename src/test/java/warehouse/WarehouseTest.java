package warehouse;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;

class WarehouseTest {
    private OrderService orders;

    @BeforeEach
    void setUp() throws Exception {
        Database db = new Database("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        db.addProduct("BOOK", 10, 1, 5);
        db.addProduct("PHONE", 1, 3, 12);
        orders = new OrderService(db);
    }

    @Test
    void hundredBuyersCannotOversellTenBooks() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(20);
        List<Callable<Boolean>> buyers = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            String key = "buyer-" + i;
            buyers.add(() -> {
                try {
                    orders.placeOrder(key, Map.of("BOOK", 1));
                    return true;
                } catch (OrderService.OutOfStockException e) {
                    return false;
                }
            });
        }
        int sold = 0;
        for (Future<Boolean> f : pool.invokeAll(buyers)) if (f.get()) sold++;
        pool.shutdown();
        assertEquals(10, sold);
        assertEquals(0, orders.stockOf("BOOK"));
    }

    @Test
    void failedOrderChangesNothing() throws Exception {
        assertThrows(OrderService.OutOfStockException.class,
                () -> orders.placeOrder("k1", Map.of("BOOK", 2, "PHONE", 5)));
        assertEquals(10, orders.stockOf("BOOK"));
        assertEquals(1, orders.stockOf("PHONE"));
    }

    @Test
    void simultaneousRetriesCreateOneOrder() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(10);
        Callable<Long> send = () -> orders.placeOrder("same-key", Map.of("BOOK", 3));
        Set<Long> ids = new HashSet<>();
        for (Future<Long> f : pool.invokeAll(Collections.nCopies(30, send))) ids.add(f.get());
        pool.shutdown();
        assertEquals(1, ids.size());
        assertEquals(7, orders.stockOf("BOOK"));
    }

    @Test
    void keyCannotBeReusedForDifferentItems() throws Exception {
        orders.placeOrder("k1", Map.of("BOOK", 1));
        assertThrows(OrderService.KeyReusedException.class,
                () -> orders.placeOrder("k1", Map.of("BOOK", 2)));
    }

    @Test
    void negativeQuantityIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> orders.placeOrder("k1", Map.of("BOOK", -5)));
    }

    @Test
    void optimisedRouteIsShorterOnAverage() {
        Random random = new Random(42);
        double original = 0, optimised = 0;
        for (int trial = 0; trial < 1000; trial++) {
            List<PickRoute.Spot> spots = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                spots.add(new PickRoute.Spot("S" + i, random.nextInt(10), random.nextInt(21)));
            }
            List<PickRoute.Spot> route = PickRoute.optimise(spots);
            assertEquals(new HashSet<>(spots), new HashSet<>(route));
            int a = PickRoute.length(spots), b = PickRoute.length(route);
            // 2-opt must never make the nearest-neighbour route longer.
            assertTrue(b <= PickRoute.length(PickRoute.nearestNeighbour(spots)));
            original += a;
            optimised += b;
        }
        assertTrue(optimised < original);
        System.out.printf("Average walk reduced by %.1f%% over 1000 random orders%n",
                100 * (1 - optimised / original));
    }
}
