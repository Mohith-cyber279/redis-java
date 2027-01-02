# Source migration map

The December handbook uses original Main.java line numbers. Those snippets are still valid for learning the algorithm. In the January refactor, look up the same logic by class and method below. All files are under `src/main/java/`.

| Original Main.java lines | New Java file | Method or field |
|---|---|---|
| 14-22 | `Entry.java` | Entry |
| 24 | `DataStore.java` | store |
| 25-30, 213 | `ServerState.java` | configuration, executionLock |
| 31-36, 214-215 | `ReplicationManager.java` | replicationId, replicationOffset, replicaOutputs |
| 37-38 | `RespCodec.java` | MAX_BULK_BYTES, MAX_COMMAND_ITEMS |
| 40-100 | `Main.java` | main |
| 101-183 | `ReplicationManager.java` | connectToMaster |
| 185-211 | `RespCodec.java` | sendCommand, expectReply |
| 217-271 | `ReplicationManager.java` | isWriteCommand, replicationMutation, propagateBatch, propagateIfNeeded |
| 273-280 | `CommandExecutor.java` | executeClientCommand |
| 282-301, 404-409 | `ClientHandler.java` | handleClient |
| 286-288, 332-403 | `TransactionManager.java` | fields, isActive, execute |
| 303-330 | `ReplicationManager.java` | serveReplica |
| 411-430 | `CommandExecutor.java` | validateCommand |
| 432-458 | `CommandExecutor.java` | executeCommand, ping, echo |
| 460-504 | `CommandExecutor.java` | info, config |
| 506-551 | `DataStore.java` | keys |
| 553-565 | `CommandExecutor.java` | save |
| 567-605 | `DataStore.java` | set |
| 607-639 | `DataStore.java` | get |
| 641-691 | `DataStore.java` | push |
| 693-797 | `DataStore.java` | range |
| 799-834 | `DataStore.java` | length |
| 836-942 | `DataStore.java` | pop |
| 944-948 | `CommandExecutor.java` | executeCommand |
| 950-1039 | `RespCodec.java` | parseRESP, parseLength, readLine |
| 1040-1190 | `RdbCodec.java` | readRdbHeader, readRdbByte, readRdbLength, readRdbString, readLittleEndian |
| 1192-1310 | `RdbCodec.java` | decodeRdb |
| 1312-1400 | `RdbCodec.java` | writeRdbLength, writeRdbString, writeRdbExpiry, createRdbSnapshot |
| 1402-1441 | `PersistenceManager.java` | saveRdb, loadRdb |

## What changed?

- Command branches are now named methods; the dispatcher selects a method.
- Each client owns a TransactionManager instance rather than keeping transaction locals directly inside the handler.
- PSYNC transmission was extracted to ReplicationManager.serveReplica.
- Shared state is still protected by exactly one executionLock; no change to the concurrency guarantees.
- RDB helper functions and file operations retain the original implementation. References to moved methods and fields use their owning class.
- A couple of fields that are never reassigned are final; the transaction queue is private. No new Redis commands were added.
- Multi-file compilation replaces single-file Java source execution. See the README for launch commands.
