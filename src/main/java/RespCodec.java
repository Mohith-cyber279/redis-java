import java.io.IOException;
import java.io.EOFException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/** RESP2 framing, request encoding and defensive parsing. */
final class RespCodec {
    static final int MAX_BULK_BYTES = 64 * 1024 * 1024;
    static final int MAX_COMMAND_ITEMS = 100_000;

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
}
