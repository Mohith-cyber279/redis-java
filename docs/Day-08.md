# Day 08 - Key Expiration Architecture

## Objective
Design support for time-limited key-value entries.

## Concepts
- Time-to-live (TTL).
- Absolute expiration timestamps.
- Lazy expiration.
- Race conditions.
- Value and metadata encapsulation.

## Technical Decisions
- Introduce an Entry class to associate values with expiration metadata.
- Represent keys without expiration using -1.
- Evaluate expiration when accessing stored entries.

## Trade-offs
Lazy expiration avoids a dedicated cleanup thread but expired keys may remain in memory until accessed.

## Progress
Designed the expiration mechanism for subsequent implementation.
