import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/** End-to-end tests launch the actual CLI in separate Java processes. */
public final class CliTest {
    private static int checks;
    private static Path directory;

    private record Result(int exit, String output, String error) {}

    public static void main(String[] args) throws Exception {
        directory = Files.createTempDirectory("index cli test ");
        try {
            Path index = directory.resolve("original index.idx");
            ok("create", index.toString());
            check(ok("print", index.toString()).output().isEmpty(), "empty print");
            Path emptyExport = directory.resolve("empty.csv");
            ok("extract", index.toString(), emptyExport.toString());
            check(Files.size(emptyExport) == 0, "empty extraction");
            ok("load", index.toString(), emptyExport.toString());
            check(Files.size(index) == 512, "empty load keeps empty tree");

            Map<Long, Long> expected = new TreeMap<>();
            List<Long> keys = new ArrayList<>();
            for (long key = -1500; key < 1500; key++) keys.add(key);
            keys.add(Long.MIN_VALUE);
            keys.add(Long.MAX_VALUE);
            Collections.shuffle(keys, new Random(4348));
            StringBuilder csv = new StringBuilder();
            for (long key : keys) {
                long value = key == 0 ? 0 : ~key;
                csv.append("  ").append(key).append(" , ").append(value).append(" \r\n");
                expected.put(key, value);
            }
            Path input = directory.resolve("input pairs.csv");
            Files.writeString(input, csv);
            ok("load", index.toString(), input.toString());
            StringBuilder ordered = new StringBuilder();
            for (var pair : expected.entrySet()) {
                ordered.append(pair.getKey()).append(',').append(pair.getValue()).append('\n');
            }
            byte[] snapshot = Files.readAllBytes(index);
            check(ok("print", index.toString()).output().equals(ordered.toString()),
                    "print sorted complete multi-level tree");
            check(ok("search", index.toString(), "0").output().strip().equals("0,0"), "zero pair");
            check(ok("search", index.toString(), Long.toString(Long.MIN_VALUE)).output().strip()
                    .equals(Long.MIN_VALUE + "," + Long.MAX_VALUE), "signed minimum pair");
            check(ok("search", index.toString(), Long.toString(Long.MAX_VALUE)).output().strip()
                    .equals(Long.MAX_VALUE + "," + Long.MIN_VALUE), "signed maximum pair");
            Path export = directory.resolve("export pairs.csv");
            ok("extract", index.toString(), export.toString());
            check(Files.readString(export).equals(ordered.toString()), "exact extraction output");
            error("already exists", "extract", index.toString(), export.toString());
            check(Files.readString(export).equals(ordered.toString()), "existing export preserved");
            error("already exists", "extract", index.toString(), index.toString());
            error("already exists", "create", index.toString());
            error("Key already exists", "insert", index.toString(), "0", "17");
            error("Key not found", "search", index.toString(), "99999");
            error("signed 64-bit", "insert", index.toString(), "text", "1");
            error("signed 64-bit", "insert", index.toString(), "1", "9223372036854775808");
            error("signed 64-bit", "search", index.toString(), "-9223372036854775809");
            error("Error:", "load", index.toString(), directory.resolve("absent.csv").toString());
            check(Arrays.equals(snapshot, Files.readAllBytes(index)),
                    "reads and rejected operations preserve original index");

            Path copy = directory.resolve("copy.idx");
            ok("create", copy.toString());
            ok("load", copy.toString(), export.toString());
            check(ok("print", copy.toString()).output().equals(ordered.toString()),
                    "extract/load round trip");

            Path missing = directory.resolve("missing.idx");
            for (String[] command : indexCommands(missing)) {
                error("Error:", command);
                check(!Files.exists(missing), "missing index not created");
            }
            check(!Files.exists(directory.resolve("should not exist.csv")),
                    "invalid index does not create export");

            Path invalid = directory.resolve("invalid.idx");
            Files.write(invalid, new byte[512]);
            for (String[] command : indexCommands(invalid)) error("Invalid index file", command);
            check(Arrays.equals(new byte[512], Files.readAllBytes(invalid)), "invalid file preserved");
            byte[] badRoot = snapshot.clone();
            ByteBuffer.wrap(badRoot).putLong(8, badRoot.length / 512);
            Files.write(invalid, badRoot);
            error("Invalid index file", "print", invalid.toString());

            for (String[] command : List.of(new String[0], new String[]{"unknown"},
                    new String[]{"CREATE", index.toString()}, new String[]{"load", index.toString()},
                    new String[]{"print", index.toString(), "extra"},
                    new String[]{"extract", index.toString()}, new String[]{"insert", index.toString()},
                    new String[]{"search", index.toString()}, new String[]{"create"})) {
                error("Usage:", command);
            }
            malformedCsv();
            System.out.println("Passed " + checks + " end-to-end CLI checks.");
        } finally {
            try (var files = Files.list(directory)) {
                for (Path file : files.toList()) Files.delete(file);
            }
            Files.delete(directory);
        }
    }

