import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/** Block storage only: nodes are loaded individually and never cached. */
final class IndexFile implements AutoCloseable {
    static final int BLOCK_SIZE = 512;
    private static final byte[] MAGIC = "4348PRJ3".getBytes(StandardCharsets.US_ASCII);

    private final FileChannel channel;
    private long rootId;
    private long nextBlockId;

    private IndexFile(FileChannel channel, long rootId, long nextBlockId) {
        this.channel = channel;
        this.rootId = rootId;
        this.nextBlockId = nextBlockId;
    }

    static void create(Path path) throws IOException {
        // CREATE_NEW prevents both accidental overwrites and check/create races.
        try (IndexFile file = new IndexFile(FileChannel.open(path,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), 0, 1)) {
            file.writeHeader();
        }
    }

    static IndexFile open(Path path) throws IOException {
        FileChannel channel = FileChannel.open(path,
                StandardOpenOption.READ, StandardOpenOption.WRITE);
        try {
            long size = channel.size();
            if (size < BLOCK_SIZE || size % BLOCK_SIZE != 0) {
                throw invalid("file length must be a positive multiple of 512");
            }
            ByteBuffer header = readBlock(channel, 0);
            byte[] magic = new byte[MAGIC.length];
            header.get(magic);
            if (!Arrays.equals(magic, MAGIC)) {
                throw invalid("incorrect magic number");
            }
            long root = header.getLong();
            long next = header.getLong();
            if (next != size / BLOCK_SIZE || root < 0 || root >= next
                    || (root == 0 && next != 1)) {
                throw invalid("inconsistent header block IDs");
            }
            IndexFile file = new IndexFile(channel, root, next);
            if (root != 0 && file.readNode(root).parentId != 0) {
                throw invalid("root has a parent");
            }
            return file;
        } catch (IOException | RuntimeException ex) {
            channel.close();
            throw ex;
        }
    }

    long rootId() {
        return rootId;
    }

    long nextBlockId() {
        return nextBlockId;
    }

    void setRootId(long id) throws IOException {
        if (id <= 0 || id >= nextBlockId) {
            throw invalid("root ID outside file");
        }
        rootId = id;
        writeHeader();
    }

    BTreeNode appendNode(long parentId) throws IOException {
        if (nextBlockId >= Long.MAX_VALUE / BLOCK_SIZE) {
            throw new IOException("Index has reached its maximum file size.");
        }
        BTreeNode node = new BTreeNode(nextBlockId, parentId);
        nextBlockId++;
        writeNode(node);
        writeHeader();
        return node;
    }

    BTreeNode readNode(long id) throws IOException {
        checkNodeId(id);
        ByteBuffer block = readBlock(channel, id);
        long storedId = block.getLong();
        long parent = block.getLong();
        long count = block.getLong();
        if (storedId != id || count < 0 || count > BTreeNode.MAX_KEYS) {
            throw invalid("incorrect node ID or key count in block " + id);
        }
        BTreeNode node = new BTreeNode(id, parent);
        node.keyCount = (int) count;
        for (int i = 0; i < node.keys.length; i++) node.keys[i] = block.getLong();
        for (int i = 0; i < node.values.length; i++) node.values[i] = block.getLong();
        for (int i = 0; i < node.children.length; i++) node.children[i] = block.getLong();
        validateNode(node);
        return node;
    }

    void writeNode(BTreeNode node) throws IOException {
        checkNodeId(node.id);
        validateNode(node);
        ByteBuffer block = newBlock();
        block.putLong(node.id).putLong(node.parentId).putLong(node.keyCount);
        for (long key : node.keys) block.putLong(key);
        for (long value : node.values) block.putLong(value);
        for (long child : node.children) block.putLong(child);
        block.rewind();
        writeBlock(node.id, block);
    }

    /** Update only a moved child's parent field, without materializing a node. */
    void changeParent(long id, long oldParentId, long newParentId) throws IOException {
        checkNodeId(id);
        checkNodeId(newParentId);
        if (id == newParentId) throw invalid("node cannot be its own parent");
        ByteBuffer fields = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN);
        long offset = id * BLOCK_SIZE;
        while (fields.hasRemaining()) {
            if (channel.read(fields, offset + fields.position()) < 0) {
                throw invalid("truncated node header");
            }
        }
        fields.flip();
        if (fields.getLong() != id || fields.getLong() != oldParentId) {
            throw invalid("incorrect moved child ID or parent in block " + id);
        }
        ByteBuffer parent = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN);
        parent.putLong(newParentId).flip();
        while (parent.hasRemaining()) channel.write(parent, offset + 8 + parent.position());
    }

    private void validateNode(BTreeNode node) throws IOException {
        if (node.parentId < 0 || node.parentId >= nextBlockId || node.parentId == node.id
                || node.keyCount < 0 || node.keyCount > BTreeNode.MAX_KEYS) {
            throw invalid("invalid parent or key count in block " + node.id);
        }
        for (int i = 1; i < node.keyCount; i++) {
            if (node.keys[i - 1] >= node.keys[i]) {
                throw invalid("keys are not strictly ordered in block " + node.id);
            }
        }
        boolean leaf = node.isLeaf();
        for (int i = 0; i <= node.keyCount; i++) {
            long child = node.children[i];
            if (child < 0 || child >= nextBlockId || child == node.id
                    || (leaf ? child != 0 : child == 0)) {
                throw invalid("invalid child pointer in block " + node.id);
            }
        }
    }

    private void checkNodeId(long id) throws IOException {
        if (id <= 0 || id >= nextBlockId) throw invalid("node ID outside file: " + id);
    }

    private void writeHeader() throws IOException {
        ByteBuffer header = newBlock();
        header.put(MAGIC).putLong(rootId).putLong(nextBlockId).rewind();
        writeBlock(0, header);
    }

    private static ByteBuffer newBlock() {
        return ByteBuffer.allocate(BLOCK_SIZE).order(ByteOrder.BIG_ENDIAN);
    }

    private static ByteBuffer readBlock(FileChannel channel, long id) throws IOException {
        ByteBuffer block = newBlock();
        long offset = id * BLOCK_SIZE;
        while (block.hasRemaining()) {
            int count = channel.read(block, offset + block.position());
            if (count < 0) throw invalid("truncated block " + id);
        }
        block.flip();
        return block;
    }

    private void writeBlock(long id, ByteBuffer block) throws IOException {
        long offset = id * BLOCK_SIZE;
        while (block.hasRemaining()) channel.write(block, offset + block.position());
    }

    private static IOException invalid(String reason) {
        return new IOException("Invalid index file: " + reason + ".");
    }

    @Override
    public void close() throws IOException {
        channel.close();
    }
}
