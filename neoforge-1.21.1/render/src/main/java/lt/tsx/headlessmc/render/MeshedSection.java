package lt.tsx.headlessmc.render;

import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.SectionPos;
import org.jetbrains.annotations.Nullable;

record MeshedSection(SectionPos pos, long version, SectionCompiler.@Nullable Results results, @Nullable SectionBufferBuilderPack pack) {
    static MeshedSection empty(SectionPos pos, long version) {
        return new MeshedSection(pos, version, null, null);
    }

    void release() {
        if (results != null) results.release();
        if (pack != null) SectionMeshing.returnPack(pack);
    }
}
