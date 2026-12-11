import java.io.IOException;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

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
                case "load" -> {
                    if (args.length != 3) throw usage();
                    try (IndexFile file = IndexFile.open(Path.of(args[1]))) {
                        load(new BTree(file), Path.of(args[2]));
                    }
                }
                case "print" -> {
                    if (args.length != 2) throw usage();
                    try (IndexFile file = IndexFile.open(Path.of(args[1]))) {
                        Writer output = new BufferedWriter(
                                new OutputStreamWriter(System.out, StandardCharsets.UTF_8));
                        writePairs(new BTree(file), output);
                        output.flush();
                        if (System.out.checkError()) throw new IOException("Cannot write standard output.");
                    }
                }
                case "extract" -> {
                    if (args.length != 3) throw usage();
                    try (IndexFile file = IndexFile.open(Path.of(args[1]));
                            Writer output = Files.newBufferedWriter(Path.of(args[2]),
                                    StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW,
                                    StandardOpenOption.WRITE)) {
                        writePairs(new BTree(file), output);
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

    private static void load(BTree tree, Path csv) throws IOException {
        try (BufferedReader input = Files.newBufferedReader(csv, StandardCharsets.UTF_8)) {
            String line;
            long lineNumber = 0;
            while ((line = input.readLine()) != null) {
                lineNumber++;
                try {
                    int comma = line.indexOf(',');
                    if (comma < 0 || comma != line.lastIndexOf(',')) {
                        throw new IllegalArgumentException("Expected one key,value pair");
                    }
                    long key = parseInteger(line.substring(0, comma).strip());
                    long value = parseInteger(line.substring(comma + 1).strip());
                    tree.insert(key, value);
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException("CSV line " + lineNumber + ": " + ex.getMessage());
                }
            }
        }
    }

    private static void writePairs(BTree tree, Writer output) throws IOException {
        tree.forEach((key, value) -> {
            output.write(key + "," + value);
            output.write('\n');
        });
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
                + "insert <index-file> <key> <value> | search <index-file> <key> | "
                + "load <index-file> <input.csv> | print <index-file> | "
                + "extract <index-file> <output.csv>");
    }
}
