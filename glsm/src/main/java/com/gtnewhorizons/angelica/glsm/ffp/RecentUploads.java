package com.gtnewhorizons.angelica.glsm.ffp;

import com.gtnewhorizon.gtnhlib.bytebuf.MemoryUtilities;
import com.gtnewhorizons.angelica.glsm.GLContextState;
import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnewhorizons.angelica.glsm.hooks.GLSMHooks;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.nio.ByteBuffer;

import static com.gtnewhorizons.angelica.glsm.backend.BackendManager.RENDER_BACKEND;

/**
 * What was written into buffers in this frame, for {@link FfpExtendedAttribs}: it needs the vertices of a mesh when the mesh is drawn for the
 * first time, mostly right after the upload. Where asking the card for them means waiting until it has drawn everything so far (several ms),
 * they are kept here until the frame ends. Every write to a buffer forgets it first, then only what was just written is known.
 * Client thread.
 */
public final class RecentUploads {
    static final int MAX_UPLOAD = 1 << 20;
    static final int MAX_FRAME = 16 << 20;

    private static final class Range {
        int at, size;
        long offset;
    }

    private static final Int2ObjectOpenHashMap<Range> byBuffer = new Int2ObjectOpenHashMap<>();
    private static final ObjectArrayList<Range> pool = new ObjectArrayList<>();
    private static ByteBuffer bytes;
    private static int used, taken;
    // Read by the frame plots
    public static long served, missed;

    private RecentUploads() {}

    /** After a write of size bytes from src to a buffer that {@link #forget} was told about. src 0: contents unknown. */
    public static void wrote(int buffer, long offset, long src, long size) {
        if (src == 0L || buffer == 0 || size <= 0 || size > MAX_UPLOAD || used + size > MAX_FRAME) return;
        if (GLSMHooks.immediateExtendedHandler == null || !RENDER_BACKEND.bufferReadsWait() || !GLStateManager.isMainThread()) return;
        final GLContextState glCtx = GLStateManager.ctx();
        if (glCtx.internalGlDepth > 0 || !GLSMHooks.immediateExtendedHandler.wantsExtended() || FfpExtendedAttribs.isStreaming(buffer)) return;
        keep(buffer, offset, src, (int) size);
    }

    static void keep(int buffer, long offset, long src, int size) {
        if (bytes == null || used + size > bytes.capacity()) {
            final ByteBuffer grown = MemoryUtilities.memAlloc(Math.max(1 << 20, Integer.highestOneBit(used + size) << 1));
            if (bytes != null) {
                MemoryUtilities.memCopy(MemoryUtilities.memAddress0(bytes), MemoryUtilities.memAddress0(grown), used);
                MemoryUtilities.memFree(bytes);
            }
            bytes = grown;
        }
        MemoryUtilities.memCopy(src, MemoryUtilities.memAddress0(bytes) + used, size);
        if (taken == pool.size()) pool.add(new Range());
        final Range r = pool.get(taken++);
        r.at = used;
        r.size = size;
        r.offset = offset;
        byBuffer.put(buffer, r);
        used += size;
    }

    /** The buffer is about to be written, mapped, deleted or bound where the card can write to it. */
    public static void forget(int buffer) {
        if (taken != 0) byBuffer.remove(buffer);
    }

    /** Fills dst from its position to its limit, or says that it can't. */
    static boolean read(int buffer, long offset, ByteBuffer dst) {
        final Range r = taken == 0 ? null : byBuffer.get(buffer);
        final int size = dst.remaining();
        if (r == null || offset < r.offset || offset + size > r.offset + r.size) {
            missed++;
            return false;
        }
        MemoryUtilities.memCopy(MemoryUtilities.memAddress0(bytes) + r.at + (offset - r.offset), MemoryUtilities.memAddress0(dst) + dst.position(), size);
        served++;
        return true;
    }

    static void endFrame() {
        if (taken == 0) return;
        byBuffer.clear();
        used = taken = 0;
    }
}
