# Learn Code: How Databases Store Data

> To resume, say **"proceed with learn code"**. Claude reads this file, picks the
> first unchecked step, explains it in simple terms, then builds it in Java.

## Track: Storage engines (how data lives in files)

Code lives in `src/main/java/com/java/minidb/` (and sibling packages as we add engines).

### Done
- [x] **Basics:** pages, rows as bytes, indexes, buffer pool, WAL, MVCC (explained)
- [x] **Slotted pages:** `minidb` package built (`Row`, `Page`, `PageFile`, `Table`, `MiniDbDemo`)
      Overwrite-in-place, page N at byte `N * 8192`, tombstone deletes, in-memory TreeMap index.
- [x] **Overview of the other approaches** (text files, Bitcask, LSM, copy-on-write B-tree,
      column files, mmap, one-file-per-record)
- [x] **LSM tree explained:** memtable, WAL, SSTables, sparse index, Bloom filters, compaction
- [x] **Space amplification:** size-tiered (~2x) vs leveled (~10%) compaction, B-tree half-empty
      pages, RUM conjecture (Read / Update / Memory: pick two)
- [x] **Bitcask explained:** append-only log + keydir HashMap, tombstones, file rotation,
      merging, hint files; why all keys must fit in RAM (~100 bytes per key in Java)

### Reading mode (explanations only, no code or demos)
The learner asked to focus on reading for now: explain topics simply and completely,
one at a time, without writing code or demos unless asked.
- [x] **B-tree / B+tree:** fanout, search, range scan via linked leaves, splits, deletes, costs
- [x] **How SQL indexes are stored:** separate B+tree file, (key, row pointer) entries,
      PostgreSQL ctid vs InnoDB clustered primary key, composite (leftmost prefix), covering
- [x] **Index types:** B-tree, Hash, GIN, GiST/R-tree, BRIN, Bitmap, plus partial,
      expression, unique, covering and clustered variants
- [x] **GIN = inverted index:** row -> words flipped to word -> rows; words kept in a B-tree
- [x] **R-tree:** bounding rectangles, pruning, overlap problem, R*-tree;
      range search = DFS + pruning, nearest neighbour = best-first (priority queue, like Dijkstra)
- [ ] **Next: copy-on-write B-tree** (never overwrite pages, swap the root; LMDB, Btrfs)

### Next: build (explained already, so start coding)
1. [x] **Bitcask:** built in `src/main/java/com/java/bitcask/` (`Bitcask`, `BitcaskDemo`).
       put/get/delete, CRC checksums, file rotation, crash-safe merge, torn-write recovery.
       Bonus (not done yet): measure the keydir size with JOL (already in pom.xml).
2. [ ] **LSM tree:** memtable (skip list) -> WAL -> SSTables -> Bloom filter -> compaction.
       Bonus: write the same keys repeatedly, measure file sizes before/after compaction.
3. [ ] **Copy-on-write B-tree:** never overwrite pages, swap the root (LMDB style)
4. [ ] **Column files:** one file per column, run-length / dictionary encoding (Parquet idea)
5. [ ] **Memory-mapped files:** rewrite `PageFile` with `MappedByteBuffer`, compare
6. [ ] **One file per record:** Git-style content-addressed storage

### Improve minidb (any time)
- [ ] Buffer pool with LRU eviction
- [ ] Write-ahead log + crash recovery (replay)
- [ ] On-disk B+tree index (index stored as pages)

## Track: Graph algorithms (reading mode, one topic at a time)

To resume this track, say **"proceed with learn code graphs"**.
Format: explain each algorithm in levels, simple to complex: idea (analogy), step by step,
how it works, code idea (pseudocode), going deeper (why, speed, mistakes), advanced variations.

### Tier 1: must know
1. [x] **Graph basics and representation:** nodes, edges, directed/undirected,
       weighted, adjacency list vs adjacency matrix
2. [x] **BFS:** queue, level by level, shortest path in unweighted graphs
3. [ ] **DFS:** recursion/stack, backtracking, path exists, islands
4. [ ] **Grid problems:** treating a 2D grid as a graph, flood fill, multi-source BFS
5. [ ] **Topological sort:** Kahn's algorithm (BFS) and DFS version, DAGs, build order
6. [ ] **Cycle detection:** undirected (parent check, Union-Find), directed (3 colours),
       link to deadlocks
7. [ ] **Dijkstra:** weighted shortest path with a min-heap (best-first search)
8. [ ] **Union-Find:** find/union, path compression, union by rank

### Tier 2: good to know
9.  [ ] **Minimum spanning tree:** Kruskal (sort + Union-Find) and Prim (priority queue)
10. [ ] **Bellman-Ford:** negative weights, negative cycle detection
11. [ ] **Floyd-Warshall:** all-pairs shortest paths
12. [ ] **Bipartite check:** two-colouring with BFS/DFS

