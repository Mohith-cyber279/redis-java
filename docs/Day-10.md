# Day 10 - Redis List Support

## Objective
Extend the storage engine to support multiple value types and list operations.

## Implementation
- Change Entry value type from String to Object.
- Introduce ArrayDeque-based list storage.
- Implement LPUSH and RPUSH.
- Support multi-element insertion.
- Implement WRONGTYPE error responses.
- Handle expired entries during list creation.
- Perform atomic list updates using ConcurrentHashMap.compute().

## Concepts
- Runtime type checking.
- Object casting.
- Double-ended queues.
- Atomic updates.
- Mutable response holders.
- DRY principle.

## Technical Decisions
- Use ArrayDeque for efficient insertion at both ends.
- Share implementation between LPUSH and RPUSH.
- Preserve expiration metadata for existing valid lists.
- Perform network writes outside atomic map updates.

## Concurrency
ConcurrentHashMap protects map operations, but ArrayDeque is not independently thread-safe. List operations must follow a consistent synchronization strategy.

## Outcome
LPUSH and RPUSH implementation passed CodeCrafters submission.
