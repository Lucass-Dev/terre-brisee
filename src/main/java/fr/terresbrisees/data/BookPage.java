package fr.terresbrisees.data;

import net.minecraft.resources.Identifier;

/** {@code locked} pages only appear once a quest reward opens them. */
public record BookPage(Identifier id, int order, String title, String text, Identifier requiredBuilding, int requiredLevel,
        boolean locked) {}
