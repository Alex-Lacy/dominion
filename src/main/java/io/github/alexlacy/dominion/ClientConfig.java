package io.github.alexlacy.dominion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Per-player display settings (config/dominion-client.toml). */
public final class ClientConfig {
    private ClientConfig() {}

    public enum BorderStyle { AUTO, WALL, PARTICLES, BOTH }

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.EnumValue<BorderStyle> BORDER_STYLE = BUILDER
            .comment("How territory borders are drawn. WALL: a low glowing wall and a ground line. PARTICLES: coloured dust along the",
                    "border, which every shader pack shows. BOTH. AUTO: the wall, plus particles while a shader pack (Iris/Oculus) is on.")
            .defineEnum("borderStyle", BorderStyle.AUTO);

    public static final ModConfigSpec SPEC = BUILDER.build();
}
