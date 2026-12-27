# Day 24 - RDB Length and String Decoding

## Concepts Learned
- Variable-length encoding reduces storage overhead.
- First two bits identify the encoding format.
- 00: 6-bit length (1 byte).
- 01: 14-bit length (2 bytes).
- 10: Extended length (5 bytes for 32-bit).
- 11: Special encoding rather than regular length.
- Integer encoding preserves the original string while reducing storage.
- Big-endian and little-endian byte ordering.

## Bitwise Operations
- >>> 6: Extract the first two marker bits.
- & 0b00111111: Preserve the remaining six bits.
- << 8: Create space for another byte.
- | : Combine non-overlapping bits.

## Implementation
- readRdbByte(): Safe byte reading with EOF validation.
- readRdbLength(): Decode variable-length fields.
- readRdbString(): Decode ordinary and integer-encoded strings.
- Added a 64 MiB string allocation limit.

## Analogies
- Expandable LEGO packaging: Variable-length encoding.
- AND stencil: Erase or preserve bits.
- OR stencil: Preserve or paint bits.
- LEGO pieces: Shift and merge bytes.

## Toolkit
- Reading individual bytes -> Check for EOF (-1).
- Extracting specific bits -> Bitmask.
- Identifying leading bits -> Right shift.
- Combining bytes -> Left shift and OR.
- Reading large unsigned lengths -> Use long.
- Allocating memory from file data -> Validate length.
- Decoding integers -> Check byte order and signedness.

## Current Limitations
- LZF compression and 64-bit lengths unsupported.
- String values decoded using UTF-8.
- Decoding helpers not yet connected to database restoration.
