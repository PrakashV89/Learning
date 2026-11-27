package com.java.minidb;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Run me: inserts rows, shows their (page,slot) addresses, reopens the file to
 * prove the data survived, and hex-dumps the raw bytes on disk.
 *
 *   javac -d out src/main/java/com/java/minidb/*.java
 *   java -cp out com.java.minidb.MiniDbDemo
 */
public class MiniDbDemo {

    public static void main(String[] args) throws IOException {
        Path path = Files.createTempFile("minidb", ".db");

        System.out.println("=== 1. Insert rows ===");
        try (Table t = new Table(path)) {
            System.out.println("Row(42, Bob, 31) stored at " + t.insert(new Row(42, "Bob", 31)));
            System.out.println("Row(7, Alice, 28) stored at " + t.insert(new Row(7, "Alice", 28)));

            // Fill past one page so we can see a second page get allocated
            for (int i = 100; i < 1000; i++) {
                t.insert(new Row(i, "user" + i, 20 + i % 50));
            }
            System.out.println("Rows: " + t.size() + ", pages: " + t.pageCount()
                    + ", file size: " + Files.size(path) + " bytes");
            System.out.println("Row 999 lives at " + t.locate(999).get());
        }

        System.out.println("\n=== 2. Close and reopen (data comes back from disk) ===");
        try (Table t = new Table(path)) {
            System.out.println("findById(42)  -> " + t.findById(42).orElse(null));
            System.out.println("findIdRange(100..103) -> " + t.findIdRange(100, 103));
            t.delete(7);
            System.out.println("after delete(7), findById(7) -> " + t.findById(7).orElse(null));
        }

        System.out.println("\n=== 3. Raw bytes of page 0 on disk ===");
        try (RandomAccessFile raf = new RandomAccessFile(path.toFile(), "r")) {
            byte[] page0 = new byte[Page.PAGE_SIZE];
            raf.readFully(page0);
            System.out.println("Header + first two slots (bytes 0..15):");
            hexDump(page0, 0, 16);
            System.out.println("Last 12 bytes of the page = Row(42, Bob, 31), the first row inserted:");
            hexDump(page0, Page.PAGE_SIZE - 12, 12);
            System.out.println("  read it as: 00 00 00 2a = id 42 | 03 = name length | 42 6f 62 = \"Bob\" | 00 00 00 1f = age 31");
        }

        Files.delete(path);
    }

    private static void hexDump(byte[] data, int from, int len) {
        StringBuilder sb = new StringBuilder(String.format("  %08x: ", from));
        for (int i = from; i < from + len; i++) {
            sb.append(String.format("%02x ", data[i]));
        }
        System.out.println(sb);
    }
}
