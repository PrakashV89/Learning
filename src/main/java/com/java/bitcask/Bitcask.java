package com.java.bitcask;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.CRC32;

/**
 * Bitcask: an append-only key-value store.
 *
 * <pre>
 *  RAM:  keydir (HashMap)   "42" -> {file 1, offset 26, size 6}
 *                                          │
 *  DISK: data-1.log  [rec][rec][rec][rec]◄─┘   (only ever appended to)
 *        data-2.log  [rec][rec]               ◄ active file
 * </pre>
 *
 * Every record on disk:
 * <pre>
 *  ┌──────┬───────────┬─────────┬───────────┬─────┬───────┐
 *  │ crc  │ timestamp │ keySize │ valueSize │ key │ value │
 *  │ 4 B  │ 8 B       │ 4 B     │ 4 B       │     │       │
 *  └──────┴───────────┴─────────┴───────────┴─────┴───────┘
 *  crc covers everything after it. valueSize = -1 means "deleted" (tombstone).
 * </pre>
 *
 * Rules:
 *   put    = append record, point keydir at it
 *   get    = keydir lookup (RAM) + one disk read
 *   delete = append tombstone, remove from keydir
 *   merge  = copy only live records to a new file, delete the old files
 */
public final class Bitcask implements Closeable {

    static final int HEADER_SIZE = 4 + 8 + 4 + 4;
    private static final int TOMBSTONE = -1;
    private static final String MERGE_TMP = "merge.tmp";

    /** Where the latest value of a key lives on disk. */
    static final class Location {
        final int fileId;
        final long valuePos;
        final int valueSize;

        Location(int fileId, long valuePos, int valueSize) {
            this.fileId = fileId;
            this.valuePos = valuePos;
            this.valueSize = valueSize;
        }
    }

    private final Path dir;
    private final long maxFileSize;
    private final Map<String, Location> keydir = new HashMap<>();
    private final TreeMap<Integer, FileChannel> files = new TreeMap<>(); // fileId -> open file
    private int activeId;

    /**
     * Open (or create) a Bitcask in a directory.
     *
     * @param maxFileSize when the active file grows past this, start a new one
     */
    public Bitcask(Path dir, long maxFileSize) throws IOException {
        this.dir = dir;
        this.maxFileSize = maxFileSize;
        Files.createDirectories(dir);
        Files.deleteIfExists(dir.resolve(MERGE_TMP)); // leftover from a crash mid-merge: ignore it

        // Replay every data file, oldest first, to rebuild the keydir.
        for (int id : existingFileIds()) {
            FileChannel ch = open(id);
            files.put(id, ch);
            replay(id, ch);
        }
        activeId = files.isEmpty() ? 1 : files.lastKey();
        if (files.isEmpty()) {
            files.put(activeId, open(activeId));
        }
    }

    // ------------------------------------------------------------------ public API

    public synchronized void put(String key, String value) throws IOException {
        byte[] v = value.getBytes(StandardCharsets.UTF_8);
        Location loc = append(key, v, v.length);
        keydir.put(key, loc);
    }

    /** @return the value, or null if the key doesn't exist. */
    public synchronized String get(String key) throws IOException {
        Location loc = keydir.get(key);           // 1. look up in RAM
        if (loc == null) {
            return null;
        }
        ByteBuffer buf = ByteBuffer.allocate(loc.valueSize);
        readFully(files.get(loc.fileId), buf, loc.valuePos); // 2. one disk read
        return new String(buf.array(), StandardCharsets.UTF_8);
    }

    public synchronized boolean delete(String key) throws IOException {
        if (!keydir.containsKey(key)) {
            return false;
        }
        append(key, new byte[0], TOMBSTONE);      // the tombstone survives restarts
        keydir.remove(key);
        return true;
    }

