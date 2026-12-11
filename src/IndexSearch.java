import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** Command-line entry point. Each invocation performs one operation. */
public final class IndexSearch {
    private IndexSearch() {}

    public static void main(String[] args) {
        try {
            if (args.length == 0) throw usage();
            switch (args[0]) {
                case "create" -> {
                    if (args.length != 2) throw usage();
                    IndexFile.create(Path.of(args[1]));
                }
                case "insert" -> {
                    if (args.length != 4) throw usage();
                    long key = parseInteger(args[2]);
                    long value = parseInteger(args[3]);
                    try (IndexFile file = IndexFile.open(Path.of(args[1]))) {
                        new BTree(file).insert(key, value);
                    }
                }
                case "search" -> {
                    if (args.length != 3) throw usage();
                    long key = parseInteger(args[2]);
                    try (IndexFile file = IndexFile.open(Path.of(args[1]))) {
                        Long value = new BTree(file).search(key);
                        if (value == null) throw new IllegalArgumentException("Key not found: " + key);
                        System.out.println(key + "," + value);
                    }
                }
                default -> throw usage();
            }
        } catch (FileAlreadyExistsException ex) {
            System.err.println("Error: file already exists: " + ex.getFile());
            System.exit(1);
        } catch (InvalidPathException ex) {
            System.err.println("Error: invalid file path: " + ex.getInput());
            System.exit(1);
        } catch (IOException | IllegalArgumentException ex) {
            System.err.println("Error: " + ex.getMessage());
            System.exit(1);
        }
    }

    private static long parseInteger(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Expected a signed 64-bit integer: " + text);
        }
    }

    private static IllegalArgumentException usage() {
        return new IllegalArgumentException("Usage: IndexSearch create <index-file> | "
                + "insert <index-file> <key> <value> | search <index-file> <key>");
    }
}
