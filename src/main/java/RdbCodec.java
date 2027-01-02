import java.io.IOException;
import java.io.EOFException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.ArrayDeque;

/** RDB snapshot serialization and decoding, including binary length and expiry encoding. */
final class RdbCodec {
    static int readRdbHeader(InputStream input)
        throws IOException {

        byte[] header = input.readNBytes(9);

        if (header.length != 9) {
            throw new EOFException("Incomplete RDB header");
        }

        String signature = new String(
            header, 0, 5, StandardCharsets.US_ASCII
            );

        if (!signature.equals("REDIS")) {
            throw new IOException("Invalid RDB signature");
        }

        String version = new String(
            header, 5, 4, StandardCharsets.US_ASCII
            );

        if (!version.matches("[0-9]{4}")) {
            throw new IOException("Invalid RDB version");
        }

        return Integer.parseInt(version);
    }
    static int readRdbByte(InputStream input)
        throws IOException {

        int b = input.read();

        if(b == -1){
            throw new EOFException("Incomplete RDB data");
        }

        return b;
    }
    static long readRdbLength(InputStream input, int first)
        throws IOException {

        int type = first >>> 6;

        if(type == 0){

            return first & 0b00111111;

        }
        else if(type == 1){

            int lengthBits = first & 0b00111111;
            int second = readRdbByte(input);

            return (lengthBits << 8) | second;

        }
        else if(first == 0b10000000){

            long length = 0;

            for(int i = 0; i < 4; i++){

                int next = readRdbByte(input);
                length = (length << 8) | next;

            }

            return length;
        }

        throw new IOException("Unsupported RDB length encoding");
    }

    static String readRdbString(InputStream input)
        throws IOException {

        int first = readRdbByte(input);
        int type = first >>> 6;

        // Special integer encoding
        if(type == 3){

            int encoding = first & 0b00111111;

            if(encoding == 0){

                int number = (byte) readRdbByte(input);

                return String.valueOf(number);

            }
            else if(encoding == 1){

                int number = 0;

                for(int i = 0; i < 2; i++){

                    number |= readRdbByte(input) << (8 * i);

                }

                return String.valueOf((short) number);

            }
            else if(encoding == 2){

                int number = 0;

                for(int i = 0; i < 4; i++){

                    number |= readRdbByte(input) << (8 * i);

                }

                return String.valueOf(number);
            }

            throw new IOException("Unsupported RDB string encoding");
        }

        // Ordinary string encoding
        long length = readRdbLength(input, first);

        if(length < 0 || length > 64L * 1024 * 1024){

            throw new IOException("Invalid RDB string length");

        }

        byte[] data = input.readNBytes((int) length);

        if(data.length != length){

            throw new EOFException("Incomplete RDB string");

        }

        return new String(data, StandardCharsets.UTF_8);
    }

    static long readLittleEndian(InputStream input, int bytes)
        throws IOException {

        long number = 0;

        for(int i = 0; i < bytes; i++){
            number |= (long) readRdbByte(input) << (8 * i);
        }

        return number;
    }