    /**
     * Compaction: write every live key's latest value into one fresh file, then
     * delete all the old files. Dead versions and tombstones disappear.
     *
     * Crash-safe order: write to merge.tmp, fsync, rename, then delete old files.
     * If we crash before the rename, merge.tmp is discarded on next open.
     * If we crash after it, the merged file is replayed last and wins.
     */
    public synchronized void merge() throws IOException {
        int mergedId = activeId + 1;
        Path tmp = dir.resolve(MERGE_TMP);
        Map<String, Location> newKeydir = new HashMap<>();

        try (FileChannel out = FileChannel.open(tmp, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            long pos = 0;
            for (Map.Entry<String, Location> e : keydir.entrySet()) {
                byte[] value = readValue(e.getValue());
                ByteBuffer rec = encode(e.getKey(), value, value.length);
                long valuePos = pos + HEADER_SIZE + keyBytes(e.getKey()).length;
                pos += writeFully(out, rec, pos);
                newKeydir.put(e.getKey(), new Location(mergedId, valuePos, value.length));
            }
            out.force(true);
        }
        Files.move(tmp, fileFor(mergedId), StandardCopyOption.ATOMIC_MOVE);

        // Old files are no longer needed.
        for (Map.Entry<Integer, FileChannel> e : files.entrySet()) {
            e.getValue().close();
            Files.delete(fileFor(e.getKey()));
        }
        files.clear();
        keydir.clear();
        keydir.putAll(newKeydir);

        files.put(mergedId, open(mergedId));
        activeId = mergedId + 1;                  // new writes go to a fresh file
        files.put(activeId, open(activeId));
    }

    public synchronized int keyCount() { return keydir.size(); }

    public synchronized int fileCount() { return files.size(); }

    /** Total bytes of all data files on disk (live + dead records). */
    public synchronized long diskSize() throws IOException {
        long total = 0;
        for (FileChannel ch : files.values()) {
            total += ch.size();
        }
        return total;
    }

    @Override
    public synchronized void close() throws IOException {
        for (FileChannel ch : files.values()) {
            ch.force(true);
            ch.close();
        }
        files.clear();
    }

    // ------------------------------------------------------------------ writing

    private Location append(String key, byte[] value, int valueSize) throws IOException {
        ByteBuffer rec = encode(key, value, valueSize);
        FileChannel active = files.get(activeId);
        if (active.size() > 0 && active.size() + rec.remaining() > maxFileSize) {
            activeId++;                            // rotate: old file becomes read-only
            active = open(activeId);
            files.put(activeId, active);
        }
        long recordPos = active.size();
        writeFully(active, rec, recordPos);
        long valuePos = recordPos + HEADER_SIZE + keyBytes(key).length;
        return new Location(activeId, valuePos, valueSize);
    }

    /** Build the bytes of one record: crc | timestamp | keySize | valueSize | key | value. */
    static ByteBuffer encode(String key, byte[] value, int valueSize) {
        byte[] k = keyBytes(key);
        ByteBuffer buf = ByteBuffer.allocate(HEADER_SIZE + k.length + value.length);
        buf.putInt(0);                             // crc placeholder, filled in below
        buf.putLong(System.currentTimeMillis());
        buf.putInt(k.length);
        buf.putInt(valueSize);
        buf.put(k);
        buf.put(value);

        CRC32 crc = new CRC32();
        crc.update(buf.array(), 4, buf.capacity() - 4);
        buf.putInt(0, (int) crc.getValue());
        buf.flip();
        return buf;
    }

    // ------------------------------------------------------------------ reading / recovery

    /**
     * Read a data file from start to end, applying each record to the keydir.
     * Later records override earlier ones; tombstones remove the key.
     * A broken record at the end (crash mid-write) is cut off.
     */
    private void replay(int fileId, FileChannel ch) throws IOException {
        long pos = 0;
        long size = ch.size();
        ByteBuffer header = ByteBuffer.allocate(HEADER_SIZE);
        while (pos + HEADER_SIZE <= size) {
            header.clear();
            readFully(ch, header, pos);
            header.flip();
            int storedCrc = header.getInt();
            header.getLong();                      // timestamp (not needed for replay)
            int keySize = header.getInt();
            int valueSize = header.getInt();
            int bodySize = keySize + Math.max(valueSize, 0);
            if (keySize < 0 || pos + HEADER_SIZE + bodySize > size) {
                break;                             // incomplete record at the tail
            }

            ByteBuffer body = ByteBuffer.allocate(bodySize);
            readFully(ch, body, pos + HEADER_SIZE);
            CRC32 crc = new CRC32();
            crc.update(header.array(), 4, HEADER_SIZE - 4);
            crc.update(body.array(), 0, bodySize);
            if ((int) crc.getValue() != storedCrc) {
                break;                             // corrupted (torn write): stop here
            }

            String key = new String(body.array(), 0, keySize, StandardCharsets.UTF_8);
            if (valueSize == TOMBSTONE) {
                keydir.remove(key);
            } else {
                keydir.put(key, new Location(fileId, pos + HEADER_SIZE + keySize, valueSize));
            }
            pos += HEADER_SIZE + bodySize;
        }
        if (pos < size) {
            System.out.println("[bitcask] data-" + fileId + ".log: dropped " + (size - pos)
                    + " broken bytes at the end (crash recovery)");
            ch.truncate(pos);
        }
    }

    private byte[] readValue(Location loc) throws IOException {
        ByteBuffer buf = ByteBuffer.allocate(loc.valueSize);
        readFully(files.get(loc.fileId), buf, loc.valuePos);
        return buf.array();
    }

    // ------------------------------------------------------------------ file helpers

    private List<Integer> existingFileIds() throws IOException {
        List<Integer> ids = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            s.map(p -> p.getFileName().toString())
             .filter(n -> n.matches("data-\\d+\\.log"))
             .forEach(n -> ids.add(Integer.parseInt(n.substring(5, n.length() - 4))));
        }
        ids.sort(null);
        return ids;
    }

    Path fileFor(int id) { return dir.resolve("data-" + id + ".log"); }

    private FileChannel open(int id) throws IOException {
        return FileChannel.open(fileFor(id),
                StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
    }

    private static byte[] keyBytes(String key) { return key.getBytes(StandardCharsets.UTF_8); }

    private static void readFully(FileChannel ch, ByteBuffer buf, long pos) throws IOException {
        while (buf.hasRemaining()) {
            if (ch.read(buf, pos + buf.position()) < 0) {
                throw new IOException("unexpected end of file");
            }
        }
    }

    private static int writeFully(FileChannel ch, ByteBuffer buf, long pos) throws IOException {
        int n = buf.remaining();
        while (buf.hasRemaining()) {
            ch.write(buf, pos + (n - buf.remaining()));
        }
        return n;
    }
}
