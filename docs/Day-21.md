# Day 21 - Replica-Side Command Execution

## Concepts Learned
- Receiving propagated commands through a persistent TCP connection.
- Reusing the existing RESP parser and command executor.
- Independent memory and execution locks across server processes.
- Preventing replication feedback loops.
- Ordinary client responses versus replication communication.
- Asynchronous replication and replica lag.

## Implementation
- Replaced the byte-discarding placeholder in connectToMaster().
- Parse incoming replication commands using parseRESP().
- Execute received commands under the replica's local executionLock.
- Do not return ordinary command responses or propagate commands back.

## Workflow
Primary executes -> Propagates -> Replica parses -> Acquires local lock -> Executes locally.

## Analogy
Emma maintains the original diary.
Sophie and Bella receive updates and modify their own copies.
Disconnected Chloe retains outdated information.

Uncontrolled replication resembles mirrors reflecting each other indefinitely, but repeated operations consume resources and can corrupt data.

## Toolkit
- Receiving structured commands -> Reuse the existing RESP parser.
- Multiple threads accessing shared state -> Synchronization.
- Separate server processes -> Independent memory and locks.
- Replicated operations -> Avoid feedback loops and ordinary responses.

## Remaining Limitations
- RDB snapshot restoration pending.
- Read-only replica enforcement pending.
- Replication acknowledgements and offset tracking incomplete.
- Full stage-wise testing pending.
- Replica-side transaction atomicity not guaranteed.
