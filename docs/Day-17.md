# Day 17 - Server Configuration and Identity

## Concepts Learned
- Multiple independent server instances
- Runtime configuration using command-line arguments
- Default and configurable ports
- Primary and replica identification
- Local server metadata
- INFO replication and RESP bulk responses

## Implementation
- Added --port argument parsing
- Added --replicaof argument parsing
- Stored primary host, port and server role
- Implemented INFO replication
- Integrated INFO with transaction validation

## Testing
- CodeCrafters submission accepted

## Current Limitations
- Actual replication connection not implemented
- INFO returns role metadata only
- Startup arguments assume valid input
