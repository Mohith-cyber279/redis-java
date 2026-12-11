# Day 04 - Concurrent Client Handling

## Objective
Allow multiple clients to communicate with the server concurrently.

## Implementation
- Continuously accept incoming connections.
- Create a separate thread for each client.
- Introduce a dedicated handleClient method.
- Close client sockets after disconnection.

## Concepts
- Multithreading.
- Concurrency versus parallelism.
- Thread-local variables.
- Socket lifecycle management.

## Technical Decisions
- Use a thread-per-client architecture for simplicity.
- Separate connection acceptance from request processing.

## Limitations
- Unbounded platform threads may limit scalability.
