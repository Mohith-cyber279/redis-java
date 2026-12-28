# Day 25 - RDB Database Restoration

## Concepts Learned
- RDB opcode-based parsing
- Auxiliary metadata and database selection
- Restoring keys and values
- Absolute expiry timestamps
- Little-endian timestamp decoding
- Temporary map for safe database restoration

## Implementation
- Implemented readLittleEndian()
- Implemented reusable decodeRdb()
- Completed startup database restoration
- Added CONFIG GET for dir and dbfilename
- Added KEYS * with expired-key filtering
- Updated transaction command validation

## Analogy
Batman reconstructs Miller's financial ledger by
reading instructions, discarding unnecessary metadata,
restoring records and rejecting expired access codes.

## Toolkit
- Unnecessary metadata -> Consume and discard
- Expiry before entry -> Temporary variable
- Entry processed -> Reset expiry variable
- Already expired entry -> Skip restoration
- Potentially corrupted file -> Temporary HashMap
- Reusable parsing logic -> Separate decoder method

## Current Limitations
- Only database 0 supported
- String entries supported; list persistence pending
- Checksum consumed but not verified
- KEYS supports only the wildcard * pattern
- Snapshot generation pending
