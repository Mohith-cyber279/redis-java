import java.io.IOException;
import java.io.InputStream;

/** Disk snapshot saving and startup recovery. */
final class PersistenceManager {
    static void saveRdb() throws IOException {
        synchronized(ServerState.executionLock){
            byte[] snapshot = RdbCodec.createRdbSnapshot();
            java.nio.file.Path target = java.nio.file.Path.of(ServerState.dir, ServerState.dbfilename)
                .toAbsolutePath();
            java.nio.file.Path parent = target.getParent();
            java.nio.file.Files.createDirectories(parent);
            java.nio.file.Path temp = java.nio.file.Files.createTempFile(
                parent, "redis-", ".tmp");
            try {
                java.nio.file.Files.write(temp, snapshot);
                try {
                    java.nio.file.Files.move(temp, target,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch(java.nio.file.AtomicMoveNotSupportedException e){
                    java.nio.file.Files.move(temp, target,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                java.nio.file.Files.deleteIfExists(temp);
            }
        }
    }

    static void loadRdb() throws IOException {

        java.nio.file.Path path =
            java.nio.file.Path.of(ServerState.dir, ServerState.dbfilename);

        if(java.nio.file.Files.notExists(path)){
            return;
        }

        try(InputStream input =
            java.nio.file.Files.newInputStream(path)){

            DataStore.store.putAll(RdbCodec.decodeRdb(input));
        }
    }
}
