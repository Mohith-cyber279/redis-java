import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory storage, expiry checks, string commands and list operations. */
@SuppressWarnings("unchecked")
final class DataStore {
    static final ConcurrentHashMap<String, Entry> store = new ConcurrentHashMap<>();

    static String keys(ArrayList<String> parts) {
        if(parts.size() != 2){
            return "-ERR wrong number of arguments\r\n";
        }

        if(!parts.get(1).equals("*")){
            return "-ERR unsupported pattern\r\n";
        }

        ArrayList<String> keys = new ArrayList<>();

        for(String key : store.keySet()){

            Entry entry = store.get(key);

            if(entry == null){
                continue;
            }

            if(entry.expiryTime != -1 &&
                System.currentTimeMillis() >= entry.expiryTime){

                store.remove(key, entry);
                continue;
            }

            keys.add(key);
        }

        StringBuilder sb = new StringBuilder();

        sb.append("*").append(keys.size()).append("\r\n");

        for(String key : keys){

            int length =
                key.getBytes(StandardCharsets.UTF_8).length;

            sb.append("$").append(length).append("\r\n");
            sb.append(key).append("\r\n");
        }

        return sb.toString();
    }

    static String set(ArrayList<String> parts) {
        if (parts.size() != 3 && parts.size() != 5) {
            return "-ERR wrong number of arguments\r\n";
        }

        String key = parts.get(1);
        String value = parts.get(2);

        long expiryTime = -1;

        if (parts.size() == 5) {

            boolean absolute = parts.get(3).equalsIgnoreCase("PXAT");
            if (!absolute && !parts.get(3).equalsIgnoreCase("PX")) {
                return "-ERR syntax error\r\n";
            }

            try {
                long duration = Long.parseLong(parts.get(4));

                if (duration <= 0) {
                    return "-ERR invalid expire time\r\n";
                }

                expiryTime = absolute ? duration : Math.addExact(
                    System.currentTimeMillis(), duration
                    );

            } catch (NumberFormatException | ArithmeticException e) {
                return "-ERR invalid expire time\r\n";
            }
        }

        store.put(key, new Entry(value, expiryTime));

        return "+OK\r\n";
    }

    static String get(ArrayList<String> parts) {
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

    static String push(ArrayList<String> parts, String command) {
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

    static String range(ArrayList<String> parts) {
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

    static String length(ArrayList<String> parts) {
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

    static String pop(ArrayList<String> parts) {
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
}
