# Day 06 - RESP Parser and ECHO

## Objective
Implement structured command parsing and dynamic responses.

## Implementation
- Implement parseRESP and readLine methods.
- Parse RESP arrays and bulk strings.
- Read the specified number of bytes.
- Validate message delimiters.
- Implement the ECHO command.

## Concepts
- Protocol parsing.
- EOFException.
- UTF-8 encoding.
- Argument validation.

## Technical Decisions
- Separate protocol parsing from command execution.
- Use byte-based lengths for bulk string responses.

## Outcome
Successfully implemented and tested ECHO.
