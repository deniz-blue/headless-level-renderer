package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.vertex.BufferUploader;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.common.wrappers.McObjectConverter_neoforge;
import com.seibel.distanthorizons.common.wrappers.world.ClientLevelWrapper_neoforge;
import com.seibel.distanthorizons.core.api.internal.ClientApi;
import com.seibel.distanthorizons.core.api.internal.rendering.DhRenderState;
import com.seibel.distanthorizons.core.util.math.Mat4f;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IClientLevelWrapper;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;

public final class DistantHorizonsTerrain {
    private static final ThreadLocal<FarTerrainView> DRAWN_VIEW = new ThreadLocal<>();

    private DistantHorizonsTerrain() {
    }

    public static @Nullable FarTerrainView viewDrawnOnThisThread() {
        return DRAWN_VIEW.get();
    }

    static @Nullable FarTerrain of(ClientLevel level) {
        if (!DhApi.Delayed.configs.graphics().renderingEnabled().getValue()) return null;
        return (layer, view) -> {
            if (layer == RenderType.solid()) drawInPlaceOfWindow(level, view, ClientApi.INSTANCE::renderLods);
            else if (layer == RenderType.cutout()) drawInPlaceOfWindow(level, view, ClientApi.INSTANCE::renderFadeOpaque);
            else if (layer == RenderType.tripwire()) drawInPlaceOfWindow(level, view, ClientApi.INSTANCE::renderFadeTransparent);
        };
    }

    private static void drawInPlaceOfWindow(ClientLevel level, FarTerrainView view, Runnable drawing) {
        DhRenderState state = ClientApi.RENDER_STATE;
        Mat4f windowModelView = state.mcModelViewMatrix;
        Mat4f windowProjection = state.mcProjectionMatrix;
        IClientLevelWrapper windowLevel = state.clientLevelWrapper;
        boolean windowDefersTransparency = DhApi.Delayed.renderProxy.getDeferTransparentRendering();
        DhApi.Delayed.renderProxy.setDeferTransparentRendering(false);
        DRAWN_VIEW.set(view);
        try {
            state.mcModelViewMatrix = McObjectConverter_neoforge.Convert(view.modelView());
            state.mcProjectionMatrix = McObjectConverter_neoforge.Convert(view.projection());
            state.clientLevelWrapper = ClientLevelWrapper_neoforge.getWrapper(level);
            drawing.run();
        } finally {
            state.mcModelViewMatrix = windowModelView;
            state.mcProjectionMatrix = windowProjection;
            state.clientLevelWrapper = windowLevel;
            DRAWN_VIEW.remove();
            DhApi.Delayed.renderProxy.setDeferTransparentRendering(windowDefersTransparency);
            BufferUploader.invalidate();
            view.target().bindWrite(true);
        }
    }
}
