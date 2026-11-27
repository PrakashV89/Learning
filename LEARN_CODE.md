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

### Next: explain in detail, then build
1. [ ] **LSM tree** (explained in detail; build next)
       memtable (skip list) -> WAL -> SSTables -> Bloom filters -> compaction
2. [ ] **Bitcask:** append-only log + HashMap index + compaction (~100 lines)
3. [ ] **Copy-on-write B-tree:** never overwrite pages, swap the root (LMDB style)
4. [ ] **Column files:** one file per column, run-length / dictionary encoding (Parquet idea)
5. [ ] **Memory-mapped files:** rewrite `PageFile` with `MappedByteBuffer`, compare
6. [ ] **One file per record:** Git-style content-addressed storage

### Improve minidb (any time)
- [ ] Buffer pool with LRU eviction
- [ ] Write-ahead log + crash recovery (replay)
- [ ] On-disk B+tree index (index stored as pages)

## Key idea to remember
- **Overwrite in place** (slotted pages, B-tree): fast reads, needs a WAL for crash safety.
- **Never overwrite, only append** (Bitcask, LSM, copy-on-write): fast writes and simple
  crash safety, needs compaction to clean up old versions.

## Other tracks to explore later
- Modern Java concurrency: virtual threads, CompletableFuture, structured concurrency
- System design: rate limiter (token bucket vs sliding window)
- JVM internals: GC (G1, ZGC), JIT, reading the `hs_err_pid*.log` crash files in this repo
- Networking: URL -> DNS -> TCP -> TLS -> HTTP
- Housekeeping: add `*.log` to `.gitignore` and remove the ~180 MB of hotspot logs
