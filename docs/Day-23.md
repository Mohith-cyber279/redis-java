# Day 23 - RDB Persistence Foundations

## Concepts
- Volatile memory vs persistent storage
- Replication vs persistence
- RDB snapshots
- Serialization and deserialization
- Binary file structure
- Header, opcodes, metadata, EOF and checksum

## Analogies
- Alfred's notebook: replication
- Fireproof vault: persistence
- LEGO instruction manual: RDB specification

## Implementation
- Added --dir and --dbfilename arguments
- Added RDB file loading during startup
- Added header validation and version extraction

## Toolkit
- Opening files: IOException
- Incomplete binary data: EOFException
- Invalid numeric format: NumberFormatException
- Reading fixed-length data: readNBytes()

## Remaining
- Length and string decoding
- Key-value and expiry restoration
- Snapshot generation