    private static List<String[]> indexCommands(Path index) {
        String name = index.toString();
        return List.of(new String[]{"insert", name, "1", "2"}, new String[]{"search", name, "1"},
                new String[]{"load", name, directory.resolve("empty.csv").toString()},
                new String[]{"print", name},
                new String[]{"extract", name, directory.resolve("should not exist.csv").toString()});
    }

    private static void malformedCsv() throws Exception {
        Path index = directory.resolve("bad rows.idx");
        Path csv = directory.resolve("bad rows.csv");
        ok("create", index.toString());
        String[] bad = {"", "1", "1,2,3", ",2", "1,", "word,2", "1,word",
                "9223372036854775808,1", "1,-9223372036854775809"};
        for (int i = 0; i < bad.length; i++) {
            long key = 100000 + i * 2;
            Files.writeString(csv, key + ",1\n" + bad[i] + "\n" + (key + 1) + ",2\n");
            error("CSV line 2:", "load", index.toString(), csv.toString());
            check(ok("search", index.toString(), Long.toString(key)).output().strip()
                    .equals(key + ",1"), "valid row before error retained");
            error("Key not found", "search", index.toString(), Long.toString(key + 1));
        }
        Files.writeString(csv, "100000,17\n200000,2\n");
        byte[] snapshot = Files.readAllBytes(index);
        error("CSV line 1: Key already exists", "load", index.toString(), csv.toString());
        check(Arrays.equals(snapshot, Files.readAllBytes(index)), "duplicate load preserves file");
        // No final newline is required.
        Files.writeString(csv, "200000,2");
        ok("load", index.toString(), csv.toString());
        check(ok("search", index.toString(), "200000").output().strip().equals("200000,2"),
                "CSV without final newline");
    }

    private static Result ok(String... args) throws Exception {
        Result result = run(args);
        check(result.exit() == 0 && result.error().isEmpty(),
                "command succeeds: " + Arrays.toString(args) + ": " + result.error());
        return result;
    }

    private static void error(String message, String... args) throws Exception {
        Result result = run(args);
        check(result.exit() == 1 && result.output().isEmpty() && result.error().contains(message),
                "expected error: " + Arrays.toString(args) + ": " + result.error());
    }

    private static Result run(String... args) throws Exception {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.add("IndexSearch");
        command.addAll(Arrays.asList(args));
        Path output = directory.resolve("stdout.txt");
        Path error = directory.resolve("stderr.txt");
        Process process = new ProcessBuilder(command).redirectOutput(output.toFile())
                .redirectError(error.toFile()).start();
        if (!process.waitFor(20, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor();
            throw new IOException("Command timed out: " + command);
        }
        return new Result(process.exitValue(), Files.readString(output, StandardCharsets.UTF_8),
                Files.readString(error, StandardCharsets.UTF_8));
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        checks++;
    }
}
