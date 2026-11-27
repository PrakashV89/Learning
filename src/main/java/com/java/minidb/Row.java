package com.java.minidb;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * One row of our table: (id, name, age).
 *
 * On disk a row is just bytes, laid out like this:
 *
 * <pre>
 *   [ id : 4 bytes int ][ nameLen : 1 byte ][ name : nameLen bytes UTF-8 ][ age : 4 bytes int ]
 *
 *   Row(42, "Bob", 31)  ->  00 00 00 2A | 03 | 42 6F 62 | 00 00 00 1F
 * </pre>
 */
public final class Row {

    public static final int MAX_NAME_BYTES = 255; // nameLen is stored in 1 unsigned byte

    private final int id;
    private final String name;
    private final int age;

    public Row(int id, String name, int age) {
        if (name.getBytes(StandardCharsets.UTF_8).length > MAX_NAME_BYTES) {
            throw new IllegalArgumentException("name longer than " + MAX_NAME_BYTES + " bytes");
        }
        this.id = id;
        this.name = name;
        this.age = age;
    }

    public int getId() { return id; }
    public String getName() { return name; }
    public int getAge() { return age; }

    /** Turn this row into bytes. */
    public byte[] toBytes() {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buf = ByteBuffer.allocate(4 + 1 + nameBytes.length + 4);
        buf.putInt(id);
        buf.put((byte) nameBytes.length);
        buf.put(nameBytes);
        buf.putInt(age);
        return buf.array();
    }

    /** Read a row back from bytes (the reverse of {@link #toBytes()}). */
    public static Row fromBytes(byte[] bytes) {
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        int id = buf.getInt();
        int nameLen = buf.get() & 0xFF; // treat the byte as unsigned (0..255)
        byte[] nameBytes = new byte[nameLen];
        buf.get(nameBytes);
        int age = buf.getInt();
        return new Row(id, new String(nameBytes, StandardCharsets.UTF_8), age);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Row)) return false;
        Row r = (Row) o;
        return id == r.id && age == r.age && name.equals(r.name);
    }

    @Override
    public int hashCode() { return Objects.hash(id, name, age); }

    @Override
    public String toString() { return "Row(id=" + id + ", name=" + name + ", age=" + age + ")"; }
}
