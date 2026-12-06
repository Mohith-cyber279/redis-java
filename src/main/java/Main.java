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
    static ConcurrentHashMap<String, String> store =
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

            while (true) {

                ArrayList<String> parts = parseRESP(input);

                if (parts == null) {
                    break;
                }

                if (parts.isEmpty()) {
                    continue;
                }

                String command = parts.get(0);

                if (command.equalsIgnoreCase("PING")) {

                    output.write("+PONG\r\n".getBytes(StandardCharsets.UTF_8));

                } else if (command.equalsIgnoreCase("ECHO") && parts.size() == 2) {

                    String message = parts.get(1);
                    int length = message.getBytes(StandardCharsets.UTF_8).length;

                    String response = "$" + length + "\r\n"
                                      + message + "\r\n";

                    output.write(response.getBytes(StandardCharsets.UTF_8));

                } 
                else if (command.equalsIgnoreCase("SET")) {
                    if (parts.size() != 3) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
                    }
                    String key = parts.get(1);
                    String value = parts.get(2);

                    store.put(key, value);
                    output.write("+OK\r\n".getBytes());
                }
                else if (command.equalsIgnoreCase("GET")) {
                    if (parts.size() != 2) {
                        output.write("-ERR wrong number of arguments\r\n".getBytes());
                        continue;
                    }
                    String key = parts.get(1);
                    String value = store.get(key);

                    if (value == null) {
                        output.write("$-1\r\n".getBytes());
                    } else {
                        int length = value.getBytes(StandardCharsets.UTF_8).length;
                        String response = "$" + length + "\r\n"
                                          + value + "\r\n";
                        output.write(response.getBytes(StandardCharsets.UTF_8));
                    }
                }

                else {
                    output.write("-ERR invalid command\r\n"
                                 .getBytes(StandardCharsets.UTF_8));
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

    public static String readLine(InputStream input) throws IOException {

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

    public static ArrayList<String> parseRESP(InputStream input) throws IOException {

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
}