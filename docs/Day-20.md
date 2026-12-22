# Day 20 - Command Propagation

## Concepts Learned
- Replica registration after initial synchronization.
- Propagation of successful write commands.
- Maintaining execution and propagation order.
- Handling disconnected replicas.
- Thread-safe replica collections.

## Implementation
- Added CopyOnWriteArrayList to store replica OutputStreams.
- Registered replicas after PSYNC snapshot transfer.
- Reused sendCommand() for RESP command propagation.
- Propagated successful mutations under executionLock.
- Added propagation during EXEC.
- Removed disconnected replicas from the registry.

## Analogy
Emma maintains the primary relationship diary.
Chloe, Sophie and Bella receive subsequent changes.
Reading the diary does not require propagation.
Updates must arrive in the correct order.
Chloe disconnecting must not interrupt the other replicas.

## Workflow
Receive command
    -> Acquire execution lock
    -> Execute locally
    -> Check for successful mutation
    -> Propagate to registered replicas
    -> Release lock
    -> Return response

## Toolkit
| Situation | What to look out for |
|---|---|
| Shared replica collection | Thread-safe collection |
| Sending network data | IOException |
| Failed replica connection | Remove from registry |
| Concurrent writes | Execution and propagation ordering |
| Read-only command | No propagation |
| Failed write command | No propagation |
| Snapshot and registration | Prevent synchronization gaps |

## Current Limitations
- Replica-side command execution pending.
- Transaction atomicity across replicas pending.
- Replication offset tracking pending.
- Precise expiry synchronization pending.
- Actual snapshot restoration pending.
- Slow replica connections may delay other clients.

## Progress
Primary-side command propagation implemented.
CodeCrafters submission successful.
