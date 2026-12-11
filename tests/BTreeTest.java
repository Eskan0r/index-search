import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/** Checks searches against a map and independently decodes the on-disk tree. */
public final class BTreeTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("index-tree-test-");
        try {
            splitBoundary(directory.resolve("boundary.idx"));
            List<Long> ascending = new ArrayList<>();
            for (long i = 0; i < 2500; i++) ascending.add(i);
            exercise(directory.resolve("ascending.idx"), ascending);
            List<Long> descending = new ArrayList<>(ascending);
            Collections.reverse(descending);
            exercise(directory.resolve("descending.idx"), descending);
            List<Long> random = new ArrayList<>();
            for (long i = -3000; i < 3000; i++) random.add(i);
            random.add(Long.MIN_VALUE);
            random.add(Long.MAX_VALUE);
            Collections.shuffle(random, new Random(4348));
            exercise(directory.resolve("random.idx"), random);
            System.out.println("Passed " + checks + " B-tree checks across 11,022 insertions.");
        } finally {
            try (var files = Files.list(directory)) {
                for (Path file : files.toList()) Files.delete(file);
            }
            Files.delete(directory);
        }
    }

    private static void splitBoundary(Path path) throws IOException {
        IndexFile.create(path);
        Map<Long, Long> expected = new TreeMap<>();
        try (IndexFile file = IndexFile.open(path)) {
            BTree tree = new BTree(file);
            for (long key = -9; key <= 9; key++) {
                tree.insert(key, key);
                expected.put(key, key);
            }
            check(file.nextBlockId() == 2, "19 pairs fit in one node");
            check(Long.valueOf(0).equals(tree.search(0)), "zero value is found");
            byte[] before = Files.readAllBytes(path);
            try {
                tree.insert(0, 17);
                throw new AssertionError("duplicate zero value accepted");
            } catch (IllegalArgumentException expectedError) {
                check(Arrays.equals(before, Files.readAllBytes(path)),
                        "duplicate in full root does not split or overwrite");
            }
            tree.insert(10, Long.MIN_VALUE);
            expected.put(10L, Long.MIN_VALUE);
            check(file.nextBlockId() == 4, "20th pair creates new root and sibling");
        }
        check(verifyDisk(path, expected) == 1, "first split has two leaf children");
        ByteBuffer raw = ByteBuffer.wrap(Files.readAllBytes(path));
        int rootOffset = Math.toIntExact(raw.getLong(8) * 512);
        check(raw.getLong(rootOffset + 16) == 1 && raw.getLong(rootOffset + 24) == 0,
                "median key promoted to root");
    }

    private static void exercise(Path path, List<Long> keys) throws IOException {
        IndexFile.create(path);
        try (IndexFile file = IndexFile.open(path)) {
            check(new BTree(file).search(0) == null, "empty search");
        }
        Map<Long, Long> expected = new TreeMap<>();
        // Reopen between batches, checking that no in-memory state is required.
        for (int start = 0; start < keys.size(); start += 100) {
            try (IndexFile file = IndexFile.open(path)) {
                BTree tree = new BTree(file);
                for (int i = start; i < Math.min(start + 100, keys.size()); i++) {
                    long key = keys.get(i);
                    long value = key ^ 0x1020304050607080L;
                    tree.insert(key, value);
                    expected.put(key, value);
                    check(Long.valueOf(value).equals(tree.search(key)), "immediate search " + key);
                }
            }
            verifyDisk(path, expected);
        }
        byte[] before = Files.readAllBytes(path);
        try (IndexFile file = IndexFile.open(path)) {
            BTree tree = new BTree(file);
            for (var pair : expected.entrySet()) {
                check(pair.getValue().equals(tree.search(pair.getKey())), "persisted search");
            }
            check(tree.search(Long.MAX_VALUE - 1) == null, "missing high key");
            check(tree.search(Long.MIN_VALUE + 1) == null, "missing low key");
            try {
                tree.insert(keys.get(0), 123);
                throw new AssertionError("duplicate accepted");
            } catch (IllegalArgumentException expectedError) {
                check(Arrays.equals(before, Files.readAllBytes(path)), "duplicate preserves all bytes");
            }
        }
        // The ascending/descending inputs force height >= 3 and internal splits.
        check(verifyDisk(path, expected) >= 2, "root and internal splits exercised");
    }

    private static int verifyDisk(Path path, Map<Long, Long> expected) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        ByteBuffer raw = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        long root = raw.getLong(8);
        long next = raw.getLong(16);
        check(next * 512 == bytes.length, "next block matches file size");
        Map<Long, Long> actual = new TreeMap<>();
        Set<Long> visited = new HashSet<>();
        int[] leafDepth = {-1};
        inspect(raw, root, 0, null, null, 0, leafDepth, visited, actual);
        check(visited.size() == next - 1, "all allocated blocks are reachable exactly once");
        check(actual.equals(expected), "independent disk traversal matches map");
        return leafDepth[0];
    }

    private static void inspect(ByteBuffer raw, long id, long parent, Long lower, Long upper,
            int depth, int[] leafDepth, Set<Long> visited, Map<Long, Long> actual) {
        check(id > 0 && id < raw.capacity() / 512 && visited.add(id), "valid unique block");
        int offset = Math.toIntExact(id * 512);
        check(raw.getLong(offset) == id, "stored node ID");
        check(raw.getLong(offset + 8) == parent, "stored parent ID");
        long count = raw.getLong(offset + 16);
        check(count >= (parent == 0 ? 1 : 9) && count <= 19, "degree-10 occupancy");
        boolean leaf = raw.getLong(offset + 328) == 0;
        Long previous = lower;
        for (int i = 0; i < count; i++) {
            long key = raw.getLong(offset + 24 + i * 8);
            long value = raw.getLong(offset + 176 + i * 8);
            check((previous == null || key > previous) && (upper == null || key < upper),
                    "subtree key bounds");
            check(actual.put(key, value) == null, "unique keys");
            if (!leaf) {
                inspect(raw, raw.getLong(offset + 328 + i * 8), id,
                        previous, key, depth + 1, leafDepth, visited, actual);
            }
            previous = key;
        }
        if (leaf) {
            if (leafDepth[0] == -1) leafDepth[0] = depth;
            check(leafDepth[0] == depth, "equal leaf depth");
            for (int i = 0; i < 20; i++) {
                check(raw.getLong(offset + 328 + i * 8) == 0, "leaf has no children");
            }
        } else {
            inspect(raw, raw.getLong(offset + 328 + (int) count * 8), id,
                    previous, upper, depth + 1, leafDepth, visited, actual);
        }
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        checks++;
    }
}
