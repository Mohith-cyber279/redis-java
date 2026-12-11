# Day 05 - RESP Protocol Fundamentals

## Objective
Understand structured Redis command communication.

## Concepts
- RESP arrays.
- Bulk strings.
- Length-prefixed messages.
- CRLF delimiters.
- UTF-8 byte lengths.

## Technical Decisions
- Parse requests using protocol-defined lengths.
- Avoid relying on whitespace-based string splitting.
- Distinguish byte length from character count.

## Progress
Established the foundation for a structured RESP parser.
