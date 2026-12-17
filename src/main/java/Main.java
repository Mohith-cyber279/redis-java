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

    static ConcurrentHashMap<String, Entry> store =
        new ConcurrentHashMap<>();

    public static void main(String[] args) {

        ServerSocket serverSocket = null;

        try {
            serverSocket = new ServerSocket(6379);
            serverSocket.setReuseAddress(true);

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

    static final Object executionLock = new Object();

    public static void handleClient(Socket clientSocket) {
        try (Socket socket = clientSocket) {
            InputStream input = socket.getInputStream();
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
                                for (ArrayList<String> cmd : transactionQueue) {
                                    receipt.append(executeCommand(cmd));
                                }
                            }
                            response = receipt.toString();
                        }
                        transactionQueue.clear();
                        inTransaction = false;
                        transactionError = false;
                    }
                } 
                else if (command.equalsIgnoreCase("DISCARD")) {

                if (parts.size() != 1) {
                if (inTransaction) {
                     transactionFailed = true;
                }
                response = "-ERR wrong number of arguments\r\n";

                } else if (!inTransaction) {
                response = "-ERR DISCARD without MULTI\r\n";

                } else {
                transactionQueue.clear();
                inTransaction = false;
                transactionFailed = false;
                response = "+OK\r\n";
               }
}
else if (inTransaction) {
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
                        response = executeCommand(parts);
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
            case "SET": valid = n >= 3; break;
            case "LPUSH": case "RPUSH": valid = n >= 3; break;
            case "LRANGE": valid = n == 4; break;
            case "LPOP": valid = n == 2 || n == 3; break;
            default: return "-ERR unknown command '" + parts.get(0).replace('\r', ' ').replace('\n', ' ') + "'\r\n";
        }
        return valid ? null : "-ERR wrong number of arguments for '" + command.toLowerCase(java.util.Locale.ROOT) + "' command\r\n";
    }

    static String executeCommand(ArrayList<String> parts) {
        String command = parts.get(0);
        // PING
        if (command.equalsIgnoreCase("PING")) {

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

        // SET
        else if (command.equalsIgnoreCase("SET")) {

            if (parts.size() != 3 && parts.size() != 5) {
                return "-ERR wrong number of arguments\r\n";
            }

            String key = parts.get(1);
            String value = parts.get(2);

            long expiryTime = -1;

            if (parts.size() == 5) {

                if (!parts.get(3).equalsIgnoreCase("PX")) {
                    return "-ERR syntax error\r\n";
                }

                try {
                    long duration = Long.parseLong(parts.get(4));

                    if (duration <= 0) {
                        return "-ERR invalid expire time\r\n";
                    }

                    expiryTime = Math.addExact(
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

        int count = Integer.parseInt(header.substring(1));

        ArrayList<String> parts = new ArrayList<>();

        for (int i = 0; i < count; i++) {

            String bulkHeader = readLine(input);

            if (bulkHeader == null || !bulkHeader.startsWith("$")) {
                throw new IOException("Invalid bulk header");
            }

            int length = Integer.parseInt(bulkHeader.substring(1));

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

            sb.append((char) b);
        }
    }
}