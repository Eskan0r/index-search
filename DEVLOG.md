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
