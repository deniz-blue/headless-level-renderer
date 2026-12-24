package lt.tsx.hlr.render;

import it.unimi.dsi.fastutil.ints.IntArrays;
import it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet;
import org.jetbrains.annotations.Nullable;

public final class QuadVertexSharing {
    private static @Nullable ObjectOpenCustomHashSet<int[]> seen;

    private QuadVertexSharing() {
    }

    public static synchronized void start() {
        seen = new ObjectOpenCustomHashSet<>(IntArrays.HASH_STRATEGY);
    }

    public static synchronized void stop() {
        seen = null;
    }

    public static synchronized int[] equalArraySeenBefore(int[] vertices) {
        return seen == null ? vertices : seen.addOrGet(vertices);
    }
}
