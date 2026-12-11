# Index Search

A Java command-line index using the CS4348 Project 3 binary B-tree format:
512-byte blocks, big-endian 64-bit integers, and a minimum degree of 10.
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

All commands are lowercase. Errors go to standard error and return exit code 1;
successful commands return exit code 0. Commands other than `print` and `search`
produce no output on success.
Search prints `15,100` for the example above; a missing key is an error. Keys and
values accept signed 64-bit decimal integers. Duplicate keys are rejected without
changing the index. The assignment does not specify duplicate-key behavior.

| Command | Arguments after the command | Behavior |
| --- | --- | --- |
| `create` | `<index-file>` | Create an empty index; preserve and reject an existing destination. |
| `insert` | `<index-file> <key> <value>` | Insert one new key/value pair. |
| `search` | `<index-file> <key>` | Print the matching `key,value` or report a missing key. |
| `load` | `<index-file> <input.csv>` | Insert CSV pairs one line at a time. |
| `print` | `<index-file>` | Print every pair in ascending key order. |
| `extract` | `<index-file> <output.csv>` | Export ordered CSV; preserve and reject an existing destination. |

For CSV operations:

```powershell
java -cp out IndexSearch load test.idx input.csv
java -cp out IndexSearch print test.idx
java -cp out IndexSearch extract test.idx output.csv
```

Input is UTF-8 with exactly two decimal integers separated by one comma per
line. Whitespace around either integer and CRLF/LF line endings are accepted.
No header is expected. Blank rows, missing fields, extra columns, invalid numbers,
and duplicate keys are errors. The error reports the line number. Previously
inserted rows remain in the index, and subsequent rows are not processed. An empty
input file succeeds without adding nodes. Output uses UTF-8 and LF line endings;
an empty tree prints nothing and extracts to an empty file.

Run all checks:

```powershell
javac -d out src/*.java tests/*.java
java -cp out StorageTest
java -cp out BTreeTest
java -cp out CliTest
```

## Checkpoints

1. Binary header/node storage, file validation, and `create`.
2. Degree-10 B-tree insertion and search, with at most three nodes in memory.
3. CSV `load`, ordered `print`, `extract`, and end-to-end verification.

All three implementation checkpoints are complete. Each checkpoint is left for
the user to review and commit. See `DEVLOG.md` for session details and attribution.

Insertion splits full nodes before descending. A split holds the parent, child,
and new sibling; moved children's parent IDs are updated directly in the file
without loading additional nodes. Search and insertion are iterative and retain
no ancestor-node stack or node cache. Ordered traversal stores only block IDs and
cursor positions for ancestors, reloading nodes as needed. CSV loading streams
one row at a time. This limits live node objects to three.

The format is persistent between invocations. It assumes one process accesses an
index at a time and does not provide transactions or recovery after interrupted
writes.

## Submission

After making the final checkpoint commit, confirm `git status --short` has no
pending source or development-log changes. The rubric requires a ZIP containing
the Git repository, including its `.git` directory, source, and development log.
From this directory on Windows:

```powershell
& "$env:SystemRoot\System32\tar.exe" -a -cf ../index-search-submission.zip --exclude=./out .
& "$env:SystemRoot\System32\tar.exe" -tf ../index-search-submission.zip
```

Confirm the listing includes `.git/`, `src/`, `tests/`, `README.md`, and
`DEVLOG.md`. Keep the ZIP outside the repository. The archive command excludes
compiled output and explicitly uses Windows tar, since Git's tar may not support
ZIP creation. The assignment's reference implementation, `testing.sh`, and
separate Git/Project Instructions PDF were not supplied, so those checks could
not be performed.
