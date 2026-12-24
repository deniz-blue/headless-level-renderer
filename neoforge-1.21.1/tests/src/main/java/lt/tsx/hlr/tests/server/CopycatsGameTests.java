package lt.tsx.hlr.tests.server;

import lt.tsx.hlr.render.HeadlessLevelRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class CopycatsGameTests {
    private static final ResourceLocation COPYCAT_BLOCK = ResourceLocation.fromNamespaceAndPath("copycats", "copycat_block");

    private CopycatsGameTests() {
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureShowsCopycatsPlusMaterial(GameTestHelper helper) {
        CreateGameTests.assertCopycatMaterialShows(helper, BuiltInRegistries.BLOCK.get(COPYCAT_BLOCK).defaultBlockState());
    }
}
