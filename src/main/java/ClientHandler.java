import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/** Owns one connected socket, its request loop and its transaction state. */
final class ClientHandler {
    public static void handleClient(Socket clientSocket) {
        try (Socket socket = clientSocket) {
            InputStream input = new java.io.BufferedInputStream(socket.getInputStream());
            OutputStream output = socket.getOutputStream();
            TransactionManager transaction = new TransactionManager();
            while (true) {
                ArrayList<String> parts = RespCodec.parseRESP(input);
                if (parts == null) break;
                if (parts.isEmpty()) continue;
                String command = parts.get(0);
                if (!transaction.isActive() && command.equalsIgnoreCase("REPLCONF")) {
                    output.write("+OK\r\n".getBytes(StandardCharsets.UTF_8));
                    output.flush();
                    continue;
                }
                if (!transaction.isActive() && command.equalsIgnoreCase("PSYNC")) {
                    ReplicationManager.serveReplica(input, output);
                    break;
                }
                String response = transaction.execute(parts);
                output.write(response.getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            System.out.println("IOException: " + e.getMessage());
        }
    }
}
