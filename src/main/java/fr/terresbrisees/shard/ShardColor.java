package fr.terresbrisees.shard;

import java.util.Locale;
import net.minecraft.world.item.DyeColor;

/** The 16 shard colors. Registry entries exist for all of them; content is defined in data/shard. */
public enum ShardColor {
    BLANC(DyeColor.WHITE, 0xF2F2F2),
    ORANGE(DyeColor.ORANGE, 0xF9801D),
    MAGENTA(DyeColor.MAGENTA, 0xC74EBD),
    BLEU_CLAIR(DyeColor.LIGHT_BLUE, 0x3AB3DA),
    JAUNE(DyeColor.YELLOW, 0xFED83D),
    VERT_CLAIR(DyeColor.LIME, 0x80C71F),
    ROSE(DyeColor.PINK, 0xF38BAA),
    GRIS(DyeColor.GRAY, 0x6B7478),
    GRIS_CLAIR(DyeColor.LIGHT_GRAY, 0xB4B4AE),
    CYAN(DyeColor.CYAN, 0x169C9C),
    VIOLET(DyeColor.PURPLE, 0x8932B8),
    BLEU(DyeColor.BLUE, 0x3C44AA),
    MARRON(DyeColor.BROWN, 0x835432),
    VERT(DyeColor.GREEN, 0x3F8F2A),
    ROUGE(DyeColor.RED, 0xC0302A),
    NOIR(DyeColor.BLACK, 0x2A2A33);

    public final DyeColor dye;
    public final int rgb;

    ShardColor(DyeColor dye, int rgb) {
        this.dye = dye;
        this.rgb = rgb;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ShardColor byId(String id) {
        for (ShardColor c : values()) {
            if (c.id().equals(id)) {
                return c;
            }
        }
        throw new IllegalArgumentException("couleur d'éclat inconnue " + id);
    }
}
