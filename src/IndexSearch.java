import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** Command-line entry point. Each invocation performs one operation. */
public final class IndexSearch {
    private IndexSearch() {}

    public static void main(String[] args) {
        try {
            if (args.length != 2 || !args[0].equals("create")) {
                throw new IllegalArgumentException("Usage: IndexSearch create <index-file>");
            }
            IndexFile.create(Path.of(args[1]));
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
}
