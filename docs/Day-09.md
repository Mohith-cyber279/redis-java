# Day 09 - Key Expiration Implementation

## Objective
Implement expiration-aware key-value operations.

## Implementation
- Introduce Entry-based storage.
- Support SET with the PX option.
- Calculate expiration timestamps.
- Validate expiration durations.
- Detect and remove expired entries during GET.
- Handle invalid numbers and arithmetic overflow.

## Technical Decisions
- Use Math.addExact to detect timestamp overflow.
- Use conditional map removal to avoid deleting concurrently replaced entries.
- Reset expiration metadata when SET overwrites a key.

## Concepts
- Lazy expiration.
- Conditional removal.
- Race condition prevention.
- Exception handling.

## Outcome
Successfully implemented and tested key expiration.
