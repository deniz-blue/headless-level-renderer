package lt.tsx.hlr.render.mixin;

import net.minecraft.world.level.block.entity.vault.VaultClientData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(VaultClientData.class)
public interface VaultClientDataInvoker {
    @Invoker("updateDisplayItemSpin")
    void hlr$updateDisplayItemSpin();
}
