package com.gtnewhorizons.angelica.glsm.ffp;

import com.gtnewhorizon.gtnhlib.bytebuf.MemoryUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecentUploadsTest {

    @AfterEach
    void frameEnds() {
        RecentUploads.endFrame();
    }

    private static void write(int buffer, long offset, int size, int seed) {
        final ByteBuffer src = MemoryUtilities.memAlloc(size);
        for (int i = 0; i < size; i++) src.put(i, (byte) (seed + i * 7));
        RecentUploads.keep(buffer, offset, MemoryUtilities.memAddress0(src), size);
        // the caller reuses its memory right away
        for (int i = 0; i < size; i++) src.put(i, (byte) 0x55);
        MemoryUtilities.memFree(src);
    }

    private static boolean reads(int buffer, long offset, int size, int seed, int from) {
        final ByteBuffer dst = MemoryUtilities.memAlloc(size);
        try {
            if (!RecentUploads.read(buffer, offset, dst)) return false;
            assertEquals(0, dst.position());
            for (int i = 0; i < size; i++) assertEquals((byte) (seed + (from + i) * 7), dst.get(i), "byte " + i);
            return true;
        } finally {
            MemoryUtilities.memFree(dst);
        }
    }

    @Test
    void whatWasWrittenComesBackAlsoAfterGrowing() {
        write(3, 0, 1000, 1);
        for (int b = 10; b < 14; b++) write(b, 0, 900_000, b);
        assertTrue(reads(3, 0, 1000, 1, 0));
        assertTrue(reads(3, 200, 100, 1, 200));
        for (int b = 10; b < 14; b++) assertTrue(reads(b, 899_000, 1000, b, 899_000));
    }

    @Test
    void onlyTheWrittenPartIsKnown() {
        write(3, 64, 128, 5);
        assertTrue(reads(3, 64, 128, 5, 0));
        assertTrue(reads(3, 100, 20, 5, 36));
        assertFalse(reads(3, 0, 64, 5, 0));
        assertFalse(reads(3, 63, 10, 5, 0));
        assertFalse(reads(3, 190, 10, 5, 0));
        assertFalse(reads(4, 64, 128, 5, 0));
    }

    @Test
    void aLaterWriteReplacesAndForgetForgets() {
        write(3, 0, 256, 1);
        RecentUploads.forget(3);
        assertFalse(reads(3, 0, 256, 1, 0));
        write(3, 0, 128, 9);
        assertTrue(reads(3, 0, 128, 9, 0));
        assertFalse(reads(3, 0, 256, 9, 0));
    }

    @Test
    void nothingOutlivesTheFrame() {
        write(3, 0, 256, 1);
        RecentUploads.endFrame();
        assertFalse(reads(3, 0, 256, 1, 0));
    }
}