### Tier 3: advanced (later)
13. [ ] **A\* search:** Dijkstra + heuristic
14. [ ] **Strongly connected components:** Kosaraju, Tarjan
15. [ ] **Bridges and articulation points:** Tarjan
16. [ ] **Max flow / min cut:** Ford-Fulkerson, Edmonds-Karp
17. [ ] **PageRank**

### Which algorithm for which question?
- Visit everything / does a path exist? -> BFS or DFS
- Shortest path, all edges equal? -> BFS
- Shortest path, weighted, no negatives? -> Dijkstra
- Shortest path with negative weights? -> Bellman-Ford
- Shortest path between all pairs (small graph)? -> Floyd-Warshall
- Order tasks with dependencies? -> Topological sort
- Same group? Merging groups? -> Union-Find
- Connect everything as cheaply as possible? -> MST (Kruskal / Prim)
- Is there a cycle / deadlock? -> DFS (colours) or Union-Find
- Split into two non-conflicting groups? -> Bipartite check

### Practice problems (LeetCode)
- BFS / DFS: Number of Islands (200), Flood Fill (733), Clone Graph (133)
- Grid BFS: Rotting Oranges (994), 01 Matrix (542)
- Topological sort: Course Schedule (207), Course Schedule II (210)
- Dijkstra: Network Delay Time (743), Path with Minimum Effort (1631)
- Union-Find: Number of Provinces (547), Redundant Connection (684)
- MST: Min Cost to Connect All Points (1584)
- Bipartite: Is Graph Bipartite? (785)

### Reading
- **The Algorithm Design Manual** (Skiena), Ch 5-6 (graph traversal, weighted graphs)
- **William Fiset's graph algorithms playlist** (free on YouTube), animated
- **NeetCode 150**, "Graphs" and "Advanced Graphs" sections

## Key idea to remember
- **Overwrite in place** (slotted pages, B-tree): fast reads, needs a WAL for crash safety.
- **Never overwrite, only append** (Bitcask, LSM, copy-on-write): fast writes and simple
  crash safety, needs compaction to clean up old versions.

## Reading list

Pair reading with building: after each chapter, write a small piece of code in this repo.
⭐ = start here in each topic.

### 1. Databases (continue the storage-engine topic)
- ⭐ **Designing Data-Intensive Applications** (Martin Kleppmann): Ch 3 storage engines
  (Bitcask, LSM, B-tree); then Ch 5-9 replication, partitioning, transactions, consistency
- **Use The Index, Luke** (use-the-index-luke.com, free): how SQL indexes work, query tuning
- **Database Internals** (Alex Petrov): deeper dive into B-trees, LSM, distributed DBs
- **CMU 15-445 Database Systems** (Andy Pavlo, free on YouTube): storage lectures ~3-5
- Source code to read: LevelDB (C++), BadgerDB / Pebble (Go)

### 2. Java and concurrency (builds on the `threads` package)
- ⭐ **Java Concurrency in Practice** (Brian Goetz): why locks, volatile, executors work
- **JEP 444** (Virtual Threads), **JEP 453/480** (Structured Concurrency) on openjdk.org
- **Effective Java** (Joshua Bloch): everyday Java best practices

### 3. How computers really work
- ⭐ **Operating Systems: Three Easy Pieces** (ostep.org, free): processes, memory,
  file systems, mmap
- **What Every Programmer Should Know About Memory** (Ulrich Drepper, free PDF): CPU caches
- **Computer Systems: A Programmer's Perspective** (Bryant & O'Hallaron)

### 4. Distributed systems
- ⭐ **Martin Kleppmann's distributed systems lectures** (Cambridge, free on YouTube)
- **Raft paper:** "In Search of an Understandable Consensus Algorithm"
- **Bigtable** (Google, origin of the SSTable), **Dynamo** (Amazon), **Spanner** (Google) papers

### 5. System design
- ⭐ **System Design Interview Vol. 1** (Alex Xu)
- **ByteByteGo** and **High Scalability** blogs

### 6. Algorithms
- **The Algorithm Design Manual** (Steven Skiena)
- **NeetCode 150** roadmap (LeetCode problems by pattern)

### Suggested order
1. Now: DDIA Ch 3 + build Bitcask
2. Next: DDIA Ch 5-9 + Java Concurrency in Practice (in parallel)
3. Then: OSTEP (file systems + virtual memory parts)
4. Later: distributed systems lectures, then the Raft paper
5. Interviews: System Design Interview + NeetCode

## Other tracks to explore later
- Modern Java concurrency: virtual threads, CompletableFuture, structured concurrency
- System design: rate limiter (token bucket vs sliding window)
- JVM internals: GC (G1, ZGC), JIT, reading the `hs_err_pid*.log` crash files in this repo
- Networking: URL -> DNS -> TCP -> TLS -> HTTP
- Housekeeping: add `*.log` to `.gitignore` and remove the ~180 MB of hotspot logs
