package com.java.minidb;

import java.nio.ByteBuffer;

/**
 * A fixed-size "slotted page": the basic unit a database reads and writes.
 *
 * <pre>
 *  byte 0                                                          byte 8191
 *  ┌────────┬──────────────────────┬─────────────────┬─────────────────────┐
 *  │ header │ slot0 slot1 slot2 →  │   free space    │ ← row2 row1 row0    │
 *  └────────┴──────────────────────┴─────────────────┴─────────────────────┘
 *
 *  Header (8 bytes):
 *    0..3  pageNo        int
 *    4..5  slotCount     unsigned short
 *    6..7  freeSpaceEnd  unsigned short  (where the next row's bytes must end)
 *
 *  Each slot (4 bytes), starting at byte 8:
 *    offset  unsigned short   where the row starts inside this page
 *    length  unsigned short   how many bytes it takes (0 = deleted)
 * </pre>
 *
 * The slot array grows forward from the header; row bytes grow backward from
 * the end of the page. The page is full when the two meet.
 */
public final class Page {

    public static final int PAGE_SIZE = 8192;

    static final int HEADER_SIZE = 8;
    static final int SLOT_SIZE = 4;

    private static final int OFF_PAGE_NO = 0;
    private static final int OFF_SLOT_COUNT = 4;
    private static final int OFF_FREE_END = 6;

    private final ByteBuffer buf;

    /** Create a brand-new, empty page. */
    public Page(int pageNo) {
        this.buf = ByteBuffer.allocate(PAGE_SIZE);
        buf.putInt(OFF_PAGE_NO, pageNo);
        setSlotCount(0);
        setFreeSpaceEnd(PAGE_SIZE);
    }

    /** Wrap bytes that were read from disk. */
    public Page(byte[] bytes) {
        if (bytes.length != PAGE_SIZE) {
            throw new IllegalArgumentException("page must be exactly " + PAGE_SIZE + " bytes");
        }
        this.buf = ByteBuffer.wrap(bytes);
    }

    public int getPageNo() { return buf.getInt(OFF_PAGE_NO); }

    public int getSlotCount() { return buf.getShort(OFF_SLOT_COUNT) & 0xFFFF; }
    private void setSlotCount(int n) { buf.putShort(OFF_SLOT_COUNT, (short) n); }

    // "& 0xFFFF" reads the 2 bytes as unsigned (0..65535), so larger page sizes would still work
    private int getFreeSpaceEnd() { return buf.getShort(OFF_FREE_END) & 0xFFFF; }
    private void setFreeSpaceEnd(int v) { buf.putShort(OFF_FREE_END, (short) v); }

    private int slotPos(int slot) { return HEADER_SIZE + slot * SLOT_SIZE; }
    private int slotOffset(int slot) { return buf.getShort(slotPos(slot)) & 0xFFFF; }
    private int slotLength(int slot) { return buf.getShort(slotPos(slot) + 2) & 0xFFFF; }

    /** Bytes still free between the end of the slot array and the start of the row data. */
    public int freeSpace() {
        int slotArrayEnd = HEADER_SIZE + getSlotCount() * SLOT_SIZE;
        return getFreeSpaceEnd() - slotArrayEnd;
    }

    /** True if a record of this size (plus its new slot) fits. */
    public boolean canFit(int recordLength) {
        return freeSpace() >= recordLength + SLOT_SIZE;
    }

    /**
     * Copy record bytes into the page.
     *
     * @return the slot number, or -1 if the page is full
     */
    public int insert(byte[] record) {
        if (!canFit(record.length)) {
            return -1;
        }
        int slot = getSlotCount();
        int start = getFreeSpaceEnd() - record.length; // rows grow backwards from the end

        // 1. copy the row bytes into place
        for (int i = 0; i < record.length; i++) {
            buf.put(start + i, record[i]);
        }
        // 2. write the slot entry pointing at them
        buf.putShort(slotPos(slot), (short) start);
        buf.putShort(slotPos(slot) + 2, (short) record.length);
        // 3. update the header
        setSlotCount(slot + 1);
        setFreeSpaceEnd(start);
        return slot;
    }

    /** @return the record bytes, or null if the slot is empty/deleted. */
    public byte[] get(int slot) {
        if (slot < 0 || slot >= getSlotCount()) {
            return null;
        }
        int len = slotLength(slot);
        if (len == 0) {
            return null; // deleted
        }
        int off = slotOffset(slot);
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) {
            out[i] = buf.get(off + i);
        }
        return out;
    }

    /**
     * Mark a slot as deleted. The row bytes stay where they are (a "tombstone");
     * real databases reclaim this space later via compaction / VACUUM.
     */
    public boolean delete(int slot) {
        if (get(slot) == null) {
            return false;
        }
        buf.putShort(slotPos(slot) + 2, (short) 0);
        return true;
    }

    /** The raw 8192 bytes - exactly what goes to disk. */
    public byte[] bytes() { return buf.array(); }
}
