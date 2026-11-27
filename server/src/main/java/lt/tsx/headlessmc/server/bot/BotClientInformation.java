package lt.tsx.headlessmc.server.bot;

import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;

final class BotClientInformation {
    static final ClientInformation VIEW_DISTANCE_2 = new ClientInformation(
        "en_us", 2, ChatVisiblity.FULL, true, 0, HumanoidArm.RIGHT, false, true
    );

    private BotClientInformation() {
    }
}
