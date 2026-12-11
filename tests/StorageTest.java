import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Standalone checks; no test framework or assertions flag required. */
public final class StorageTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("index-storage-test-");
        try {
            Path index = directory.resolve("sample.idx");
            IndexFile.create(index);
            byte[] empty = Files.readAllBytes(index);
            check(empty.length == 512, "empty index occupies one block");
            check(new String(empty, 0, 8, StandardCharsets.US_ASCII).equals("4348PRJ3"),
                    "magic bytes");
            ByteBuffer header = ByteBuffer.wrap(empty).order(ByteOrder.BIG_ENDIAN);
            check(header.getLong(8) == 0 && header.getLong(16) == 1, "empty header IDs");
            check(allZero(empty, 24, 512), "unused header bytes are zero");
            try {
                IndexFile.create(index);
                throw new AssertionError("existing destination accepted");
            } catch (FileAlreadyExistsException expected) {
                check(Arrays.equals(empty, Files.readAllBytes(index)),
                        "existing file preserved byte for byte");
            }
            try (IndexFile file = IndexFile.open(index)) {
                check(file.rootId() == 0 && file.nextBlockId() == 1, "reopen empty file");
                BTreeNode node = file.appendNode(0);
                node.keyCount = 2;
                node.keys[0] = Long.MIN_VALUE;
                node.keys[1] = Long.MAX_VALUE;
                node.values[0] = 0x0102030405060708L;
                node.values[1] = -17;
                file.writeNode(node);
                file.setRootId(node.id);
            }
            byte[] saved = Files.readAllBytes(index);
            check(saved.length == 1024, "node appended as a full block");
            ByteBuffer raw = ByteBuffer.wrap(saved).order(ByteOrder.BIG_ENDIAN);
            check(raw.getLong(8) == 1 && raw.getLong(16) == 2, "header updated on disk");
            check(raw.getLong(512) == 1 && raw.getLong(520) == 0
                    && raw.getLong(528) == 2, "node header offsets");
            check(raw.getLong(536) == Long.MIN_VALUE && raw.getLong(544) == Long.MAX_VALUE,
                    "key array offset and signed limits");
            check(raw.getLong(688) == 0x0102030405060708L && raw.getLong(696) == -17,
                    "value array offset");
            check(saved[688] == 1 && saved[695] == 8, "big-endian byte order");
            check(allZero(saved, 840, 1000), "20 zero leaf child pointers");
            check(allZero(saved, 1000, 1024), "unused node bytes are zero");
            try (IndexFile file = IndexFile.open(index)) {
                BTreeNode node = file.readNode(file.rootId());
                check(node.id == 1 && node.parentId == 0 && node.keyCount == 2
                        && node.isLeaf() && node.keys[0] == Long.MIN_VALUE
                        && node.keys[1] == Long.MAX_VALUE && node.values[1] == -17,
                        "node round trip after reopening");
            }

            reject(directory, "empty", new byte[0]);
            reject(directory, "short", Arrays.copyOf(empty, 511));
            reject(directory, "unaligned", Arrays.copyOf(empty, 513));
            byte[] corrupt = empty.clone();
            corrupt[0] = 'X';
            reject(directory, "magic", corrupt);
            corrupt = empty.clone();
            ByteBuffer.wrap(corrupt).putLong(16, 2);
            reject(directory, "next-id", corrupt);
            corrupt = empty.clone();
            ByteBuffer.wrap(corrupt).putLong(8, 1);
            reject(directory, "root-id", corrupt);
            corrupt = saved.clone();
            ByteBuffer.wrap(corrupt).putLong(512, 2);
            reject(directory, "node-id", corrupt);
            corrupt = saved.clone();
            ByteBuffer.wrap(corrupt).putLong(528, 20);
            reject(directory, "key-count", corrupt);
            corrupt = saved.clone();
            ByteBuffer.wrap(corrupt).putLong(544, Long.MIN_VALUE);
            reject(directory, "key-order", corrupt);
            corrupt = saved.clone();
            ByteBuffer.wrap(corrupt).putLong(840, 1);
            reject(directory, "self-child", corrupt);
            corrupt = saved.clone();
            ByteBuffer.wrap(corrupt).putLong(520, 1);
            reject(directory, "self-parent", corrupt);
            try {
                IndexFile.open(directory.resolve("missing.idx"));
                throw new AssertionError("missing file accepted");
            } catch (IOException expected) {
                check(!Files.exists(directory.resolve("missing.idx")),
                        "open does not create missing files");
            }
            System.out.println("Passed " + checks + " storage checks.");
        } finally {
            // Delete only the files in the temporary directory created by this test.
            try (var files = Files.list(directory)) {
                for (Path file : files.toList()) Files.delete(file);
            }
            Files.delete(directory);
        }
    }

    private static void reject(Path directory, String name, byte[] data) throws IOException {
        Path path = directory.resolve(name + ".idx");
        Files.write(path, data);
        try (IndexFile file = IndexFile.open(path)) {
            throw new AssertionError("accepted corrupt file: " + name + ", root " + file.rootId());
        } catch (IOException expected) {
            check(Arrays.equals(data, Files.readAllBytes(path)), "reject and preserve " + name);
        }
    }

    private static boolean allZero(byte[] bytes, int start, int end) {
        for (int i = start; i < end; i++) if (bytes[i] != 0) return false;
        return true;
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        checks++;
    }
}
