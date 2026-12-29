#!/usr/bin/env python3
"""Recettes de chantier : un échantillon d'un matériau coûteux entouré de huit blocs courants
donne huit blocs de ce matériau. Les grands plans détaillés restent ainsi abordables en survie,
sans contourner la progression puisqu'il faut toujours posséder le matériau d'origine.

Usage : python3 tools/generate_bulk_recipes.py
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from schematic_io import D, mc, wr  # noqa: E402

# résultat : (échantillon au centre, bloc courant autour)
RECIPES = {
    'calcite': ('calcite', 'diorite'),
    'amethyst_block': ('amethyst_shard', 'stone'),
    'quartz_block': ('quartz', 'diorite'),
    'prismarine': ('prismarine_shard', 'stone'),
    'prismarine_bricks': ('prismarine_shard', 'stone_bricks'),
    'dark_prismarine': ('prismarine_shard', 'cobbled_deepslate'),
    'purpur_block': ('popped_chorus_fruit', 'stone'),
    'waxed_cut_copper': ('copper_ingot', 'stone'),
    'waxed_exposed_cut_copper': ('copper_ingot', 'granite'),
    'waxed_weathered_cut_copper': ('copper_ingot', 'mossy_cobblestone'),
    'waxed_oxidized_cut_copper': ('copper_ingot', 'tuff'),
    'red_mushroom_block': ('red_mushroom', 'oak_planks'),
    'brown_mushroom_block': ('brown_mushroom', 'oak_planks'),
    'mushroom_stem': ('brown_mushroom', 'birch_planks'),
    'moss_block': ('moss_block', 'dirt'),
    'bamboo_block': ('bamboo', 'oak_planks'),
    'bricks': ('brick', 'stone'),
    'sea_lantern': ('prismarine_crystals', 'glass'),
    'shroomlight': ('shroomlight', 'glass'),
    'ochre_froglight': ('ochre_froglight', 'glass'),
    'pearlescent_froglight': ('pearlescent_froglight', 'glass'),
    'verdant_froglight': ('verdant_froglight', 'glass'),
    'blue_terracotta': ('blue_terracotta', 'cobblestone'),
    'terres_brisees:brique_givre': ('terres_brisees:pierre_givre', 'stone'),
    'terres_brisees:pierre_givre': ('terres_brisees:pierre_givre', 'diorite'),
    'terres_brisees:brique_azur': ('terres_brisees:pierre_azur', 'stone'),
    'terres_brisees:brique_arcanique': ('terres_brisees:pierre_arcanique', 'stone'),
    'terres_brisees:brique_turquoise': ('terres_brisees:vase_turquoise', 'stone'),
    'terres_brisees:brique_vide': ('terres_brisees:pierre_vide', 'stone'),
    'terres_brisees:brique_echo': ('terres_brisees:pierre_echo', 'stone'),
    'terres_brisees:brique_abime': ('terres_brisees:pierre_abime', 'cobbled_deepslate'),
}


def main():
    for old in (D / 'recipe').glob('chantier_*.json'):
        old.unlink()
    for out, (core, base) in RECIPES.items():
        wr(f"recipe/chantier_{out.split(':')[-1]}", {
            'type': 'minecraft:crafting_shaped', 'category': 'building',
            'key': {'C': mc(core), 'B': mc(base)},
            'pattern': ['BBB', 'BCB', 'BBB'],
            'result': {'id': mc(out), 'count': 8},
        })
    print(f'{len(RECIPES)} recettes de chantier')


if __name__ == '__main__':
    main()
