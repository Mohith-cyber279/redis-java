import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/** Command validation, read-only replica checks, dispatch and diagnostics. */
final class CommandExecutor {
    static String executeClientCommand(ArrayList<String> parts) {
        String error = validateCommand(parts);
        if (error != null) return error;
        if (ServerState.role.equals("slave") && ReplicationManager.isWriteCommand(parts.get(0))) {
            return "-READONLY You can't write against a read only replica.\r\n";
        }
        return executeCommand(parts);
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
        if (command.equalsIgnoreCase("PING")) return ping(parts);
        if (command.equalsIgnoreCase("ECHO")) return echo(parts);
        if (command.equalsIgnoreCase("INFO")) return info();
        if (command.equalsIgnoreCase("CONFIG")) return config(parts);
        if (command.equalsIgnoreCase("KEYS")) return DataStore.keys(parts);
        if (command.equalsIgnoreCase("SAVE")) return save(parts);
        if (command.equalsIgnoreCase("SET")) return DataStore.set(parts);
        if (command.equalsIgnoreCase("GET")) return DataStore.get(parts);
        if (command.equalsIgnoreCase("LPUSH") || command.equalsIgnoreCase("RPUSH")) {
            return DataStore.push(parts, command);
        }
        if (command.equalsIgnoreCase("LRANGE")) return DataStore.range(parts);
        if (command.equalsIgnoreCase("LLEN")) return DataStore.length(parts);
        if (command.equalsIgnoreCase("LPOP")) return DataStore.pop(parts);
        return "-ERR unknown command\r\n";
    }

    static String ping(ArrayList<String> parts) {
        if (parts.size() == 2) {
            String message = parts.get(1);
            return "$" + message.getBytes(StandardCharsets.UTF_8).length +
                "\r\n" + message + "\r\n";
        }
        return "+PONG\r\n";
    }

    static String echo(ArrayList<String> parts) {
        if (parts.size() != 2) {
            return "-ERR wrong number of arguments\r\n";
        }

        String message = parts.get(1);
        int length = message.getBytes(StandardCharsets.UTF_8).length;

        String response = "$" + length + "\r\n" + message + "\r\n";

        return response;
    }

    static String info() {
        String info = "role:" + ServerState.role + "\r\n"
            + "master_replid:" + ReplicationManager.replicationId + "\r\n"
            + "master_repl_offset:" + ReplicationManager.replicationOffset + "\r\n";

        int length =
            info.getBytes(StandardCharsets.UTF_8).length;

        return "$" + length + "\r\n" + info + "\r\n";
    }

    static String config(ArrayList<String> parts) {
        if(parts.size() != 3 ||
            !parts.get(1).equalsIgnoreCase("GET")){

            return "-ERR syntax error\r\n";
        }

        String parameter = parts.get(2)
            .toLowerCase(java.util.Locale.ROOT);

        String value;

        if(parameter.equals("dir")){
            value = ServerState.dir;
        }
        else if(parameter.equals("dbfilename")){
            value = ServerState.dbfilename;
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

    static String save(ArrayList<String> parts) {
        if(parts.size() != 1){
            return "-ERR wrong number of arguments for 'save' command\r\n";
        }
        try {
            PersistenceManager.saveRdb();
            return "+OK\r\n";
        } catch(IOException e){
            System.out.println("RDB save error: " + e.getMessage());
            return "-ERR unable to save RDB\r\n";
        }
    }
}
