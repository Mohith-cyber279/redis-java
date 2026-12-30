import java.io.IOException;
import java.io.EOFException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;

public class Main {

    static class Entry {
        Object value;
        long expiryTime;

        Entry(Object value, long expiryTime) {
            this.value = value;
            this.expiryTime = expiryTime;
        }
    }

    static ConcurrentHashMap<String, Entry> store = new ConcurrentHashMap<>();
    static int port = 6379;
    static String role = "master";
    static String masterHost = null;
    static int masterPort = 0;
    static String dir = ".";
    static String dbfilename = "dump.rdb";
    static final String replicationId =
    java.util.UUID.randomUUID().toString().replace("-", "")
    + java.util.UUID.randomUUID().toString()
        .replace("-", "").substring(0, 8);

static volatile long replicationOffset = 0;
    static final int MAX_BULK_BYTES = 64 * 1024 * 1024;
    static final int MAX_COMMAND_ITEMS = 100_000;

    public static void main(String[] args) {

                for (int i = 0; i < args.length; i++) {

            if (args[i].equals("--port")) {

                port = Integer.parseInt(args[++i]);

            } else if (args[i].equals("--replicaof")) {

                String[] primary = args[++i].trim().split("\\s+");

                masterHost = primary[0];
                masterPort = Integer.parseInt(primary.length == 2 ? primary[1] : args[++i]);

                role = "slave";

            } else if (args[i].equals("--dir")) {
                dir = args[++i];

            } else if (args[i].equals("--dbfilename")) {
                dbfilename = args[++i];
            }
        }

        ServerSocket serverSocket = null;

        try {
            loadRdb();

            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new java.net.InetSocketAddress(port));

            if (role.equals("slave")) {
    Thread replicationThread =
        new Thread(() -> connectToMaster());

    replicationThread.start();
}

            while (true) {
                Socket clientSocket = serverSocket.accept();

                Thread t = new Thread(() -> handleClient(clientSocket));
                t.start();
            }

        } catch (IOException e) {
            System.out.println("IOException: " + e.getMessage());

        } finally {
            try {
                if (serverSocket != null) {
                    serverSocket.close();
                }
            } catch (IOException e) {
                System.out.println("IOException: " + e.getMessage());
            }
        }
    }
    static void connectToMaster() {
    try (Socket masterSocket = new Socket(masterHost, masterPort)) {

        InputStream input = new java.io.BufferedInputStream(masterSocket.getInputStream());
        OutputStream output = masterSocket.getOutputStream();

        sendCommand(output, "PING");
        expectReply(input, "+PONG");

        sendCommand(output, "REPLCONF",
                    "listening-port", String.valueOf(port));
        expectReply(input, "+OK");

        sendCommand(output, "REPLCONF", "capa", "psync2");
        expectReply(input, "+OK");

        sendCommand(output, "PSYNC", "?", "-1");

        String reply = readLine(input);

        if (reply == null || !reply.startsWith("+FULLRESYNC ")) {
            throw new IOException("Unexpected PSYNC response: " + reply);
        }

String snapshotHeader = readLine(input);

if (snapshotHeader == null ||
    !snapshotHeader.startsWith("$")) {
    throw new IOException("Invalid RDB header");
}

int length;

try {
    length = Integer.parseInt(snapshotHeader.substring(1));
} catch (NumberFormatException e) {
    throw new IOException("Invalid RDB length", e);
}

if (length < 0 || length > 256 * 1024 * 1024) {
    throw new IOException("Invalid RDB length");
}

byte[] snapshot = input.readNBytes(length);

if (snapshot.length != length) {
    throw new EOFException("Incomplete RDB snapshot");
}

java.util.HashMap<String, Entry> restored =
    decodeRdb(new java.io.ByteArrayInputStream(snapshot));
synchronized (executionLock) {
    store.clear();
    store.putAll(restored);
}

// Receive and execute commands propagated by the primary.
ArrayList<ArrayList<String>> pending = null;
while (true) {
    ArrayList<String> parts = parseRESP(input);
    if (parts == null) break;
    if (parts.isEmpty()) continue;
    String command = parts.get(0);
    if (command.equalsIgnoreCase("MULTI")) {
        pending = new ArrayList<>();
    } else if (command.equalsIgnoreCase("EXEC") && pending != null) {
        synchronized (executionLock) {
            for (ArrayList<String> mutation : pending) executeCommand(mutation);
        }
        pending = null;
    } else if (pending != null) {
        pending.add(parts);
    } else {
        synchronized (executionLock) {
            executeCommand(parts);
        }
    }
}

    } catch (IOException e) {
        System.out.println("Replication error: " + e.getMessage());
    }
}

