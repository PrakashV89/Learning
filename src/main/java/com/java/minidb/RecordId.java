package com.java.minidb;

import java.util.Objects;

/**
 * The "address" of a row: which page it lives on and which slot in that page.
 * PostgreSQL calls this a ctid and prints it as (page,slot).
 */
public final class RecordId {

    private final int pageNo;
    private final int slotNo;

    public RecordId(int pageNo, int slotNo) {
        this.pageNo = pageNo;
        this.slotNo = slotNo;
    }

    public int getPageNo() { return pageNo; }
    public int getSlotNo() { return slotNo; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RecordId)) return false;
        RecordId r = (RecordId) o;
        return pageNo == r.pageNo && slotNo == r.slotNo;
    }

    @Override
    public int hashCode() { return Objects.hash(pageNo, slotNo); }

    @Override
    public String toString() { return "(" + pageNo + "," + slotNo + ")"; }
}
