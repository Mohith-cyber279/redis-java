# Day 07 - In-Memory Key-Value Storage

## Objective
Introduce shared in-memory data storage.

## Implementation
- Implement SET and GET commands.
- Store key-value pairs using ConcurrentHashMap.
- Return RESP null bulk strings for missing keys.
- Validate command arguments.

## Concepts
- Hash-based storage.
- Shared state.
- Thread safety.
- RESP bulk string responses.

## Technical Decisions
- Use ConcurrentHashMap instead of HashMap for concurrent access.
- Share storage across client connections.

## Outcome
Implemented basic in-memory key-value operations.
