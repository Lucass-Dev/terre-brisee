package fr.terresbrisees.data;

import net.minecraft.resources.Identifier;

public record BookPage(Identifier id, int order, String title, String text, Identifier requiredBuilding, int requiredLevel) {}
