import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;

/** No external test library required. Each group fails on the first mismatch. */
public final class RedisUnitTests {
    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    private static ArrayList<String> args(String... values) {
        return new ArrayList<>(List.of(values));
    }

    private static void resp() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        RespCodec.sendCommand(bytes, "ECHO", "hello\r\n世界");
        RespCodec.sendCommand(bytes, "PING");
        ByteArrayInputStream stream = new ByteArrayInputStream(bytes.toByteArray());
        equal(args("ECHO", "hello\r\n世界"), RespCodec.parseRESP(stream));
        equal(args("PING"), RespCodec.parseRESP(stream));
        equal(null, RespCodec.parseRESP(stream));
        try {
            RespCodec.parseRESP(new ByteArrayInputStream("*1\r\n$4\r\nhi".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            throw new AssertionError("Truncated payload should fail");
        } catch (IOException expected) {
            // Correct: never return an incomplete command.
        }
    }

    private static void rdbLengths() throws IOException {
        for (int n : new int[]{0, 63, 64, 300, 16383, 16384, 70000, Integer.MAX_VALUE}) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            RdbCodec.writeRdbLength(bytes, n);
            ByteArrayInputStream in = new ByteArrayInputStream(bytes.toByteArray());
            equal((long)n, RdbCodec.readRdbLength(in, in.read()));
            equal(-1, in.read());
            equal(n <= 63 ? 1 : n <= 16383 ? 2 : 5, bytes.size());
        }
        equal("-1", RdbCodec.readRdbString(new ByteArrayInputStream(new byte[]{(byte)0xC0, (byte)0xFF})));
        equal("300", RdbCodec.readRdbString(new ByteArrayInputStream(new byte[]{(byte)0xC1, 0x2C, 0x01})));
        equal(0x0102030405060708L, RdbCodec.readLittleEndian(
                new ByteArrayInputStream(new byte[]{8,7,6,5,4,3,2,1}), 8));
    }

    private static void storeAndSnapshot() throws IOException {
        DataStore.store.clear();
        long deadline = System.currentTimeMillis() + 60000;
        equal("+OK\r\n", DataStore.set(args("SET", "name", "Mohith")));
        equal("+OK\r\n", DataStore.set(args("SET", "session", "active", "PXAT", String.valueOf(deadline))));
        equal(":3\r\n", DataStore.push(args("RPUSH", "train", "A", "B", "C"), "RPUSH"));
        DataStore.store.put("expired", new Entry("gone", System.currentTimeMillis() - 1));
        var restored = RdbCodec.decodeRdb(new ByteArrayInputStream(RdbCodec.createRdbSnapshot()));
        equal("Mohith", restored.get("name").value);
        equal(deadline, restored.get("session").expiryTime);
        equal(List.of("A", "B", "C"), new ArrayList<>((ArrayDeque<?>) restored.get("train").value));
        equal(false, restored.containsKey("expired"));
        DataStore.store.clear();
    }

    private static void transactions() {
        DataStore.store.clear();
        TransactionManager first = new TransactionManager();
        TransactionManager second = new TransactionManager();
        equal("+OK\r\n", first.execute(args("MULTI")));
        equal("+QUEUED\r\n", first.execute(args("SET", "key", "value")));
        equal("$-1\r\n", second.execute(args("GET", "key")));
        equal("*1\r\n+OK\r\n", first.execute(args("EXEC")));
        equal("$5\r\nvalue\r\n", second.execute(args("GET", "key")));
        equal(false, first.isActive());
        DataStore.store.clear();
    }

    public static void main(String[] args) throws Exception {
        resp();
        System.out.println("PASS: RESP framing and truncated payload");
        rdbLengths();
        System.out.println("PASS: RDB length boundaries, signed integers and byte ordering");
        storeAndSnapshot();
        System.out.println("PASS: Data store and RDB round-trip");
        transactions();
        System.out.println("PASS: Independent transaction queues");
    }
}
