# Day 12 - LLEN and LPOP

## Objective
Complete the planned Redis list operations.

## Implementation
- Implemented LLEN for list size retrieval.
- Implemented LPOP using ArrayDeque.pollFirst().
- Added optional count support.
- Handled missing keys, expiry and wrong data types.
- Implemented automatic key deletion when lists become empty.
- Maintained atomic list operations using compute().

## Outcome
Successfully passed CodeCrafters tests.
Completed the planned Lists section.
