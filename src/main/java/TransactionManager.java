import java.util.ArrayList;

/** Per-client transaction queue; executes commands under the shared lock. */
final class TransactionManager {
    private boolean inTransaction = false;
    private boolean transactionError = false;
    private final ArrayList<ArrayList<String>> transactionQueue = new ArrayList<>();

    boolean isActive() { return inTransaction; }

    String execute(ArrayList<String> parts) {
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
                    synchronized (ServerState.executionLock) {
                        ArrayList<String[]> mutations = new ArrayList<>();
                        for (ArrayList<String> cmd : transactionQueue) {
                            String result = CommandExecutor.executeClientCommand(cmd);
                            receipt.append(result);
                            String[] mutation = ReplicationManager.replicationMutation(cmd, result);
                            if (mutation != null) mutations.add(mutation);
                        }
                        if (!mutations.isEmpty()) {
                            mutations.add(0, new String[]{"MULTI"});
                            mutations.add(new String[]{"EXEC"});
                            ReplicationManager.propagateBatch(mutations);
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
            String error = CommandExecutor.validateCommand(parts);
            if (error != null) {
                transactionError = true;
                response = error;
            } else {
                transactionQueue.add(parts);
                response = "+QUEUED\r\n";
            }
        } else {
            synchronized (ServerState.executionLock) {
                response = CommandExecutor.executeClientCommand(parts);
                ReplicationManager.propagateIfNeeded(parts, response);
            }
        }
        return response;
    }
}
