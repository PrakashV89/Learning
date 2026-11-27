package com.java.minidb;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * The "disk manager": treats a file as an array of fixed-size pages.
 *
 * <pre>
 *   offset of page N = N * PAGE_SIZE
 *
 *   byte 0      8192       16384      24576
 *   ├──────────┼──────────┼──────────┼──────────┤
 *   │  page 0  │  page 1  │  page 2  │  page 3  │ ...
 * </pre>
 *
 * Uses positional read/write (pread/pwrite), the same approach as PostgreSQL
 * and MySQL, rather than a memory-mapped file.
 */
public final class PageFile implements Closeable {

    private final FileChannel channel;

    public PageFile(Path path) throws IOException {
        this.channel = FileChannel.open(path,
                StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        if (channel.size() % Page.PAGE_SIZE != 0) {
            throw new IOException("corrupt file: size " + channel.size()
                    + " is not a multiple of " + Page.PAGE_SIZE);
        }
    }

    public int pageCount() throws IOException {
        return (int) (channel.size() / Page.PAGE_SIZE);
    }

    private static long offsetOf(int pageNo) {
        return (long) pageNo * Page.PAGE_SIZE;
    }

    public Page read(int pageNo) throws IOException {
        if (pageNo < 0 || pageNo >= pageCount()) {
            throw new IllegalArgumentException("no such page: " + pageNo);
        }
        ByteBuffer dst = ByteBuffer.allocate(Page.PAGE_SIZE);
        long pos = offsetOf(pageNo);
        while (dst.hasRemaining()) { // a single read() may return fewer bytes than asked
            int n = channel.read(dst, pos + dst.position());
            if (n < 0) throw new IOException("unexpected end of file reading page " + pageNo);
        }
        return new Page(dst.array());
    }

    public void write(Page page) throws IOException {
        ByteBuffer src = ByteBuffer.wrap(page.bytes());
        long pos = offsetOf(page.getPageNo());
        while (src.hasRemaining()) {
            channel.write(src, pos + src.position());
        }
    }

    /** Make a new empty page at the end of the file. */
    public Page allocate() throws IOException {
        Page page = new Page(pageCount());
        write(page);
        return page;
    }

    /** fsync: don't return until the bytes are physically on disk. */
    public void sync() throws IOException {
        channel.force(true);
    }

    @Override
    public void close() throws IOException {
        channel.close();
    }
}
