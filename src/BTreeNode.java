/** One degree-10 B-tree node. Zero child IDs indicate a leaf. */
final class BTreeNode {
    static final int DEGREE = 10;
    static final int MAX_KEYS = 2 * DEGREE - 1;
    static final int MAX_CHILDREN = 2 * DEGREE;

    final long id;
    long parentId;
    int keyCount;
    final long[] keys = new long[MAX_KEYS];
    final long[] values = new long[MAX_KEYS];
    final long[] children = new long[MAX_CHILDREN];

    BTreeNode(long id, long parentId) {
        this.id = id;
        this.parentId = parentId;
    }

    boolean isLeaf() {
        return children[0] == 0;
    }
}
