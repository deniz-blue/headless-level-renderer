package lt.tsx.hlr.render;

import lt.tsx.hlr.api.CameraPose;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.joml.Matrix4f;

public record FarTerrainView(CameraPose pose, int distanceInChunks, LevelSky sky, RenderTarget target, Matrix4f modelView, Matrix4f projection) {
}
