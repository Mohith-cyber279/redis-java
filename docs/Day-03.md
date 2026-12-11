# Day 03 - Persistent Client Connections

## Objective
Support multiple requests over a single TCP connection.

## Implementation
- Introduce a continuous request-handling loop.
- Detect client disconnection using EOF.
- Respond to repeated PING requests.

## Concepts
- Persistent connections.
- Buffer capacity versus bytes received.
- Blocking I/O.
- End-of-stream detection.

## Technical Decisions
- Keep connections open until the client disconnects.
- Avoid establishing a new connection for every request.
