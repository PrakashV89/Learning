package com.java.minidb;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class MiniDbTest {

    @TempDir
    Path dir;

    @Test
    void rowRoundTripsThroughBytes() {
        Row row = new Row(42, "Bob", 31);
        byte[] bytes = row.toBytes();
        assertArrayEquals(new byte[] {0, 0, 0, 0x2A, 3, 'B', 'o', 'b', 0, 0, 0, 0x1F}, bytes);
        assertEquals(row, Row.fromBytes(bytes));
    }

    @Test
    void pageStoresRowsFromTheEndAndSlotsFromTheFront() {
        Page page = new Page(0);
        byte[] bob = new Row(42, "Bob", 31).toBytes();
        assertEquals(0, page.insert(bob));
        assertEquals(1, page.insert(new Row(7, "Alice", 28).toBytes()));

        assertEquals(2, page.getSlotCount());
        assertEquals(new Row(42, "Bob", 31), Row.fromBytes(page.get(0)));
        // first row's bytes sit at the very end of the page
        byte[] raw = page.bytes();
        assertEquals(0x2A, raw[Page.PAGE_SIZE - bob.length + 3]);
    }

    @Test
    void pageReportsFullWhenNoSpaceLeft() {
        Page page = new Page(0);
        byte[] rec = new byte[100];
        int inserted = 0;
        while (page.insert(rec) >= 0) {
            inserted++;
        }
        // (8192 - 8 header) / (100 bytes + 4 slot) = 78
        assertEquals(78, inserted);
        assertFalse(page.canFit(100));
    }

    @Test
    void deleteLeavesTombstone() {
        Page page = new Page(0);
        page.insert(new Row(1, "a", 1).toBytes());
        assertTrue(page.delete(0));
        assertNull(page.get(0));
        assertFalse(page.delete(0));
        assertEquals(1, page.getSlotCount()); // slot still exists, just marked empty
    }

    @Test
    void pageFilePutsPageNAtOffsetNTimesPageSize() throws Exception {
        Path path = dir.resolve("pages.db");
        try (PageFile file = new PageFile(path)) {
            file.allocate();
            file.allocate();
            Page p2 = file.allocate();
            p2.insert(new Row(42, "Bob", 31).toBytes());
            file.write(p2);
        }
        byte[] all = Files.readAllBytes(path);
        assertEquals(3 * Page.PAGE_SIZE, all.length);
        // page number header of page 2 lives at byte 2 * 8192
        assertEquals(2, all[2 * Page.PAGE_SIZE + 3]);
    }

    @Test
    void tableSurvivesReopenAndSpansPages() throws Exception {
        Path path = dir.resolve("table.db");
        try (Table t = new Table(path)) {
            for (int i = 0; i < 1000; i++) {
                t.insert(new Row(i, "user" + i, i % 90));
            }
            assertTrue(t.pageCount() > 1);
        }
        try (Table t = new Table(path)) {
            assertEquals(1000, t.size());
            assertEquals(new Row(500, "user500", 500 % 90), t.findById(500).orElseThrow());
            assertTrue(t.delete(500));
        }
        try (Table t = new Table(path)) {
            assertTrue(t.findById(500).isEmpty());
            assertEquals(999, t.scan().size());
            List<Row> range = t.findIdRange(498, 502);
            assertEquals(4, range.size());
        }
    }

    @Test
    void duplicateIdRejected() throws Exception {
        try (Table t = new Table(dir.resolve("dup.db"))) {
            t.insert(new Row(1, "a", 1));
            assertThrows(IllegalArgumentException.class, () -> t.insert(new Row(1, "b", 2)));
        }
    }
}
