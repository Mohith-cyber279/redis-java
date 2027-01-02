import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

/** Application entry point, configuration and connection accept loop. */
public final class Main {
    public static void main(String[] args) {

        for (int i = 0; i < args.length; i++) {

            if (args[i].equals("--port")) {

                ServerState.port = Integer.parseInt(args[++i]);

            } else if (args[i].equals("--replicaof")) {

                String[] primary = args[++i].trim().split("\\s+");

                ServerState.masterHost = primary[0];
                ServerState.masterPort = Integer.parseInt(primary.length == 2 ? primary[1] : args[++i]);

                ServerState.role = "slave";

            } else if (args[i].equals("--dir")) {
                ServerState.dir = args[++i];

            } else if (args[i].equals("--dbfilename")) {
                ServerState.dbfilename = args[++i];
            }
        }

        ServerSocket serverSocket = null;

        try {
            PersistenceManager.loadRdb();

            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new java.net.InetSocketAddress(ServerState.port));

            if (ServerState.role.equals("slave")) {
                Thread replicationThread =
                    new Thread(() -> ReplicationManager.connectToMaster());

                replicationThread.start();
            }

            while (true) {
                Socket clientSocket = serverSocket.accept();

                Thread t = new Thread(() -> ClientHandler.handleClient(clientSocket));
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
}
