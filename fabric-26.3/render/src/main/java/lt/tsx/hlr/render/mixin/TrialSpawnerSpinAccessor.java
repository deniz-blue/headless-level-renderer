package lt.tsx.hlr.render.mixin;

import net.minecraft.world.level.block.entity.trialspawner.TrialSpawnerStateData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TrialSpawnerStateData.class)
public interface TrialSpawnerSpinAccessor {
    @Accessor("spin")
    double hlr$spin();

    @Accessor("spin")
    void hlr$setSpin(double spin);

    @Accessor("oSpin")
    void hlr$setPreviousSpin(double spin);

    @Accessor("nextMobSpawnsAt")
    long hlr$nextMobSpawnsAt();
}
