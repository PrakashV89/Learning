package com.java.minidb;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;

/**
 * A tiny table on top of {@link PageFile}: insert, look up by id, delete, scan.
 *
 * The index is a {@link TreeMap} from id to {@link RecordId}. It lives in memory
 * and is rebuilt by scanning the file on open. A real database stores the index
 * on disk too, as a B+tree made of pages (a good next exercise).
 *
 * Writes go straight to disk (no buffer pool, no WAL). Both are next steps.
 */
public final class Table implements Closeable {

    private final PageFile file;
    private final TreeMap<Integer, RecordId> index = new TreeMap<>();

    public Table(Path path) throws IOException {
        this.file = new PageFile(path);
        rebuildIndex();
    }

    private void rebuildIndex() throws IOException {
        for (int p = 0; p < file.pageCount(); p++) {
            Page page = file.read(p);
            for (int s = 0; s < page.getSlotCount(); s++) {
                byte[] rec = page.get(s);
                if (rec != null) {
                    index.put(Row.fromBytes(rec).getId(), new RecordId(p, s));
                }
            }
        }
    }

    public RecordId insert(Row row) throws IOException {
        if (index.containsKey(row.getId())) {
            throw new IllegalArgumentException("duplicate id " + row.getId());
        }
        byte[] rec = row.toBytes();

        // Only try the last page; if it's full, start a new one.
        Page page = file.pageCount() == 0 ? file.allocate() : file.read(file.pageCount() - 1);
        if (!page.canFit(rec.length)) {
            page = file.allocate();
        }
        int slot = page.insert(rec);
        file.write(page);

        RecordId rid = new RecordId(page.getPageNo(), slot);
        index.put(row.getId(), rid);
        return rid;
    }

    /** Index lookup: one page read instead of scanning the whole file. */
    public Optional<Row> findById(int id) throws IOException {
        RecordId rid = index.get(id);
        if (rid == null) {
            return Optional.empty();
        }
        byte[] rec = file.read(rid.getPageNo()).get(rid.getSlotNo());
        return rec == null ? Optional.empty() : Optional.of(Row.fromBytes(rec));
    }

    public Optional<RecordId> locate(int id) {
        return Optional.ofNullable(index.get(id));
    }

    public boolean delete(int id) throws IOException {
        RecordId rid = index.remove(id);
        if (rid == null) {
            return false;
        }
        Page page = file.read(rid.getPageNo());
        page.delete(rid.getSlotNo());
        file.write(page);
        return true;
    }

    /** Range query using the sorted index, like walking B+tree leaves. */
    public List<Row> findIdRange(int fromInclusive, int toInclusive) throws IOException {
        List<Row> out = new ArrayList<>();
        for (int id : index.subMap(fromInclusive, true, toInclusive, true).keySet()) {
            findById(id).ifPresent(out::add);
        }
        return out;
    }

    /** Full table scan: read every page, every slot. */
    public List<Row> scan() throws IOException {
        List<Row> out = new ArrayList<>();
        for (int p = 0; p < file.pageCount(); p++) {
            Page page = file.read(p);
            for (int s = 0; s < page.getSlotCount(); s++) {
                byte[] rec = page.get(s);
                if (rec != null) {
                    out.add(Row.fromBytes(rec));
                }
            }
        }
        return out;
    }

    public int pageCount() throws IOException { return file.pageCount(); }

    public int size() { return index.size(); }

    public void sync() throws IOException { file.sync(); }

    @Override
    public void close() throws IOException {
        file.sync();
        file.close();
    }
}
