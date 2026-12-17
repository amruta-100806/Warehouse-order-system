# Warehouse Order System (Java)

A small backend that takes orders, protects stock under concurrent load, and plans the picker's walk.

## Run it
You need JDK 17+ and Maven (IntelliJ IDEA includes Maven: open the folder, then run `ApiServer`).

    mvn test                      # 6 tests
    mvn compile exec:java         # starts http://localhost:8080

In a second terminal (on Windows PowerShell type `curl.exe`, not `curl`):

    curl -X POST -H "Idempotency-Key: a1" -d "BOOK:2,PHONE:1,MUG:3,LAMP:1" http://localhost:8080/orders
    curl http://localhost:8080/orders/1/route

## Files, in the order to read them
| File | What it does | What to learn |
|---|---|---|
| Database.java | 3 tables | primary and foreign keys, constraints |
| OrderService.java | places orders | transactions, rollback, race conditions |
| PickRoute.java | shortens the walk | greedy, 2-opt, time complexity |
| ApiServer.java | HTTP endpoints | REST, status codes, thread pools |
| WarehouseTest.java | proves it works | unit and concurrency tests |

## Interview questions to be able to answer
1. **Two people buy the last phone. What happens?** The `UPDATE ... WHERE stock >= ?` checks and subtracts in one statement and locks the row, so only one succeeds.
2. **Why not SELECT the stock, then UPDATE?** Another buyer can change it between the two.
3. **What is an idempotency key?** An id the client sends so a retry returns the first order. A UNIQUE column enforces it.
4. **Why sort the SKUs?** Two orders locking the same rows in opposite order can deadlock.
5. **Is the route optimal?** No. It is a heuristic. Exact search grows factorially.
6. **Complexity of the route code?** Nearest neighbour is O(n^2). Each 2-opt pass here is O(n^3), since it recomputes the length for every pair.
7. **How would you scale it?** A database server, several app instances, a queue for spikes, stock partitioned by warehouse.

## Limits (say these yourself if asked)
- One process and an embedded database, so it is not distributed.
- No login or HTTPS; it listens on your own machine only.
- The warehouse layout is a simplified model, and the test data is random.

## Practice changes (do at least two yourself)
- Add `DELETE /orders/{id}` that cancels an order and returns the stock, with a test.
- Add `GET /products`.
- Make 2-opt compute only the change in length, then time it before and after.
