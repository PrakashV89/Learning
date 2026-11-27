package com.java.bitcask;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Walks through every Bitcask feature step by step.
 *
 *   javac -d out src/main/java/com/java/bitcask/*.java
 *   java -cp out com.java.bitcask.BitcaskDemo
 */
public class BitcaskDemo {

    public static void main(String[] args) throws IOException {
        Path dir = Files.createTempDirectory("bitcask");
        long maxFile = 64 * 1024; // small 64 KB files so we can watch rotation happen

        System.out.println("=== Step 1: put and get ===");
        try (Bitcask db = new Bitcask(dir, maxFile)) {
            db.put("42", "Bob,31");
            db.put("7", "Alice,28");
            System.out.println("get(42) = " + db.get("42"));
            System.out.println("get(7)  = " + db.get("7"));
            System.out.println("get(99) = " + db.get("99") + "   (never written)");
        }

        System.out.println("\n=== Step 2: update = append a new version ===");
        try (Bitcask db = new Bitcask(dir, maxFile)) {
            long before = db.diskSize();
            db.put("42", "Bob,32");
            System.out.println("get(42) = " + db.get("42") + "   (newest wins)");
            System.out.println("disk grew " + before + " -> " + db.diskSize()
                    + " bytes: the old 'Bob,31' is still in the file, just unused");
        }

        System.out.println("\n=== Step 3: delete = append a tombstone ===");
        try (Bitcask db = new Bitcask(dir, maxFile)) {
            db.delete("7");
            System.out.println("get(7) = " + db.get("7"));
        }
        try (Bitcask db = new Bitcask(dir, maxFile)) {
            System.out.println("after restart, get(7) = " + db.get("7")
                    + "   (tombstone on disk remembered the delete)");
        }

        System.out.println("\n=== Step 4: lots of writes -> file rotation ===");
        try (Bitcask db = new Bitcask(dir, maxFile)) {
            for (int i = 0; i < 1000; i++) {
                db.put("user:" + i, "some profile data for user " + i);
            }
            // Update the same 10 keys over and over: creates lots of dead records
            for (int round = 0; round < 500; round++) {
                for (int i = 0; i < 10; i++) {
                    db.put("user:" + i, "updated " + round);
                }
            }
            System.out.println("live keys: " + db.keyCount() + ", files: " + db.fileCount()
                    + ", disk: " + db.diskSize() / 1024 + " KB");
            listFiles(dir);
        }

        System.out.println("\n=== Step 5: merge (compaction) throws away dead records ===");
        try (Bitcask db = new Bitcask(dir, maxFile)) {
            long before = db.diskSize();
            db.merge();
            System.out.println("disk: " + before / 1024 + " KB -> " + db.diskSize() / 1024
                    + " KB, files: " + db.fileCount() + ", live keys: " + db.keyCount());
            System.out.println("get(user:3) = " + db.get("user:3") + "   (latest value kept)");
            listFiles(dir);
        }

        System.out.println("\n=== Step 6: crash in the middle of a write ===");
        Path lastFile;
        try (Bitcask db = new Bitcask(dir, maxFile)) {
            db.put("safe", "this write finished");
            lastFile = db.fileFor(lastId(dir));
        }
        // Simulate power loss: only half a record made it to disk
        ByteBuffer rec = Bitcask.encode("half", "this write was cut off".getBytes(), 22);
        try (FileChannel ch = FileChannel.open(lastFile, StandardOpenOption.APPEND)) {
            rec.limit(rec.limit() / 2);
            ch.write(rec);
        }
        try (Bitcask db = new Bitcask(dir, maxFile)) {
            System.out.println("get(safe) = " + db.get("safe"));
            System.out.println("get(half) = " + db.get("half") + "   (broken record ignored)");
        }

        deleteAll(dir);
    }

    private static int lastId(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString())
                    .filter(n -> n.matches("data-\\d+\\.log"))
                    .mapToInt(n -> Integer.parseInt(n.substring(5, n.length() - 4)))
                    .max().orElse(1);
        }
    }

    private static void listFiles(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            s.sorted().forEach(p -> {
                try {
                    System.out.println("   " + p.getFileName() + "  " + Files.size(p) + " bytes");
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
    }

    private static void deleteAll(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }
}
