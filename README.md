# Redis-compatible server in Java

A learning-focused Redis-style key-value server implemented using Java networking, collections, and standard-library file I/O. The project explores what happens inside an in-memory data store rather than using Redis as a black box.

## Implemented features

| Area | Implementation |
|---|---|
| Networking | TCP server, persistent client connections, one thread per connection |
| Protocol | Length-based RESP2 request parsing and response encoding |
| Data store | In-memory map with string and list values, lazy key expiry |
| Lists | LPUSH, RPUSH, LRANGE, LLEN, LPOP (including count) |
| Transactions | MULTI, EXEC, DISCARD, queue-time validation and serialized execution |
| Replication | Primary/replica handshake, full snapshot synchronization, propagation of successful writes |
| Persistence | RDB snapshot reading and writing, manual SAVE, startup restoration |
| Diagnostics | PING, ECHO, INFO replication, CONFIG GET dir/dbfilename, KEYS * |

### Architecture

```mermaid
flowchart TD
    A[Client / RESP request] --> B[TCP server socket]
    B --> C[Per-client handler thread]
    C --> D[Length-based RESP parser]
    D --> E[Transaction queue or command dispatcher]
    E --> F[Shared execution lock]
    F --> G[In-memory key-value store]
    F --> H[RESP result]
    H --> C
    G --> I[RDB snapshot serializer]
    I --> J[(RDB file)]
    J --> K[RDB decoder on startup]
    K --> G
    F --> L[Replication stream]
    I --> L
    L --> M[Replica process / independent store]
```

Each client has its own connection and transaction state. Shared command execution is serialized to protect mutable list values and prevent interleaving during EXEC. The underlying map is a ConcurrentHashMap, and lists are represented by ArrayDeque. An entry contains a value and an optional absolute expiry timestamp.

A key gets removed lazily when an applicable command encounters an expired entry. Snapshots omit expired entries, and the loader ignores entries that expired before restoration. Data can be saved explicitly using SAVE; the file is written via a temporary file and then moved into place.

On replication, the primary sends a full RDB snapshot before streaming subsequent successful mutations over the existing TCP connection. A replicated transaction is grouped using MULTI and EXEC; PX expiry is converted into PXAT so the original absolute deadline is retained.

## Source layout

The server was initially implemented incrementally in one file and then refactored into focused Java classes. Command behavior and supported features are intentionally unchanged.

| File | Responsibility |
|---|---|
| Main.java | CLI options, startup, server socket, thread per connection |
| ServerState.java | Shared settings and the single execution lock |
| ClientHandler.java | Connected socket, RESP read loop, response writes |
| RespCodec.java | RESP request framing, parsing and handshake reply checks |
| CommandExecutor.java | Validation, dispatch, diagnostics and read-only replica policy |
| DataStore.java | Key/value map, expiry, strings and deque operations |
| Entry.java | Value and expiration timestamp |
| TransactionManager.java | One transaction queue per client, EXEC and DISCARD |
| ReplicationManager.java | Primary/replica synchronization and write propagation |
| RdbCodec.java | Binary snapshot serialization and decoding |
| PersistenceManager.java | On-disk snapshot replacement and loading |

See [the source migration map](docs/SOURCE_MAP.md) for the relationship to the original monolithic implementation. Shared state remains process-wide; the refactor intentionally does not change the concurrency model.

## Requirements

- Java 21 JDK (compiler required)
- Optional: Python 3 for local regression tests
- Optional: `redis-cli` for manual interaction

No external Java libraries are needed.

## Run locally

From the repository root (Windows PowerShell):

```powershell
./run.ps1 --port 6379
```

On Linux/macOS, use `./your_program.sh --port 6379` instead. Both launchers compile all Java files before starting. On Windows, if script execution is blocked, use `powershell -ExecutionPolicy Bypass -File .\run.ps1 --port 6379` (only affects that process), or compile directly with `javac -d build/classes src/main/java/*.java` and run `java -cp build/classes Main --port 6379`.

In another terminal (if redis-cli is installed):

```text
redis-cli -p 6379
PING
SET user Mohith
GET user
SET session active PX 10000
RPUSH orders first second third
LRANGE orders 0 -1
MULTI
SET status ready
GET status
EXEC
SAVE
```

To choose the persistence location:

```powershell
./run.ps1 --port 6379 --dir ./data --dbfilename dump.rdb
```

After SAVE, restart with the same directory and filename to restore the snapshot.

To run replication, start both processes in separate terminals with distinct persistence directories:

```powershell
./run.ps1 --port 6379 --dir ./primary-data
./run.ps1 --port 6380 --dir ./replica-data --replicaof "localhost 6379"
```

Write to port 6379 and read the replicated value from port 6380 after synchronization. Replication is asynchronous; there may be a delay before the replica sees a write.

## Local regression tests

```powershell
python tests/run_tests.py
```

The test runner first compiles every Java class and runs four direct Java unit-test groups (RESP, binary RDB lengths, data-store snapshot round-trip, and transaction isolation). It then uses only Python's standard library to start isolated temporary Java server processes on free local ports, and cleans them up afterward. The ten network regression groups check networking and protocol framing, malformed request isolation, expiry, lists and type errors, transactions, concurrent writers, RDB length boundaries, restart recovery, and replication. It does not require a redis-cli installation or a CodeCrafters subscription.

## Scope and known limitations

This is an educational subset, not a production Redis replacement or an implementation of the entire Redis protocol.

- Supports RESP2 arrays of UTF-8 bulk strings. Arbitrary binary-safe strings and other request formats are not supported.
- Implements selected Redis commands only. WATCH/UNWATCH (optimistic locking), blocking list operations, streams, Pub/Sub, WAIT, AOF and other data structures are outside this version's scope.
- RDB supports database 0, strings, plain lists, selected integer string encodings, and 6/14/32-bit length encodings. Other encodings (including LZF and modern compressed list encodings) are not supported. Written snapshots use a disabled (zero) checksum; the loader does not verify checksums.
- Persistence is manual snapshot saving, not automatic or continuous durability. Writes after the last successful SAVE may be lost on restart.
- Replication implements full synchronization and write propagation; it does not implement partial resynchronization, automatic reconnection or failover, or replica acknowledgment tracking. Reported replication metadata is simplified.
- A shared lock serializes execution; synchronous snapshot generation and slow replica writes can delay other clients. The thread-per-connection model is unbounded.
- No authentication, TLS, access control, or production resource management. Run only in a trusted local environment; do not expose the listening port publicly.

## Development

Built incrementally as a Java systems-programming learning project using CodeCrafters stages and additional local regression tests. The modular revision passed all four direct Java groups and all ten original local regression groups on Java 21. The official CodeCrafters tests have not been rerun for this refactored revision.
