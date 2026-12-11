# Day 02 - PING and PONG

## Objective
Establish basic communication between a Redis client and server.

## Implementation
- Read incoming client requests using InputStream.
- Send responses using OutputStream.
- Implement the PING command.
- Return PONG using the RESP simple string format.

## Concepts
- Input and output streams.
- Blocking reads.
- Byte arrays.
- RESP and CRLF delimiters.

## Technical Decisions
- Use TCP streams for client-server communication.
- Encode responses according to the Redis protocol.
