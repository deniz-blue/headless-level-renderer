package lt.tsx.headlessmc.render.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.impl.extension.PoseStackExtension;
import dev.engine_room.flywheel.lib.transform.PoseTransformStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

// Flywheel's own PoseStackMixin is a client mixin, so a dedicated server never applies it.
@Mixin(PoseStack.class)
abstract class FlywheelPoseStackMixin implements PoseStackExtension {
    @Unique
    private PoseTransformStack headlessmc$transformStack;

    @Override
    public PoseTransformStack flywheel$transformStack() {
        if (headlessmc$transformStack == null) headlessmc$transformStack = new PoseTransformStack((PoseStack) (Object) this);
        return headlessmc$transformStack;
    }
}
