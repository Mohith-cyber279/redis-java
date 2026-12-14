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

    public static void handleClient(Socket clientSocket) {

        try {
            InputStream input = clientSocket.getInputStream();
            OutputStream output = clientSocket.getOutputStream();

            boolean inTransaction = false;
            ArrayList<ArrayList<String>> transactionQueue = new ArrayList<>();

            while (true) {

                ArrayList<String> parts = parseRESP(input);

                if (parts == null) {
                    break;
                }

                if (parts.isEmpty()) {
                    continue;
                }

                String command = parts.get(0);

                                // MULTI - Day 13
                if (command.equalsIgnoreCase("MULTI")) {

                    if (parts.size() != 1) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
                    }

                    if (inTransaction) {
                        output.write("-ERR MULTI calls can not be nested\r\n".getBytes());
                    } else {
                        inTransaction = true;
                        output.write("+OK\r\n".getBytes());
                    }

                    continue;
                }

                // Pending transaction commands
                if (command.equalsIgnoreCase("EXEC") ||
                    command.equalsIgnoreCase("DISCARD")) {
                    output.write("-ERR not implemented yet\r\n".getBytes());
                    continue;
                }

                // Command queuing
                if (inTransaction) {
                    transactionQueue.add(parts);
                    output.write("+QUEUED\r\n".getBytes(StandardCharsets.UTF_8));
                    continue;
                }

                // PING
                if (command.equalsIgnoreCase("PING")) {

                    output.write("+PONG\r\n".getBytes());
                }

                // ECHO
                else if (command.equalsIgnoreCase("ECHO")) {

                    if (parts.size() != 2) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
                    }

                    String message = parts.get(1);
                    int length = message.getBytes(StandardCharsets.UTF_8).length;

                    String response = "$" + length + "\r\n" + message + "\r\n";

                    output.write(response.getBytes(StandardCharsets.UTF_8));
                }

                // SET
                else if (command.equalsIgnoreCase("SET")) {

                    if (parts.size() != 3 && parts.size() != 5) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
                    }

                    String key = parts.get(1);
                    String value = parts.get(2);

                    long expiryTime = -1;

                    if (parts.size() == 5) {

                        if (!parts.get(3).equalsIgnoreCase("PX")) {
                            output.write("-ERR syntax error\r\n".getBytes());
                            continue;
                        }

                        try {
                            long duration = Long.parseLong(parts.get(4));

                            if (duration <= 0) {
                                output.write("-ERR invalid expire time\r\n".getBytes());
                                continue;
                            }

                            expiryTime = Math.addExact(
                                System.currentTimeMillis(), duration
                            );

                        } catch (NumberFormatException | ArithmeticException e) {
                            output.write("-ERR invalid expire time\r\n".getBytes());
                            continue;
                        }
                    }

                    store.put(key, new Entry(value, expiryTime));

                    output.write("+OK\r\n".getBytes());
                }

                // GET
                else if (command.equalsIgnoreCase("GET")) {

                    if (parts.size() != 2) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
                    }

                    String key = parts.get(1);
                    Entry entry = store.get(key);

                    if (entry == null) {
                        output.write("$-1\r\n".getBytes());
                        continue;
                    }

                    if (entry.expiryTime != -1 &&
                        System.currentTimeMillis() >= entry.expiryTime) {

                        store.remove(key, entry);

                        output.write("$-1\r\n".getBytes());
                        continue;
                    }

                    if (!(entry.value instanceof String)) {
                        output.write(
                            "-WRONGTYPE Operation against a key holding the wrong kind of value\r\n".getBytes()
                        );
                        continue;
                    }

                    String value = (String) entry.value;
                    int length = value.getBytes(StandardCharsets.UTF_8).length;

                    String response = "$" + length + "\r\n" + value + "\r\n";

                    output.write(response.getBytes(StandardCharsets.UTF_8));
                }

                // LPUSH and RPUSH
                else if (command.equalsIgnoreCase("LPUSH") ||
                         command.equalsIgnoreCase("RPUSH")) {

                    if (parts.size() < 3) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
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

                    output.write(response[0].getBytes(StandardCharsets.UTF_8));
                }

                // LRANGE
                else if (command.equalsIgnoreCase("LRANGE")) {

                    if (parts.size() != 4) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
                    }

                    String key = parts.get(1);

                    long requestedStart;
                    long requestedEnd;

                    try {
                        requestedStart = Long.parseLong(parts.get(2));
                        requestedEnd = Long.parseLong(parts.get(3));

                    } catch (NumberFormatException e) {
                        output.write(
                            "-ERR value is not an integer or out of range\r\n".getBytes()
                        );
                        continue;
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
                        output.write(error[0].getBytes(StandardCharsets.UTF_8));
                        continue;
                    }

                    StringBuilder sb = new StringBuilder();

                    sb.append("*").append(result.size()).append("\r\n");

                    for (String value : result) {

                        int length =
                            value.getBytes(StandardCharsets.UTF_8).length;

                        sb.append("$").append(length).append("\r\n");
                        sb.append(value).append("\r\n");
                    }

                    output.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                }

                // LLEN
                else if (command.equalsIgnoreCase("LLEN")) {

                    if (parts.size() != 2) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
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

                    output.write(response[0].getBytes(StandardCharsets.UTF_8));
                }

                // LPOP - Day 12
                else if (command.equalsIgnoreCase("LPOP")) {

                    if (parts.size() != 2 && parts.size() != 3) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
                    }

                    String key = parts.get(1);

                    boolean hasCount = parts.size() == 3;

                    long count;

                    try {
                        count = hasCount
                            ? Long.parseLong(parts.get(2))
                            : 1;

                        if (count < 0) {
                            output.write("-ERR value is out of range, must be positive\r\n".getBytes());
                            continue;
                        }

                    } catch (NumberFormatException e) {
                        output.write("-ERR value is not an integer or out of range\r\n".getBytes());
                        continue;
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
                        output.write(response[0].getBytes(StandardCharsets.UTF_8));
                        continue;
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

                    output.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                }

                // Unknown command
                else {
                    output.write("-ERR unknown command\r\n".getBytes());
                }
            }

        } catch (IOException e) {
            System.out.println("IOException: " + e.getMessage());

        } finally {
            try {
                clientSocket.close();

            } catch (IOException e) {
                System.out.println("IOException: " + e.getMessage());
            }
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