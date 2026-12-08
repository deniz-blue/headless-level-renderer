package lt.tsx.headlessmc.companion;

import net.neoforged.neoforge.common.ModConfigSpec;

final class CompanionConfig {
    static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue ENABLED;
    static final ModConfigSpec.IntValue PORT;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        ENABLED = builder.comment("Serve the HTTP endpoint on 127.0.0.1").define("enabled", true);
        PORT = builder.comment("0 picks a free port at each start; the port in use is written to http-port in the game folder, the token is in http-token")
            .defineInRange("port", 0, 0, 65535);
        SPEC = builder.build();
    }

    private CompanionConfig() {
    }
}
