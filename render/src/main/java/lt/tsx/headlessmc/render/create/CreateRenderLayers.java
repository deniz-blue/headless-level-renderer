package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.data.ModelData;

// Create gives its blocks their cutout and translucent layers in client setup, and NeoForge's ItemBlockRenderTypes.setRenderLayer only accepts them while the client loads.
final class CreateRenderLayers {
    private static final Direction[] QUAD_SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static final int VERTEX_INTS = 8;
    private static final int U_INT = 4;

    private enum Transparency { OPAQUE, CUT_OUT, TRANSLUCENT }

    private CreateRenderLayers() {
    }

    static void assignFromTextures() {
        BlockModelShaper models = Minecraft.getInstance().getModelManager().getBlockModelShaper();
        Map<BakedModel, Transparency> byModel = new IdentityHashMap<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("create")) continue;
            if (ItemBlockRenderTypes.BLOCK_RENDER_TYPES.containsKey(block)) continue;
            Transparency mostTransparent = Transparency.OPAQUE;
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                BakedModel model = models.getBlockModel(state);
                Transparency transparency = byModel.computeIfAbsent(model, unused -> transparency(model, state));
                if (transparency.compareTo(mostTransparent) > 0) mostTransparent = transparency;
            }
            if (mostTransparent != Transparency.OPAQUE) ItemBlockRenderTypes.BLOCK_RENDER_TYPES.put(block, renderTypes(mostTransparent));
        }
    }

    static ChunkRenderTypeSet renderTypesFromTextures(BakedModel model) {
        return renderTypes(transparency(model, null));
    }

    private static ChunkRenderTypeSet renderTypes(Transparency transparency) {
        return switch (transparency) {
            case OPAQUE -> ChunkRenderTypeSet.of(RenderType.solid());
            case CUT_OUT -> ChunkRenderTypeSet.of(RenderType.cutoutMipped());
            case TRANSLUCENT -> ChunkRenderTypeSet.of(RenderType.translucent());
        };
    }

    private static Transparency transparency(BakedModel model, BlockState state) {
        RandomSource random = RandomSource.create(42L);
        Transparency most = Transparency.OPAQUE;
        for (Direction side : QUAD_SIDES) {
            random.setSeed(42L);
            for (BakedQuad quad : model.getQuads(state, side, random, ModelData.EMPTY, null)) {
                Transparency transparency = coveredPixels(quad);
                if (transparency.compareTo(most) > 0) most = transparency;
                if (most == Transparency.TRANSLUCENT) return most;
            }
        }
        return most;
    }

    private static Transparency coveredPixels(BakedQuad quad) {
        TextureAtlasSprite sprite = quad.getSprite();
        NativeImage image = sprite.contents().getOriginalImage();
        int width = sprite.contents().width();
        int height = sprite.contents().height();
        float minU = 1.0F, minV = 1.0F, maxU = 0.0F, maxV = 0.0F;
        int[] vertices = quad.getVertices();
        for (int vertex = 0; vertex < vertices.length / VERTEX_INTS; vertex++) {
            float u = (Float.intBitsToFloat(vertices[vertex * VERTEX_INTS + U_INT]) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (Float.intBitsToFloat(vertices[vertex * VERTEX_INTS + U_INT + 1]) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
            minV = Math.min(minV, v);
            maxV = Math.max(maxV, v);
        }
        int fromX = clamp((int) Math.floor(minU * width + 0.001F), width);
        int toX = clamp((int) Math.ceil(maxU * width - 0.001F), width);
        int fromY = clamp((int) Math.floor(minV * height + 0.001F), height);
        int toY = clamp((int) Math.ceil(maxV * height - 0.001F), height);
        Transparency most = Transparency.OPAQUE;
        for (int y = fromY; y < Math.max(toY, fromY + 1); y++) {
            for (int x = fromX; x < Math.max(toX, fromX + 1); x++) {
                int alpha = image.getPixelRGBA(x, y) >>> 24;
                if (alpha == 255) continue;
                if (alpha != 0) return Transparency.TRANSLUCENT;
                most = Transparency.CUT_OUT;
            }
        }
        return most;
    }

    private static int clamp(int pixel, int size) {
        return Math.max(0, Math.min(size - 1, pixel));
    }
}
