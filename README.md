# Index Search

A Java command-line index using the CS4348 Project 3 binary B-tree format.
Requires JDK 21 or newer. No external libraries are needed.

Compile from the repository root:

```powershell
javac -d out src/*.java
```

Create an empty index:

```powershell
java -cp out IndexSearch create test.idx
```

An existing destination is preserved and rejected. Errors go to standard error
and return exit code 1. Successful creation returns exit code 0.

Run the storage checks:

```powershell
javac -d out src/*.java tests/*.java
java -cp out StorageTest
```

## Checkpoints

1. Binary header/node storage, file validation, and `create`.
2. Degree-10 B-tree insertion and search, with at most three nodes in memory.
3. CSV `load`, ordered `print`, `extract`, and end-to-end verification.

Checkpoint 1 implements only `create`. The other commands will be added at the
following checkpoints. Each checkpoint is left for the user to review and commit.
