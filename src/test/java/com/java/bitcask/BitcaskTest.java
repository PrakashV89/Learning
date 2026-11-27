package com.java.bitcask;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class BitcaskTest {

    @TempDir
    Path dir;

    @Test
    void putGetUpdateDelete() throws Exception {
        try (Bitcask db = new Bitcask(dir, 1 << 20)) {
            db.put("a", "1");
            db.put("a", "2");
            assertEquals("2", db.get("a"));
            assertTrue(db.delete("a"));
            assertNull(db.get("a"));
            assertFalse(db.delete("a"));
        }
    }

    @Test
    void survivesRestartIncludingDeletes() throws Exception {
        try (Bitcask db = new Bitcask(dir, 1 << 20)) {
            db.put("a", "1");
            db.put("b", "2");
            db.put("b", "3");
            db.delete("a");
        }
        try (Bitcask db = new Bitcask(dir, 1 << 20)) {
            assertNull(db.get("a"));
            assertEquals("3", db.get("b"));
            assertEquals(1, db.keyCount());
        }
    }

    @Test
    void rotatesFilesAndReadsAcrossThem() throws Exception {
        try (Bitcask db = new Bitcask(dir, 1024)) {
            for (int i = 0; i < 200; i++) {
                db.put("k" + i, "value-" + i);
            }
            assertTrue(db.fileCount() > 1);
            assertEquals("value-0", db.get("k0"));
            assertEquals("value-199", db.get("k199"));
        }
    }

    @Test
    void mergeShrinksDiskAndKeepsLatestValues() throws Exception {
        try (Bitcask db = new Bitcask(dir, 4096)) {
            for (int round = 0; round < 100; round++) {
                for (int i = 0; i < 10; i++) {
                    db.put("k" + i, "round-" + round);
                }
            }
            db.put("gone", "x");
            db.delete("gone");
            long before = db.diskSize();
            db.merge();
            assertTrue(db.diskSize() < before / 10);
            assertEquals("round-99", db.get("k5"));
            assertNull(db.get("gone"));
            db.put("after", "merge");   // writes still work after merge
        }
        try (Bitcask db = new Bitcask(dir, 4096)) {
            assertEquals("round-99", db.get("k5"));
            assertEquals("merge", db.get("after"));
            assertNull(db.get("gone"));
            assertEquals(11, db.keyCount());
        }
    }

    @Test
    void tornWriteAtEndIsDropped() throws Exception {
        try (Bitcask db = new Bitcask(dir, 1 << 20)) {
            db.put("ok", "yes");
        }
        ByteBuffer rec = Bitcask.encode("bad", "partial".getBytes(), 7);
        rec.limit(rec.limit() - 3);
        try (FileChannel ch = FileChannel.open(dir.resolve("data-1.log"), StandardOpenOption.APPEND)) {
            ch.write(rec);
        }
        try (Bitcask db = new Bitcask(dir, 1 << 20)) {
            assertEquals("yes", db.get("ok"));
            assertNull(db.get("bad"));
            db.put("next", "fine");     // file was truncated, so appends land in the right place
        }
        try (Bitcask db = new Bitcask(dir, 1 << 20)) {
            assertEquals("fine", db.get("next"));
        }
    }

    @Test
    void leftoverMergeTmpIsIgnored() throws Exception {
        try (Bitcask db = new Bitcask(dir, 1 << 20)) {
            db.put("a", "1");
        }
        Files.write(dir.resolve("merge.tmp"), new byte[] {1, 2, 3});
        try (Bitcask db = new Bitcask(dir, 1 << 20)) {
            assertEquals("1", db.get("a"));
        }
        assertFalse(Files.exists(dir.resolve("merge.tmp")));
    }
}
