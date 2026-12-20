# Day 18 - Replication Handshake

## Implemented
- Outgoing TCP connection from replica to primary.
- Dedicated replication thread.
- RESP command serialization.
- PING/PONG handshake.
- REPLCONF listening-port registration.
- REPLCONF capa psync2 declaration.
- PSYNC full synchronization request.
- Handshake response validation.

## Concepts Learned
- Outgoing vs incoming sockets.
- Persistent TCP connections.
- Ephemeral vs listening ports.
- Shared memory between threads.
- Replication capability negotiation.
- Full vs partial synchronization.

## Engineering Toolkit
- Outgoing connection: Socket.
- Concurrent background operation: Thread.
- Sending commands: OutputStream.
- Receiving responses: InputStream.
- Network failures: IOException.
- Protocol validation: Expected response checks.

## Current Limitations
- Replica-side handshake only.
- Incoming snapshot data temporarily discarded.
- RDB processing and command propagation pending.
- Automatic reconnection not implemented.

## Testing
- CodeCrafters submission successful.