static void sendCommand(OutputStream output, String... args)
        throws IOException {

    StringBuilder request = new StringBuilder();

    request.append("*").append(args.length).append("\r\n");

    for (String arg : args) {
        int length = arg.getBytes(StandardCharsets.UTF_8).length;

        request.append("$").append(length).append("\r\n");
        request.append(arg).append("\r\n");
    }

    output.write(request.toString().getBytes(StandardCharsets.UTF_8));
    output.flush();
}

static void expectReply(InputStream input, String expected)
        throws IOException {

    String reply = readLine(input);

    if (!expected.equals(reply)) {
        throw new IOException("Unexpected response: " + reply);
    }
}
  
    static final Object executionLock = new Object();
    static final java.util.concurrent.CopyOnWriteArrayList<OutputStream>
    replicaOutputs = new java.util.concurrent.CopyOnWriteArrayList<>();

    static boolean isWriteCommand(String command) {
        return command.equalsIgnoreCase("SET") ||
            command.equalsIgnoreCase("LPUSH") ||
            command.equalsIgnoreCase("RPUSH") ||
            command.equalsIgnoreCase("LPOP");
    }

    // Return only successful mutations. Send absolute expiry deadlines so
    // network delay does not accidentally extend a key's lifetime.
    static String[] replicationMutation(ArrayList<String> parts, String response) {
        if (!role.equals("master") || response.startsWith("-") ||
                !isWriteCommand(parts.get(0))) {
            return null;
        }
        String command = parts.get(0);
        if (command.equalsIgnoreCase("LPOP") &&
                (response.equals("$-1\r\n") ||
                 response.equals("*-1\r\n") ||
                 response.equals("*0\r\n"))) {
            return null;
        }
        if (command.equalsIgnoreCase("SET") && parts.size() == 5) {
            Entry entry = store.get(parts.get(1));
            return new String[]{"SET", parts.get(1), parts.get(2),
                "PXAT", String.valueOf(entry.expiryTime)};
        }
        return parts.toArray(new String[0]);
    }

    static void propagateBatch(java.util.List<String[]> commands) {
        if (commands.isEmpty()) return;
        try {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            for (String[] command : commands) sendCommand(bytes, command);
            byte[] payload = bytes.toByteArray();
            replicationOffset += payload.length;
            for (OutputStream replica : replicaOutputs) {
                try {
                    replica.write(payload);
                    replica.flush();
                } catch (IOException e) {
                    replicaOutputs.remove(replica);
                }
            }
        } catch (IOException e) {
            System.out.println("Replication error: " + e.getMessage());
        }
    }

    static void propagateIfNeeded(ArrayList<String> parts, String response) {
        String[] mutation = replicationMutation(parts, response);
        if (mutation != null) {
            propagateBatch(java.util.Collections.singletonList(mutation));
        }
    }

    static String executeClientCommand(ArrayList<String> parts) {
        String error = validateCommand(parts);
        if (error != null) return error;
        if (role.equals("slave") && isWriteCommand(parts.get(0))) {
            return "-READONLY You can't write against a read only replica.\r\n";
        }
        return executeCommand(parts);
    }

    public static void handleClient(Socket clientSocket) {
        try (Socket socket = clientSocket) {
            InputStream input = new java.io.BufferedInputStream(socket.getInputStream());
            OutputStream output = socket.getOutputStream();
            boolean inTransaction = false;
            boolean transactionError = false;
            ArrayList<ArrayList<String>> transactionQueue = new ArrayList<>();

            while (true) {
                ArrayList<String> parts = parseRESP(input);
                if (parts == null) break;
                if (parts.isEmpty()) continue;
                String command = parts.get(0);
                String response;

                if (!inTransaction && command.equalsIgnoreCase("REPLCONF")) {
                output.write("+OK\r\n".getBytes(StandardCharsets.UTF_8));
                output.flush();
                continue;
                }

if (!inTransaction && command.equalsIgnoreCase("PSYNC")) {
    synchronized (executionLock) {
        String fullResync = "+FULLRESYNC "
            + replicationId + " "
            + replicationOffset + "\r\n";

        byte[] snapshot = createRdbSnapshot();
        output.write(fullResync.getBytes(StandardCharsets.UTF_8));

        String header = "$" + snapshot.length + "\r\n";

        output.write(header.getBytes(StandardCharsets.UTF_8));
        output.write(snapshot);
        output.flush();

        replicaOutputs.addIfAbsent(output);
    }

    try {
        while (input.read() != -1) {
            // Keep replica connection open.
        }
    } finally {
        replicaOutputs.remove(output);
    }

    break;
}

                if (command.equalsIgnoreCase("MULTI")) {
                    if (parts.size() != 1) {
                        response = "-ERR wrong number of arguments for 'multi' command\r\n";
                        if (inTransaction) transactionError = true;
                    } else if (inTransaction) {
                        response = "-ERR MULTI calls can not be nested\r\n";
                    } else {
                        inTransaction = true;
                        transactionError = false;
                        response = "+OK\r\n";
                    }
                } else if (command.equalsIgnoreCase("EXEC")) {
                    if (parts.size() != 1) {
                        response = "-ERR wrong number of arguments for 'exec' command\r\n";
                        if (inTransaction) transactionError = true;
                    } else if (!inTransaction) {
                        response = "-ERR EXEC without MULTI\r\n";
                    } else {
                        if (transactionError) {
                            response = "-EXECABORT Transaction discarded because of previous errors.\r\n";
                        } else {
                            StringBuilder receipt = new StringBuilder();
                            receipt.append("*").append(transactionQueue.size()).append("\r\n");
                            synchronized (executionLock) {
                                ArrayList<String[]> mutations = new ArrayList<>();
                                for (ArrayList<String> cmd : transactionQueue) {
                                    String result = executeClientCommand(cmd);
                                    receipt.append(result);
                                    String[] mutation = replicationMutation(cmd, result);
                                    if (mutation != null) mutations.add(mutation);
                                }
                                if (!mutations.isEmpty()) {
                                    mutations.add(0, new String[]{"MULTI"});
                                    mutations.add(new String[]{"EXEC"});
                                    propagateBatch(mutations);
                                }
                            }
                            response = receipt.toString();
                        }
                        transactionQueue.clear();
                        inTransaction = false;
                        transactionError = false;
                    }
                } else if (command.equalsIgnoreCase("DISCARD")) {
                    if (parts.size() != 1) {
                    response = "-ERR wrong number of arguments for 'discard' command\r\n";
                    if (inTransaction) transactionError = true;
                    } 
                    else if (!inTransaction) {
                         response = "-ERR DISCARD without MULTI\r\n";

                        } else {
                             transactionQueue.clear();
                             inTransaction = false;
                             transactionError = false;
                             response = "+OK\r\n";
                            }
                } else if (inTransaction) {
                    String error = validateCommand(parts);
                    if (error != null) {
                        transactionError = true;
                        response = error;
                    } else {
                        transactionQueue.add(parts);
                        response = "+QUEUED\r\n";
                    }
                } else {
                    synchronized (executionLock) {
                        response = executeClientCommand(parts);
                        propagateIfNeeded(parts, response);
                    }
                }
                output.write(response.getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            System.out.println("IOException: " + e.getMessage());
        }
    }

    // Queue-time checks: command name and argument count.
    static String validateCommand(ArrayList<String> parts) {
        String command = parts.get(0).toUpperCase(java.util.Locale.ROOT);
        int n = parts.size();
        boolean valid;
        switch (command) {
            case "PING": valid = n == 1 || n == 2; break;
            case "ECHO": case "GET": case "LLEN": valid = n == 2; break;
            case "SET": valid = n == 3 || n == 5; break;
            case "LPUSH": case "RPUSH": valid = n >= 3; break;
            case "LRANGE": valid = n == 4; break;
            case "LPOP": valid = n == 2 || n == 3; break;
            case "INFO": valid = n == 1 || n == 2; break;
case "CONFIG": valid = n == 3; break;
case "KEYS": valid = n == 2; break;
case "SAVE": valid = n == 1; break;
            default: return "-ERR unknown command '" + parts.get(0).replace('\r', ' ').replace('\n', ' ') + "'\r\n";
        }
        return valid ? null : "-ERR wrong number of arguments for '" + command.toLowerCase(java.util.Locale.ROOT) + "' command\r\n";
    }

    static String executeCommand(ArrayList<String> parts) {
        String command = parts.get(0);
        // PING
        if (command.equalsIgnoreCase("PING")) {

            if (parts.size() == 2) {
                String message = parts.get(1);
                return "$" + message.getBytes(StandardCharsets.UTF_8).length +
                    "\r\n" + message + "\r\n";
            }
            return "+PONG\r\n";
        }

        // ECHO
        else if (command.equalsIgnoreCase("ECHO")) {

            if (parts.size() != 2) {
                return "-ERR wrong number of arguments\r\n";
            }

            String message = parts.get(1);
            int length = message.getBytes(StandardCharsets.UTF_8).length;

            String response = "$" + length + "\r\n" + message + "\r\n";

            return response;
        }

        // INFO - Replication
        else if (command.equalsIgnoreCase("INFO")) {

            String info = "role:" + role + "\r\n"
            + "master_replid:" + replicationId + "\r\n"
            + "master_repl_offset:" + replicationOffset + "\r\n";

            int length =
                info.getBytes(StandardCharsets.UTF_8).length;

            return "$" + length + "\r\n" + info + "\r\n";
        }

        // CONFIG GET
else if(command.equalsIgnoreCase("CONFIG")){

    if(parts.size() != 3 ||
       !parts.get(1).equalsIgnoreCase("GET")){

        return "-ERR syntax error\r\n";
    }

    String parameter = parts.get(2)
        .toLowerCase(java.util.Locale.ROOT);

    String value;

    if(parameter.equals("dir")){
        value = dir;
    }
    else if(parameter.equals("dbfilename")){
        value = dbfilename;
    }
    else{
        return "*0\r\n";
    }

    int length = value.getBytes(StandardCharsets.UTF_8).length;

    return "*2\r\n"
        + "$" + parameter.length() + "\r\n"
        + parameter + "\r\n"
        + "$" + length + "\r\n"
        + value + "\r\n";
}

// KEYS
else if(command.equalsIgnoreCase("KEYS")){

    if(parts.size() != 2){
        return "-ERR wrong number of arguments\r\n";
    }

    if(!parts.get(1).equals("*")){
        return "-ERR unsupported pattern\r\n";
    }

    ArrayList<String> keys = new ArrayList<>();

    for(String key : store.keySet()){

        Entry entry = store.get(key);

        if(entry == null){
            continue;
        }

        if(entry.expiryTime != -1 &&
           System.currentTimeMillis() >= entry.expiryTime){

            store.remove(key, entry);
            continue;
        }

        keys.add(key);
    }

    StringBuilder sb = new StringBuilder();

    sb.append("*").append(keys.size()).append("\r\n");

    for(String key : keys){

        int length =
            key.getBytes(StandardCharsets.UTF_8).length;

        sb.append("$").append(length).append("\r\n");
        sb.append(key).append("\r\n");
    }

    return sb.toString();
}

        // SAVE
        else if(command.equalsIgnoreCase("SAVE")){
            if(parts.size() != 1){
                return "-ERR wrong number of arguments for 'save' command\r\n";
            }
            try {
                saveRdb();
                return "+OK\r\n";
            } catch(IOException e){
                System.out.println("RDB save error: " + e.getMessage());
                return "-ERR unable to save RDB\r\n";
            }
        }

        // SET
        else if (command.equalsIgnoreCase("SET")) {

            if (parts.size() != 3 && parts.size() != 5) {
                return "-ERR wrong number of arguments\r\n";
            }

            String key = parts.get(1);
            String value = parts.get(2);

            long expiryTime = -1;

            if (parts.size() == 5) {

                boolean absolute = parts.get(3).equalsIgnoreCase("PXAT");
                if (!absolute && !parts.get(3).equalsIgnoreCase("PX")) {
                    return "-ERR syntax error\r\n";
                }

                try {
                    long duration = Long.parseLong(parts.get(4));

                    if (duration <= 0) {
                        return "-ERR invalid expire time\r\n";
                    }

                    expiryTime = absolute ? duration : Math.addExact(
                        System.currentTimeMillis(), duration
                    );

                } catch (NumberFormatException | ArithmeticException e) {
                    return "-ERR invalid expire time\r\n";
                }
            }

            store.put(key, new Entry(value, expiryTime));

            return "+OK\r\n";
        }

        // GET
        else if (command.equalsIgnoreCase("GET")) {

            if (parts.size() != 2) {
                return "-ERR wrong number of arguments\r\n";
            }

            String key = parts.get(1);
            Entry entry = store.get(key);

            if (entry == null) {
                return "$-1\r\n";
            }

            if (entry.expiryTime != -1 &&
                System.currentTimeMillis() >= entry.expiryTime) {

                store.remove(key, entry);

                return "$-1\r\n";
            }

            if (!(entry.value instanceof String)) {
                return "-WRONGTYPE Operation against a key holding the wrong kind of value\r\n";
            }

            String value = (String) entry.value;
            int length = value.getBytes(StandardCharsets.UTF_8).length;

            String response = "$" + length + "\r\n" + value + "\r\n";

            return response;
        }

        // LPUSH and RPUSH
        else if (command.equalsIgnoreCase("LPUSH") ||
                 command.equalsIgnoreCase("RPUSH")) {

            if (parts.size() < 3) {
                return "-ERR wrong number of arguments\r\n";
            }

            String key = parts.get(1);
            String[] response = new String[1];

            store.compute(key, (k, entry) -> {

                if (entry == null ||
                    (entry.expiryTime != -1 &&
                     System.currentTimeMillis() >= entry.expiryTime)) {

                    entry = new Entry(new ArrayDeque<String>(), -1);
                }

                if (!(entry.value instanceof ArrayDeque)) {
                    response[0] =
                        "-WRONGTYPE Operation against a key holding the wrong kind of value\r\n";
                    return entry;
                }

                ArrayDeque<String> list =
                    (ArrayDeque<String>) entry.value;

                int i = 2;

                while (i < parts.size()) {

                    String value = parts.get(i);

                    if (command.equalsIgnoreCase("LPUSH")) {
                        list.addFirst(value);
                    } else {
                        list.addLast(value);
                    }

                    i++;
                }

                response[0] = ":" + list.size() + "\r\n";

                return entry;
            });

            return response[0];
        }

        // LRANGE
        else if (command.equalsIgnoreCase("LRANGE")) {

            if (parts.size() != 4) {
                return "-ERR wrong number of arguments\r\n";
            }

            String key = parts.get(1);

            long requestedStart;
            long requestedEnd;

            try {
                requestedStart = Long.parseLong(parts.get(2));
                requestedEnd = Long.parseLong(parts.get(3));

            } catch (NumberFormatException e) {
                return "-ERR value is not an integer or out of range\r\n";
            }

            ArrayList<String> result = new ArrayList<>();
            String[] error = new String[1];

            store.compute(key, (k, entry) -> {

                if (entry == null) {
                    return null;
                }

                if (entry.expiryTime != -1 &&
                    System.currentTimeMillis() >= entry.expiryTime) {
                    return null;
                }

                if (!(entry.value instanceof ArrayDeque)) {
                    error[0] =
                        "-WRONGTYPE Operation against a key holding the wrong kind of value\r\n";
                    return entry;
                }

                ArrayDeque<String> list =
                    (ArrayDeque<String>) entry.value;

                int size = list.size();

                long start = requestedStart;
                long end = requestedEnd;

                if (start < 0) {
                    start = size + start;
                }

                if (end < 0) {
                    end = size + end;
                }

                if (start < 0) {
                    start = 0;
                }

                if (end >= size) {
                    end = size - 1;
                }

                if (start >= size || start > end) {
                    return entry;
                }

                int index = 0;

                for (String value : list) {

                    if (index > end) {
                        break;
                    }

                    if (index >= start) {
                        result.add(value);
                    }

                    index++;
                }

                return entry;
            });

            if (error[0] != null) {
                return error[0];
            }

            StringBuilder sb = new StringBuilder();

            sb.append("*").append(result.size()).append("\r\n");

            for (String value : result) {

                int length =
                    value.getBytes(StandardCharsets.UTF_8).length;

                sb.append("$").append(length).append("\r\n");
                sb.append(value).append("\r\n");
            }

            return sb.toString();
        }

        // LLEN
        else if (command.equalsIgnoreCase("LLEN")) {

            if (parts.size() != 2) {
                return "-ERR wrong number of arguments\r\n";
            }

            String key = parts.get(1);
            String[] response = new String[1];

            store.compute(key, (k, entry) -> {

                if (entry == null ||
                    (entry.expiryTime != -1 &&
                     System.currentTimeMillis() >= entry.expiryTime)) {

                    response[0] = ":0\r\n";
                    return null;
                }

                if (!(entry.value instanceof ArrayDeque)) {
                    response[0] =
                        "-WRONGTYPE Operation against a key holding the wrong kind of value\r\n";
                    return entry;
                }

                ArrayDeque<String> list =
                    (ArrayDeque<String>) entry.value;

                response[0] = ":" + list.size() + "\r\n";

                return entry;
            });

            return response[0];
        }

        // LPOP - Day 12
        else if (command.equalsIgnoreCase("LPOP")) {

            if (parts.size() != 2 && parts.size() != 3) {
                return "-ERR wrong number of arguments\r\n";
            }

            String key = parts.get(1);

            boolean hasCount = parts.size() == 3;

            long count;

            try {
                count = hasCount
                    ? Long.parseLong(parts.get(2))
                    : 1;

                if (count < 0) {
                    return "-ERR value is out of range, must be positive\r\n";
                }

            } catch (NumberFormatException e) {
                return "-ERR value is not an integer or out of range\r\n";
            }

            ArrayList<String> result = new ArrayList<>();
            String[] response = new String[1];

            store.compute(key, (k, entry) -> {

                // Missing or expired key
                if (entry == null ||
                    (entry.expiryTime != -1 &&
                     System.currentTimeMillis() >= entry.expiryTime)) {

                    response[0] = hasCount
                        ? "*-1\r\n"
                        : "$-1\r\n";

                    return null;
                }

                // Wrong data type
                if (!(entry.value instanceof ArrayDeque)) {
                    response[0] =
                        "-WRONGTYPE Operation against a key holding the wrong kind of value\r\n";
                    return entry;
                }

                ArrayDeque<String> list =
                    (ArrayDeque<String>) entry.value;

                // Retrieve and remove elements
                while (result.size() < count && !list.isEmpty()) {
                    result.add(list.pollFirst());
                }

                // Delete key when the list becomes empty
                if (list.isEmpty()) {
                    return null;
                }

                return entry;
            });

            // Handle missing key or error
            if (response[0] != null) {
                return response[0];
            }

            StringBuilder sb = new StringBuilder();

            if (hasCount) {

                // Array response
                sb.append("*").append(result.size()).append("\r\n");

                for (String value : result) {

                    int length =
                        value.getBytes(StandardCharsets.UTF_8).length;

                    sb.append("$").append(length).append("\r\n");
                    sb.append(value).append("\r\n");
                }

            } else {

                // Single bulk string response
                if (result.isEmpty()) {
                    sb.append("$-1\r\n");

                } else {

                    String value = result.get(0);

                    int length =
                        value.getBytes(StandardCharsets.UTF_8).length;

                    sb.append("$").append(length).append("\r\n");
                    sb.append(value).append("\r\n");
                }
            }

            return sb.toString();
        }

        // Unknown command
        else {
            return "-ERR unknown command\r\n";
        }
    }

    // RESP parser
    public static ArrayList<String> parseRESP(InputStream input)
            throws IOException {

        String header = readLine(input);

        if (header == null) {
            return null;
        }

        if (!header.startsWith("*")) {
            throw new IOException("Invalid array header");
        }

        int count = parseLength(header.substring(1), MAX_COMMAND_ITEMS);

        ArrayList<String> parts = new ArrayList<>();

        for (int i = 0; i < count; i++) {

            String bulkHeader = readLine(input);

            if (bulkHeader == null || !bulkHeader.startsWith("$")) {
                throw new IOException("Invalid bulk header");
            }

            int length = parseLength(bulkHeader.substring(1), MAX_BULK_BYTES);

            byte[] data = input.readNBytes(length);

            if (data.length != length) {
                throw new EOFException();
            }

            if (input.read() != '\r' || input.read() != '\n') {
                throw new IOException("Invalid delimiter");
            }

            String message = new String(data, StandardCharsets.UTF_8);

            parts.add(message);
        }

        return parts;
    }

    static int parseLength(String text, int maximum) throws IOException {
        try {
            int length = Integer.parseInt(text);
            if (length < 0 || length > maximum) throw new NumberFormatException();
            return length;
        } catch (NumberFormatException e) {
            throw new IOException("Invalid RESP length", e);
        }
    }

    // Read RESP header lines
    public static String readLine(InputStream input)
            throws IOException {

        StringBuilder sb = new StringBuilder();

        while (true) {

            int b = input.read();

            if (b == -1) {

                if (sb.length() == 0) {
                    return null;
                }

                throw new EOFException();
            }

            if (b == '\r') {

                if (input.read() != '\n') {
                    throw new IOException("Invalid delimiter");
                }

                return sb.toString();
            }

            if (sb.length() >= 4096) {
                throw new IOException("RESP header too long");
            }
            sb.append((char) b);
        }
    }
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
    synchronized(executionLock){
        java.io.ByteArrayOutputStream output =
            new java.io.ByteArrayOutputStream();
        output.write("REDIS0009".getBytes(StandardCharsets.US_ASCII));

        long now = System.currentTimeMillis();
        ArrayList<java.util.Map.Entry<String, Entry>> live = new ArrayList<>();
        int expiryCount = 0;
        for(java.util.Map.Entry<String, Entry> item : store.entrySet()){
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

static void saveRdb() throws IOException {
    synchronized(executionLock){
        byte[] snapshot = createRdbSnapshot();
        java.nio.file.Path target = java.nio.file.Path.of(dir, dbfilename)
            .toAbsolutePath();
        java.nio.file.Path parent = target.getParent();
        java.nio.file.Files.createDirectories(parent);
        java.nio.file.Path temp = java.nio.file.Files.createTempFile(
            parent, "redis-", ".tmp");
        try {
            java.nio.file.Files.write(temp, snapshot);
            try {
                java.nio.file.Files.move(temp, target,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch(java.nio.file.AtomicMoveNotSupportedException e){
                java.nio.file.Files.move(temp, target,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            java.nio.file.Files.deleteIfExists(temp);
        }
    }
}

static void loadRdb() throws IOException {

    java.nio.file.Path path =
        java.nio.file.Path.of(dir, dbfilename);

    if(java.nio.file.Files.notExists(path)){
        return;
    }

    try(InputStream input =
            java.nio.file.Files.newInputStream(path)){

        store.putAll(decodeRdb(input));
    }
}
}
