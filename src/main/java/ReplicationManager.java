import java.io.IOException;
import java.io.EOFException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/** Primary/replica handshake, synchronization and mutation propagation. */
final class ReplicationManager {
    static final String replicationId =
        java.util.UUID.randomUUID().toString().replace("-", "")
        + java.util.UUID.randomUUID().toString()
        .replace("-", "").substring(0, 8);

    static volatile long replicationOffset = 0;
    static final java.util.concurrent.CopyOnWriteArrayList<OutputStream>
        replicaOutputs = new java.util.concurrent.CopyOnWriteArrayList<>();

    static void connectToMaster() {
        try (Socket masterSocket = new Socket(ServerState.masterHost, ServerState.masterPort)) {

            InputStream input = new java.io.BufferedInputStream(masterSocket.getInputStream());
            OutputStream output = masterSocket.getOutputStream();

            RespCodec.sendCommand(output, "PING");
            RespCodec.expectReply(input, "+PONG");

            RespCodec.sendCommand(output, "REPLCONF",
                "listening-port", String.valueOf(ServerState.port));
            RespCodec.expectReply(input, "+OK");

            RespCodec.sendCommand(output, "REPLCONF", "capa", "psync2");
            RespCodec.expectReply(input, "+OK");

            RespCodec.sendCommand(output, "PSYNC", "?", "-1");

            String reply = RespCodec.readLine(input);

            if (reply == null || !reply.startsWith("+FULLRESYNC ")) {
                throw new IOException("Unexpected PSYNC response: " + reply);
            }

            String snapshotHeader = RespCodec.readLine(input);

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
                RdbCodec.decodeRdb(new java.io.ByteArrayInputStream(snapshot));
            synchronized (ServerState.executionLock) {
                DataStore.store.clear();
                DataStore.store.putAll(restored);
            }

            // Receive and execute commands propagated by the primary.
            ArrayList<ArrayList<String>> pending = null;
            while (true) {
                ArrayList<String> parts = RespCodec.parseRESP(input);
                if (parts == null) break;
                if (parts.isEmpty()) continue;
                String command = parts.get(0);
                if (command.equalsIgnoreCase("MULTI")) {
                    pending = new ArrayList<>();
                } else if (command.equalsIgnoreCase("EXEC") && pending != null) {
                    synchronized (ServerState.executionLock) {
                        for (ArrayList<String> mutation : pending) CommandExecutor.executeCommand(mutation);
                    }
                    pending = null;
                } else if (pending != null) {
                    pending.add(parts);
                } else {
                    synchronized (ServerState.executionLock) {
                        CommandExecutor.executeCommand(parts);
                    }
                }
            }

        } catch (IOException e) {
            System.out.println("Replication error: " + e.getMessage());
        }
    }

    static boolean isWriteCommand(String command) {
        return command.equalsIgnoreCase("SET") ||
            command.equalsIgnoreCase("LPUSH") ||
            command.equalsIgnoreCase("RPUSH") ||
            command.equalsIgnoreCase("LPOP");
    }

    // Return only successful mutations. Send absolute expiry deadlines so
    // network delay does not accidentally extend a key's lifetime.
    static String[] replicationMutation(ArrayList<String> parts, String response) {
        if (!ServerState.role.equals("master") || response.startsWith("-") ||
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
            Entry entry = DataStore.store.get(parts.get(1));
            return new String[]{"SET", parts.get(1), parts.get(2),
                    "PXAT", String.valueOf(entry.expiryTime)};
        }
        return parts.toArray(new String[0]);
    }

    static void propagateBatch(java.util.List<String[]> commands) {
        if (commands.isEmpty()) return;
        try {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            for (String[] command : commands) RespCodec.sendCommand(bytes, command);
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

    static void serveReplica(InputStream input, OutputStream output) throws IOException {
        synchronized (ServerState.executionLock) {
            String fullResync = "+FULLRESYNC "
                + replicationId + " "
                + replicationOffset + "\r\n";

            byte[] snapshot = RdbCodec.createRdbSnapshot();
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
    }
}
