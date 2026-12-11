# Index Search

A Java command-line index using the CS4348 Project 3 binary B-tree format.
Requires JDK 21 or newer. No external libraries are needed.

Compile from the repository root:

```powershell
javac -d out src/*.java
```

Create an index, insert a pair, and search for it:

```powershell
java -cp out IndexSearch create test.idx
java -cp out IndexSearch insert test.idx 15 100
java -cp out IndexSearch search test.idx 15
```

An existing destination is preserved and rejected. Errors go to standard error
and return exit code 1. Successful creation returns exit code 0.
Search prints `15,100` for the example above; a missing key is an error. Keys and
values accept signed 64-bit decimal integers. Duplicate keys are rejected without
changing the index. The assignment does not specify duplicate-key behavior.

Run the storage and B-tree checks:

```powershell
javac -d out src/*.java tests/*.java
java -cp out StorageTest
java -cp out BTreeTest
```

## Checkpoints

1. Binary header/node storage, file validation, and `create`.
2. Degree-10 B-tree insertion and search, with at most three nodes in memory.
3. CSV `load`, ordered `print`, `extract`, and end-to-end verification.

Checkpoint 2 implements `create`, `insert`, and `search`. CSV operations and
traversal remain for checkpoint 3. Each checkpoint is left for the user to review
and commit.

Insertion splits full nodes before descending. A split holds the parent, child,
and new sibling; moved children's parent IDs are updated directly in the file
without loading additional nodes. Search and insertion are iterative and retain
no ancestor-node stack or node cache. This limits live node objects to three.

The format is persistent between invocations. It assumes one process accesses an
index at a time and does not provide transactions or recovery after interrupted
writes.
