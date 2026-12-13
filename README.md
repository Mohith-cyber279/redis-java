 # Redis from Scratch — Java

A Redis-compatible in-memory data store built from scratch using Java, TCP sockets, multithreading and the Redis Serialization Protocol (RESP).

## Project Status

Under active development.

## Implemented Features

- TCP server on port 6379
- Concurrent client connections
- Persistent TCP connections
- RESP command parsing
- Thread-safe in-memory storage
- Key expiration with lazy cleanup
- List data structures
- Atomic list updates
- Command validation and error handling

## Supported Commands

| Command | Function |
|---|---|
| PING | Check server connectivity |
| ECHO | Return a supplied message |
| SET | Store a key-value pair |
| GET | Retrieve a value |
| SET PX | Store a value with expiration |
| LPUSH | Insert elements at the beginning of a list |
| RPUSH | Insert elements at the end of a list |

## Architecture

TCP Client → ServerSocket → Client Handler → RESP Parser → Command Execution → Storage Engine

## Technologies

- Java
- TCP/IP
- Java Sockets
- Multithreading
- ConcurrentHashMap
- ArrayDeque
- RESP
- Maven
- Git

## Planned Features

- Additional list operations
- Transactions
- Primary-replica replication
- RDB persistence
- Publish/Subscribe
- Integration testing and benchmarking

## Development Journal

Detailed retrospective implementation notes are available in the [docs](docs/) directory.

## Current Limitations

- Thread-per-client architecture
- Partial Redis command compatibility
- Lazy expiration without background cleanup
- Persistence and replication not yet implemented

## Acknowledgements

Developed as part of the CodeCrafters Build Your Own Redis challenge, with a focus on understanding backend engineering and systems programming.

### Additional supported list commands
- LRANGE
- LLEN
- LPOP (with optional count)
