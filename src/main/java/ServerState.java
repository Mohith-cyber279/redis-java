/** Process-wide configuration and shared command execution lock. */
final class ServerState {
    static int port = 6379;
    static String role = "master";
    static String masterHost = null;
    static int masterPort = 0;
    static String dir = ".";
    static String dbfilename = "dump.rdb";
    static final Object executionLock = new Object();
}
