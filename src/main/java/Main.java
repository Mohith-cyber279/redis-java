import java.io.IOException;
import java.io.EOFException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;

public class Main {

    static ConcurrentHashMap<String, Entry> store =
        new ConcurrentHashMap<>();

    static class Entry {
        final String value;
        final long expiryTime;

        Entry(String value, long expiryTime) {
            this.value = value;
            this.expiryTime = expiryTime;
        }
    }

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

            while (true) {
                ArrayList<String> parts = parseRESP(input);

                if (parts == null) break;
                if (parts.isEmpty()) continue;

                String command = parts.get(0);

                // PING
                if (command.equalsIgnoreCase("PING")) {

                    output.write("+PONG\r\n".getBytes());

                // ECHO
                } else if (command.equalsIgnoreCase("ECHO")) {

                    if (parts.size() != 2) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
                    }

                    String message = parts.get(1);
                    int length = message.getBytes(StandardCharsets.UTF_8).length;

                    String response = "$" + length + "\r\n" + message + "\r\n";

                    output.write(response.getBytes(StandardCharsets.UTF_8));

                // SET
                } else if (command.equalsIgnoreCase("SET")) {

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

                // GET
                } else if (command.equalsIgnoreCase("GET")) {

                    if (parts.size() != 2) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
                    }

                    String key = parts.get(1);
                    Entry entry = store.get(key);

                    if (entry == null) {

                        output.write("$-1\r\n".getBytes());

                    } else if (entry.expiryTime != -1 &&
                               System.currentTimeMillis() >= entry.expiryTime) {

                        store.remove(key, entry);
                        output.write("$-1\r\n".getBytes());

                    } else {

                        String value = entry.value;
                        int length = value.getBytes(StandardCharsets.UTF_8).length;

                        String response = "$" + length + "\r\n" + value + "\r\n";

                        output.write(response.getBytes(StandardCharsets.UTF_8));
                    }

                } else {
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

    // RESP Parser
    public static ArrayList<String> parseRESP(InputStream input)
            throws IOException {

        String header = readLine(input);

        if (header == null) return null;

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

    // Read RESP headers
    public static String readLine(InputStream input)
            throws IOException {

        StringBuilder sb = new StringBuilder();

        while (true) {

            int b = input.read();

            if (b == -1) {
                if (sb.length() == 0) return null;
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