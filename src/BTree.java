import java.io.IOException;
import java.util.Arrays;
import java.util.ArrayDeque;
import java.util.Deque;

/** Disk-backed B-tree. No node cache or recursive stack of node objects. */
final class BTree {
    private final IndexFile file;

    BTree(IndexFile file) {
        this.file = file;
    }

    @FunctionalInterface
    interface PairConsumer {
        void accept(long key, long value) throws IOException;
    }

    /** Ancestor cursors contain IDs and positions, never node objects. */
    private static final class Cursor {
        final long id;
        final long parentId;
        int event;

        Cursor(long id, long parentId) {
            this.id = id;
            this.parentId = parentId;
        }
    }

    void forEach(PairConsumer consumer) throws IOException {
        if (file.rootId() == 0) return;
        Deque<Cursor> stack = new ArrayDeque<>();
        stack.push(new Cursor(file.rootId(), 0));
        while (!stack.isEmpty()) {
            Cursor cursor = stack.peek();
            BTreeNode node = readNode(cursor.id, cursor.parentId);
            if (node.isLeaf()) {
                for (int i = 0; i < node.keyCount; i++) {
                    consumer.accept(node.keys[i], node.values[i]);
                }
                stack.pop();
            } else if (cursor.event > 2 * node.keyCount) {
                stack.pop();
            } else {
                int event = cursor.event++;
                int position = event / 2;
                if (event % 2 == 0) {
                    stack.push(new Cursor(node.children[position], node.id));
                } else {
                    consumer.accept(node.keys[position], node.values[position]);
                }
            }
            node = null;
        }
    }

    Long search(long key) throws IOException {
        long id = file.rootId();
        long parentId = 0;
        while (id != 0) {
            BTreeNode node = readNode(id, parentId);
            int position = position(node, key);
            if (position < node.keyCount && node.keys[position] == key) {
                return node.values[position];
            }
            parentId = id;
            id = node.children[position];
        }
        return null;
    }

    void insert(long key, long value) throws IOException {
        // Check first so even a duplicate in a full tree cannot trigger a split.
        if (search(key) != null) {
            throw new IllegalArgumentException("Key already exists: " + key);
        }
        if (file.rootId() == 0) {
            BTreeNode root = file.appendNode(0);
            root.keys[0] = key;
            root.values[0] = value;
            root.keyCount = 1;
            file.writeNode(root);
            file.setRootId(root.id);
            return;
        }
        splitRootIfFull();
        long id = file.rootId();
        long parentId = 0;
        while (true) {
            BTreeNode node = readNode(id, parentId);
            int position = position(node, key);
            if (node.isLeaf()) {
                for (int i = node.keyCount; i > position; i--) {
                    node.keys[i] = node.keys[i - 1];
                    node.values[i] = node.values[i - 1];
                }
                node.keys[position] = key;
                node.values[position] = value;
                node.keyCount++;
                file.writeNode(node);
                return;
            }
            BTreeNode child = readNode(node.children[position], node.id);
            if (child.keyCount == BTreeNode.MAX_KEYS) {
                splitChild(node, child, position);
                if (key > node.keys[position]) position++;
            }
            parentId = node.id;
            id = node.children[position];
            // Release both references before reading the next level.
            child = null;
            node = null;
        }
    }

    private void splitRootIfFull() throws IOException {
        BTreeNode root = readNode(file.rootId(), 0);
        if (root.keyCount != BTreeNode.MAX_KEYS) return;
        BTreeNode parent = file.appendNode(0);
        root.parentId = parent.id;
        parent.children[0] = root.id;
        splitChild(parent, root, 0);
        file.setRootId(parent.id);
    }

    /** Exactly three node objects are live: parent, left child, and new right. */
    private void splitChild(BTreeNode parent, BTreeNode left, int position) throws IOException {
        BTreeNode right = file.appendNode(parent.id);
        int median = BTreeNode.DEGREE - 1;
        right.keyCount = median;
        System.arraycopy(left.keys, median + 1, right.keys, 0, median);
        System.arraycopy(left.values, median + 1, right.values, 0, median);
        if (!left.isLeaf()) {
            System.arraycopy(left.children, BTreeNode.DEGREE,
                    right.children, 0, BTreeNode.DEGREE);
            for (int i = 0; i < BTreeNode.DEGREE; i++) {
                file.changeParent(right.children[i], left.id, right.id);
            }
        }
        for (int i = parent.keyCount; i > position; i--) {
            parent.keys[i] = parent.keys[i - 1];
            parent.values[i] = parent.values[i - 1];
            parent.children[i + 1] = parent.children[i];
        }
        parent.keys[position] = left.keys[median];
        parent.values[position] = left.values[median];
        parent.children[position + 1] = right.id;
        parent.keyCount++;
        left.keyCount = median;
        Arrays.fill(left.keys, median, left.keys.length, 0);
        Arrays.fill(left.values, median, left.values.length, 0);
        Arrays.fill(left.children, BTreeNode.DEGREE, left.children.length, 0);
        file.writeNode(left);
        file.writeNode(right);
        file.writeNode(parent);
    }

    private BTreeNode readNode(long id, long parentId) throws IOException {
        BTreeNode node = file.readNode(id);
        int minimum = parentId == 0 ? 1 : BTreeNode.DEGREE - 1;
        if (node.parentId != parentId || node.keyCount < minimum) {
            throw new IOException("Invalid index file: parent or occupancy in block " + id + ".");
        }
        return node;
    }

    private static int position(BTreeNode node, long key) {
        int i = 0;
        while (i < node.keyCount && key > node.keys[i]) i++;
        return i;
    }
}
