# Development log

This log records the actual development sessions and verification. Codex generated
the implementation, tests, and documentation at the user's request. It does not
represent a claim that the user independently wrote or tested this code.

## Checkpoint 1: Binary storage and creation

### Start: December 10, 2026, 6:54 PM CST

The repository has no existing source or commits. The assignment defines a
512-byte header and node blocks, big-endian 64-bit fields, and a degree-10 B-tree.
This session will implement the storage format and `create`, then verify exact
bytes, round-trip node storage, and rejection of invalid files. Tree operations
will follow in checkpoint 2; CSV operations and traversal in checkpoint 3.

Design decision: use Java's byte buffers and file channels for explicit block
I/O. Read or write one node per storage call, without caching the tree. Future
splits must respect the assignment's three-node memory limit.

The supplied rubric references a separate Git/Project Instructions PDF that was
not supplied. Its process/pipe categories appear unrelated to this B-tree
assignment; this log will describe the work actually performed instead of
inventing process or pipe features. All timestamps and commits must be real.

### End: December 10, 2026, 6:56 PM CST

Implemented `IndexSearch create`, fixed-size big-endian header/node storage, and
validation of file lengths, magic bytes, IDs, key counts, key ordering, and child
pointers as nodes are read. Storage never caches nodes. Tree-wide invariants and
the insertion algorithm remain for the next checkpoint.

Verification: `javac -Xlint:all -d out src/*.java tests/*.java` completed without
warnings. `StorageTest` passed 27 checks, including independently inspected byte
offsets, signed 64-bit limits, reopening a saved node, eleven malformed-file
cases, and preservation of existing files. Six additional CLI checks verified
creation, overwrite protection, missing/extra arguments, lowercase commands, and
an invalid destination directory, including success/error exit codes.

The sandbox initially prevented javac from writing class files despite a writable
output directory. Running compilation and verification through approved execution
resolved that environment restriction. No source workaround was needed.

Reflection: the serialized layout is verified before building the tree algorithm.
The next challenge is splitting internal nodes while updating moved children's
parent IDs without retaining more than three nodes in memory. No commits were
created by Codex; work stops here for the user's checkpoint-1 commit.

## Checkpoint 2: B-tree insertion and search

### Start: December 10, 2026, 6:58 PM CST

Checkpoint 1 was committed by the user as `18b1030` and the working tree was
clean. This session will add degree-10 insertion and search, then exercise leaf,
internal, and root splits with ordered and randomized inputs. Duplicate keys
will be rejected without modifying the file, since the assignment does not
specify replacement semantics.

Use top-down splitting so insertion never descends into a full node. A split
holds just the parent, full child, and new sibling. Updating moved children's
parent fields will use small direct file reads/writes instead of loading a
fourth node. Tests will independently inspect disk blocks to verify parent
pointers, subtree ordering, occupancy, and equal leaf depth.

### End: December 10, 2026, 7:01 PM CST

Implemented iterative disk-backed insertion and search, root/child splits, direct
updates to moved children's parent fields, and CLI argument/integer validation.
Search prints comma-separated key/value pairs. Missing keys and duplicates are
errors; duplicate rejection occurs before any writes or splits.

Verification: compilation with `-Xlint:all` completed without warnings. The 27
storage checks still pass. `BTreeTest` passed 1,082,776 assertions across 11,022
insertions, using ascending, descending, and deterministic shuffled keys, negative
keys, signed limits, and zero values. Tests reopen files between batches and
compare searches and an independent raw-block traversal against a reference map.
That traversal verifies parent IDs, occupancy, subtree bounds, equal leaf depth,
and reachability of every allocated block. A focused test checks that 19 pairs
fit in one root and the 20th promotes the correct median. Duplicate insertion
into a full root preserves every byte.

Fourteen real CLI checks verified persistence between separate invocations,
signed limits, exact search output, duplicate/missing-key errors, malformed and
overflowing integers, argument counts, lowercase commands, nonexistent files,
invalid indexes, exit codes, and file preservation after rejected operations.
Source review confirms a split retains only parent, child, and sibling; moved
children are patched using 16-byte metadata reads and 8-byte writes. This memory
claim is based on reference-lifetime review, not a heap profiler.

Reflection: internal splits and moved-child parent updates passed independent
disk validation. The file format assumes a single accessing process and has no
transaction/crash recovery, which is outside the supplied requirements. CSV
loading, ordered traversal, and extraction remain for checkpoint 3. Work stops
here for the user's second commit; Codex has not committed these changes.