    static java.util.HashMap<String, Entry> decodeRdb(InputStream input)
        throws IOException {

        int version = readRdbHeader(input);

        java.util.HashMap<String, Entry> restoredData =
            new java.util.HashMap<>();

        long expiryTime = -1;

        while(true){

            int opcode = readRdbByte(input);

            // Auxiliary metadata
            if(opcode == 0xFA){

                readRdbString(input);
                readRdbString(input);

                continue;
            }

            // Database selector
            if(opcode == 0xFE){

                long database =
                    readRdbLength(input, readRdbByte(input));

                if(database != 0){
                    throw new IOException("Unsupported database number");
                }

                continue;
            }

            // Resize information
            if(opcode == 0xFB){

                readRdbLength(input, readRdbByte(input));
                readRdbLength(input, readRdbByte(input));

                continue;
            }

            // Expiry in milliseconds
            if(opcode == 0xFC){

                expiryTime = readLittleEndian(input, 8);

                continue;
            }

            // Expiry in seconds
            if(opcode == 0xFD){

                expiryTime = readLittleEndian(input, 4) * 1000L;

                continue;
            }

            // String entry
            if(opcode == 0x00){

                String key = readRdbString(input);
                String value = readRdbString(input);

                if(expiryTime == -1 ||
                    expiryTime > System.currentTimeMillis()){

                    restoredData.put(key, new Entry(value, expiryTime));
                }

                expiryTime = -1;

                continue;
            }

            // Plain list entry
            if(opcode == 0x01){
                String key = readRdbString(input);
                long count = readRdbLength(input, readRdbByte(input));
                if(count > Integer.MAX_VALUE){
                    throw new IOException("Invalid RDB list length");
                }
                ArrayDeque<String> list = new ArrayDeque<>();
                for(long i = 0; i < count; i++){
                    list.addLast(readRdbString(input));
                }
                if(!list.isEmpty() && (expiryTime == -1 ||
                    expiryTime > System.currentTimeMillis())){
                    restoredData.put(key, new Entry(list, expiryTime));
                }
                expiryTime = -1;
                continue;
            }

            // End of RDB
            if(opcode == 0xFF){

                if(version >= 5){

                    byte[] checksum = input.readNBytes(8);

                    if(checksum.length != 8){
                        throw new EOFException("Incomplete RDB checksum");
                    }
                }

                break;
            }

            throw new IOException(
                "Unsupported RDB opcode: " + opcode
                );
        }

        return restoredData;
    }

    // Day 26: RDB serialization
    static void writeRdbLength(OutputStream output, int length)
        throws IOException {
        if(length < 0){
            throw new IOException("Invalid RDB length");
        }
        if(length <= 63){
            output.write(length);
        } else if(length <= 16383){
            output.write((length >> 8) | 0b01000000);
            output.write(length & 0b11111111);
        } else {
            output.write(0b10000000);
            for(int i = 3; i >= 0; i--){
                output.write((length >> (8 * i)) & 0b11111111);
            }
        }
    }

    static void writeRdbString(OutputStream output, String value)
        throws IOException {
        byte[] data = value.getBytes(StandardCharsets.UTF_8);
        if(data.length > 64 * 1024 * 1024){
            throw new IOException("RDB string exceeds supported size");
        }
        writeRdbLength(output, data.length);
        output.write(data);
    }

    static void writeRdbExpiry(OutputStream output, long expiryTime)
        throws IOException {
        output.write(0xFC);
        for(int i = 0; i < 8; i++){
            output.write((int)((expiryTime >> (8 * i)) & 0b11111111));
        }
    }

    static byte[] createRdbSnapshot() throws IOException {
        synchronized(ServerState.executionLock){
            java.io.ByteArrayOutputStream output =
                new java.io.ByteArrayOutputStream();
            output.write("REDIS0009".getBytes(StandardCharsets.US_ASCII));

            long now = System.currentTimeMillis();
            ArrayList<java.util.Map.Entry<String, Entry>> live = new ArrayList<>();
            int expiryCount = 0;
            for(java.util.Map.Entry<String, Entry> item : DataStore.store.entrySet()){
                Entry entry = item.getValue();
                if(entry.expiryTime != -1 && entry.expiryTime <= now){
                    continue;
                }
                live.add(item);
                if(entry.expiryTime != -1){
                    expiryCount++;
                }
            }

            output.write(0xFE);
            writeRdbLength(output, 0);
            output.write(0xFB);
            writeRdbLength(output, live.size());
            writeRdbLength(output, expiryCount);

            for(java.util.Map.Entry<String, Entry> item : live){
                Entry entry = item.getValue();
                if(entry.expiryTime != -1){
                    writeRdbExpiry(output, entry.expiryTime);
                }
                if(entry.value instanceof String){
                    output.write(0x00);
                    writeRdbString(output, item.getKey());
                    writeRdbString(output, (String) entry.value);
                } else if(entry.value instanceof ArrayDeque){
                    output.write(0x01);
                    writeRdbString(output, item.getKey());
                    ArrayDeque<?> list = (ArrayDeque<?>) entry.value;
                    writeRdbLength(output, list.size());
                    for(Object value : list){
                        writeRdbString(output, (String) value);
                    }
                } else {
                    throw new IOException("Unsupported RDB value type");
                }
            }
            output.write(0xFF);
            output.write(new byte[8]); // Zero checksum: checksum disabled.
                return output.toByteArray();
        }
    }
}
