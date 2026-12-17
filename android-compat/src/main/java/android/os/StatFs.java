package android.os;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** Desktop StatFs: file-system figures from java.nio's FileStore. */
public class StatFs {
    private long blockSize, total, free, available;

    public StatFs(String path) {
        restat(path);
    }

    public void restat(String path) {
        try {
            Path p = Paths.get(path);
            while (p != null && !Files.exists(p)) p = p.getParent();
            if (p == null) throw new IllegalArgumentException("Invalid path: " + path);
            FileStore store = Files.getFileStore(p);
            long bs;
            try {
                bs = store.getBlockSize();
            } catch (UnsupportedOperationException e) {
                bs = 4096;
            }
            blockSize = bs > 0 ? bs : 4096;
            total = store.getTotalSpace();
            free = store.getUnallocatedSpace();
            available = store.getUsableSpace();
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid path: " + path, e);
        }
    }

    @Deprecated public int getBlockSize() { return (int) blockSize; }
    public long getBlockSizeLong() { return blockSize; }
    @Deprecated public int getBlockCount() { return (int) getBlockCountLong(); }
    public long getBlockCountLong() { return total / blockSize; }
    @Deprecated public int getFreeBlocks() { return (int) getFreeBlocksLong(); }
    public long getFreeBlocksLong() { return free / blockSize; }
    public long getFreeBytes() { return free; }
    @Deprecated public int getAvailableBlocks() { return (int) getAvailableBlocksLong(); }
    public long getAvailableBlocksLong() { return available / blockSize; }
    public long getAvailableBytes() { return available; }
    public long getTotalBytes() { return total; }
}
