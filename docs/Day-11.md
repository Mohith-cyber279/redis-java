# Day 11 - LRANGE Implementation

## Objective
Implement range-based retrieval from Redis lists.

## Implementation
- Added LRANGE command.
- Supported negative indices and inclusive ranges.
- Implemented boundary validation.
- Handled missing keys, expiry and incompatible types.
- Coordinated list access using ConcurrentHashMap.compute().
- Constructed RESP array responses outside the atomic operation.

## Outcome
Successfully passed CodeCrafters tests.
