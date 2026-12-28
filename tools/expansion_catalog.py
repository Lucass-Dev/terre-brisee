"""Catalogue des objets, blocs et créatures de l'extension 1.2.0."""

COLORS = ['blanc', 'orange', 'magenta', 'bleu_clair', 'jaune', 'vert_clair', 'rose', 'gris', 'gris_clair', 'cyan', 'violet', 'bleu',
          'marron', 'vert', 'rouge', 'noir']
RGB = {'blanc': 0xE8E8E8, 'orange': 0xF9801D, 'magenta': 0xC74EBD, 'bleu_clair': 0x3AB3DA, 'jaune': 0xFED83D, 'vert_clair': 0x80C71F,
       'rose': 0xF38BAA, 'gris': 0x6B7478, 'gris_clair': 0xB4B4AE, 'cyan': 0x169C9C, 'violet': 0x8932B8, 'bleu': 0x3C44AA,
       'marron': 0x835432, 'vert': 0x3F8F2A, 'rouge': 0xC0302A, 'noir': 0x3A3A48}

SEASONS = [('floraison', 'Floraison', 0xF0A0C8), ('ardeur', 'Ardeur', 0xF0A040), ('declin', 'Déclin', 0xC06030), ('givre', 'Givre', 0x90C8F0)]

# id: (name, tooltip, sprite)
ITEMS = {}
FOOD = {}


def add(i, name, tip, sprite, food=None):
    ITEMS[i] = (name, tip, sprite)
    if food:
        FOOD[i] = food


# Crops: id -> (kind, soil, stem, fruit, biomes)
CROPS = {
    'riz_azur': ('irrigated', None, 0x4A8A60, 0x80C0F0, ['marais_turquoise', 'foret_azur']),
    'melon_dore': ('irrigated', None, 0x508030, 0xF0C030, ['dunes_dorees', 'prairies_vives']),
    'tomate_arcanique': ('greenhouse', None, 0x3A7040, 0xD040C0, ['vallee_arcanique', 'jardins_de_petales']),
    'safran_pale': ('greenhouse', None, 0x607060, 0xE8E0C0, ['foret_blafarde', 'landes_de_pierre']),
    'lys_celeste': ('dimension', 'terreau_celeste', 0xA0C080, 0xFFF0B0, ['sanctuaire_celeste', 'prairies_celestes', 'vergers_dores']),
    'spore_abyssale': ('dimension', 'terreau_abyssal', 0x404050, 0x60C0E0, ['abime_noir', 'galeries_de_cendre', 'fosses_ardentes']),
    'poivre_infernal': ('dimension', 'terreau_infernal', 0x803020, 0xFF5020, ['braises_orange']),
    'fruit_du_vide': ('dimension', 'terreau_vide', 0x604080, 0xC080FF, ['jardins_violets']),
    'algue_turquoise': ('aquatic', 'lit_algues', 0x208080, 0x40E0D0, ['marais_turquoise', 'foret_azur']),
    'lotus_celeste': ('aquatic', 'lit_algues', 0x60A080, 0xFFF0F8, ['sanctuaire_celeste', 'prairies_celestes', 'vergers_dores']),
    'corail_noir': ('aquatic', 'lit_algues', 0x303040, 0xA04060, ['abime_noir', 'galeries_de_cendre', 'fosses_ardentes']),
}
add('riz_azur', 'Riz d’azur', 'Culture irriguée. Pousse près d’un canal d’irrigation.', ('wheat', 0x80C0F0, 0x4A8A60, 0xE0F4FF))
add('melon_dore', 'Melon doré', 'Culture irriguée. Pousse près d’un canal d’irrigation.', ('berry', 0xF0C030, 0x508030), (4, 0.4))
add('tomate_arcanique', 'Tomate arcanique', 'Culture de serre. Pousse sous un verre de serre ou dans la serre des cendres.', ('berry', 0xD040C0, 0x3A7040), (3, 0.4))
add('safran_pale', 'Safran pâle', 'Culture de serre. Pousse sous un verre de serre ou dans la serre des cendres.', ('flower', 0xE8E0C0, 0x607060, 0xE06040))
add('lys_celeste', 'Lys céleste', 'Culture du Paradis. Pousse sur un terreau céleste.', ('flower', 0xFFF0B0, 0xA0C080, 0xF0C040))
add('spore_abyssale', 'Spore abyssale', 'Culture des Enfers souterrains. Pousse sur un terreau abyssal.', ('mushroom', 0x60C0E0, 0x404050))
add('poivre_infernal', 'Poivre infernal', 'Culture du Nether. Pousse sur un terreau infernal.', ('root', 0xFF5020, 0x803020))
add('fruit_du_vide', 'Fruit du vide', 'Culture de l’End. Pousse sur un terreau du vide.', ('berry', 0xC080FF, 0x604080), (4, 0.5))
add('algue_turquoise', 'Algue turquoise', 'Culture aquatique. Pousse sur un lit d’algues.', ('weed', 0x40E0D0, 0x208080))
add('lotus_celeste', 'Lotus céleste', 'Culture aquatique du Paradis. Pousse sur un lit d’algues.', ('flower', 0xFFF0F8, 0x60A080, 0xF0D060))
add('corail_noir', 'Corail noir', 'Culture aquatique des Enfers souterrains. Pousse sur un lit d’algues.', ('weed', 0xA04060, 0x303040))

# Fish: id -> (name, color, biomes, dimension)
FISH = {
    'carpe_turquoise': ('Carpe turquoise', 0x30C0C0, ['marais_turquoise', 'foret_azur', 'jungle_primordiale'], 'minecraft:overworld'),
    'truite_givre': ('Truite de givre', 0x90C8F0, ['toundra_gelee', 'foret_blafarde', 'landes_de_pierre'], 'minecraft:overworld'),
    'anguille_braise': ('Anguille de braise', 0xF07030, ['terres_ecarlates', 'bois_d_automne', 'dunes_dorees'], 'minecraft:overworld'),
    'poisson_lune': ('Poisson-lune', 0xE080D0, ['vallee_arcanique', 'jardins_de_petales', 'prairies_vives'], 'minecraft:overworld'),
    'koi_celeste': ('Koï céleste', 0xF8E8A0, ['sanctuaire_celeste', 'prairies_celestes', 'vergers_dores'], 'terres_brisees:paradis'),
    'raie_abyssale': ('Raie abyssale', 0x504878, ['abime_noir', 'galeries_de_cendre', 'fosses_ardentes'], 'terres_brisees:enfers'),
}
for f, (n, col, _, _) in FISH.items():
    add(f, n, 'Prise d’aquaculture.', ('fish', col, 0xF0F0F0), (2, 0.2))
    add('alevin_' + f, f'Alevin : {n}', 'À relâcher dans un bassin d’aquaculture.', ('fish', col, 0x80C0E0))

SEASONAL = {'floraison': 'bourgeon_floraison', 'ardeur': 'fruit_ardeur', 'declin': 'feuille_declin', 'givre': 'baie_givre'}
add('bourgeon_floraison', 'Bourgeon de floraison', 'Récolte de la saison de floraison dans les biomes brisés.', ('flower', 0xF0A0C8, 0x60A050, 0xFFF0A0))
add('fruit_ardeur', 'Fruit d’ardeur', 'Récolte de la saison d’ardeur dans les biomes brisés.', ('berry', 0xF0A040, 0x806020), (3, 0.4))
add('feuille_declin', 'Feuille du déclin', 'Récolte de la saison du déclin dans les biomes brisés.', ('weed', 0xC06030, 0x804020))
add('baie_givre', 'Baie de givre', 'Récolte de la saison du givre dans les biomes brisés.', ('berry', 0x90C8F0, 0x406080), (3, 0.4))

LIVESTOCK = {'floraison': 'lait_floraison', 'ardeur': 'laine_ardeur', 'declin': 'oeuf_declin', 'givre': 'fourrure_givre'}
add('lait_floraison', 'Lait de floraison', 'Produit d’élevage de la floraison.', ('bottle', 0xF8E0EC, 0xC080A0))
add('laine_ardeur', 'Laine d’ardeur', 'Produit d’élevage de l’ardeur.', ('cloth', 0xF0B060, 0xC08030))
add('oeuf_declin', 'Œuf du déclin', 'Produit d’élevage du déclin.', ('egg', 0xD08050, 0x804020))
add('fourrure_givre', 'Fourrure de givre', 'Produit d’élevage du givre.', ('cloth', 0xD8ECF8, 0x80A8C8))

add('appat', 'Appât', 'Nourrit un bassin d’aquaculture.', ('lump', 0xA08060, 0x604030))
add('fourrage', 'Fourrage', 'Remplit une mangeoire.', ('wheat', 0xC8B060, 0x806830))
add('engrais', 'Engrais riche', 'Accélère les cultures avancées.', ('pouch', 0x806040, 0x60A040))

PROCESSED = ['farine_azur', 'fromage_affine', 'sauce_arcanique', 'confiture_celeste', 'poisson_fume', 'soupe_lotus',
             'brochette_abyssale', 'galette_doree', 'nectar_vide', 'cidre_declin', 'the_givre', 'ragout_saisons']
add('farine_azur', 'Farine d’azur', 'Moulue à la ferme.', ('pouch', 0xD0E4F4, 0x80A8C8))
add('fromage_affine', 'Fromage affiné', 'Affiné à la ferme.', ('cheese', 0xF0D070, 0xC0A040), (6, 0.7))
add('sauce_arcanique', 'Sauce arcanique', 'Préparée à la serre.', ('bowl', 0xC040B0, 0x8A5A2E, 0xF0A0E0))
add('confiture_celeste', 'Confiture céleste', 'Préparée à la serre.', ('bottle', 0xF8E090, 0xC0A040), (5, 0.6))
add('poisson_fume', 'Poisson fumé', 'Fumé à la ferme.', ('fish', 0xB08050, 0xE0C090), (7, 0.8))
add('soupe_lotus', 'Soupe de lotus', 'Cuisinée à la taverne. Régénération pendant 15 s.', ('bowl', 0xF0E0F0, 0x8A5A2E, 0xF0D060), (8, 0.9))
add('brochette_abyssale', 'Brochette abyssale', 'Cuisinée à la taverne. Force pendant 90 s.', ('skewer', 0x704878, 0x8A5A2E, 0xFF6030), (8, 0.9))
add('galette_doree', 'Galette dorée', 'Cuite à la taverne. Célérité pendant 90 s.', ('pie', 0xF0C040, 0xC89050), (7, 0.8))
add('nectar_vide', 'Nectar du vide', 'Pressé à la serre. Chute lente pendant 120 s.', ('bottle', 0xB070F0, 0x604080), (4, 0.5))
add('cidre_declin', 'Cidre du déclin', 'Boisson de saison de la taverne. Résistance pendant 90 s.', ('mug', 0xC07030, 0x8A5A2E, 0xFFE0B0), (4, 0.5))
add('the_givre', 'Thé de givre', 'Boisson de saison de la taverne. Résistance au feu pendant 120 s.', ('mug', 0xA0D0F0, 0x9AA0A8, 0xFFFFFF), (4, 0.5))
add('ragout_saisons', 'Ragoût des quatre saisons', 'Le plat des maîtres de la taverne. Force et résistance pendant 3 min.', ('bowl', 0xD08040, 0x8A5A2E, 0x90C8F0), (12, 1.0))

add('fragment_maree', 'Fragment de marée', 'Lâché par les monstres d’un biome en pleine marée de fracture.', ('prism', 0xA040E0, 0xF06080))
RARE = ['soie_lointaine', 'ambre_routes', 'encens_ancien', 'gemme_caravanes']
add('soie_lointaine', 'Soie lointaine', 'Marchandise rare rapportée par une caravane.', ('cloth', 0xE0C0F0, 0x9060C0))
add('ambre_routes', 'Ambre des routes', 'Marchandise rare rapportée par une caravane.', ('core', 0xE09020, 0x804010, 0xFFF0A0))
add('encens_ancien', 'Encens ancien', 'Marchandise rare rapportée par une caravane.', ('dust', 0xC0A080, 0x80C0A0))
add('gemme_caravanes', 'Gemme des caravanes', 'Marchandise rare rapportée par une caravane.', ('prism', 0x40C080, 0xF0D060))
add('carte_dessinee', 'Carte dessinée', 'Clic droit : affiche les structures visitées et leurs coffres encore fermés.', ('scroll', 0xC8A060, 0x6A4A2A, 0xC03030))
add('carte_stellaire', 'Carte stellaire', 'Clic droit : carte dessinée qui montre aussi les donjons connus.', ('scroll', 0x304890, 0xE0C060, 0xFFFFFF))
add('echo_fracture', 'Écho de la Fracture', 'Lâché par les boss des donjons d’après la Fracture.', ('core', 0x6030A0, 0xF0C060, 0xFFFFFF))
add('friandise', 'Friandise de familier', 'Nourrit un familier à la ménagerie et lui donne de l’expérience.', ('ration', 0xD09050, 0x804020))
add('lien_familier', 'Lien de familier', 'Sert à adopter un familier à la ménagerie.', ('talisman', 0x60B080, 0xF0D060))
add('cle_relais', 'Clé de relais', 'Ouvre les portes du relais des dimensions.', ('wand', 0x80C0F0, 0xE0B040))
add('sceau_alliance', 'Sceau d’alliance', 'Gagné en remplissant les contrats communs des factions.', ('seal', 0xE0B040, 0x3050A0))

# Relics: color -> (building, building name, relic name, effect text)
RELICS = {
    'blanc': ('taverne', 'Taverne', 'Chope de l’aube'),
    'orange': ('forge', 'Forge', 'Marteau ardent'),
    'magenta': ('ecole_des_arcanes', 'École des arcanes', 'Codex arcanique'),
    'bleu_clair': ('alchimiste', 'Alchimiste', 'Fiole de givre'),
    'jaune': ('marche', 'Marché', 'Balance dorée'),
    'vert_clair': ('ferme', 'Ferme', 'Faucille verdoyante'),
    'rose': ('serre_des_cendres', 'Serre des cendres', 'Arrosoir de pétales'),
    'gris': ('caserne', 'Caserne', 'Écu de granit'),
    'gris_clair': ('bibliotheque', 'Bibliothèque', 'Plume blafarde'),
    'cyan': ('cartographe', 'Cartographe', 'Sextant des marées'),
    'violet': ('observatoire', 'Observatoire', 'Lentille du vide'),
    'bleu': ('salle_des_coffres', 'Salle des coffres', 'Clé d’azur'),
    'marron': ('musee', 'Musée', 'Amphore d’écorce'),
    'vert': ('tour_alchimie', 'Tour d’alchimie', 'Racine ancienne'),
    'rouge': ('laboratoire', 'Laboratoire', 'Creuset écarlate'),
    'noir': ('sanctuaire_des_fragments', 'Sanctuaire des fragments', 'Reliquaire de l’abîme'),
}
RELIC_EFFECT = {
    'marche': 'Améliore les prix du marché de 10 %.',
    'salle_des_coffres': 'Ajoute 108 piles à la salle des coffres.',
    'tour_alchimie': 'Réduit de moitié le délai du confort de la tour d’alchimie.',
    'cartographe': 'Réduit de moitié le délai du retour au village et des services du cartographe.',
    'serre_des_cendres': 'Les bacs de la serre poussent deux fois plus vite et rapportent davantage.',
    'laboratoire': 'Augmente de 15 % les chances des expériences du laboratoire.',
    'caserne': 'Ajoute deux postes de garde à la caserne.',
    'sanctuaire_des_fragments': 'Ajoute trois places d’exposition au sanctuaire.',
}
for col, (b, bn, rn) in RELICS.items():
    add('relique_batisseur_' + col, rn, f'Relique de bâtisseur pour {bn}. ' + RELIC_EFFECT.get(b, f'Augmente le rendement et réduit les délais de ce bâtiment.'),
        ('relic', RGB[col], 0xE0B040))

# Blocks: id -> (name, kind, color, accent)
BLOCKS = {
    'bassin_aquaculture': ('Bassin d’aquaculture', 'basin', 0x8A6A48, 0x3A80C0),
    'canal_irrigation': ('Canal d’irrigation', 'canal', 0x8A8A8A, 0x3A80C0),
    'verre_serre': ('Verre de serre', 'glass', 0xC0F0D0, 0x80C090),
    'mangeoire': ('Mangeoire', 'trough', 0x9A7040, 0xD0B050),
    'lit_algues': ('Lit d’algues', 'soil', 0x3A6A70, 0x40C0B0),
    'terreau_celeste': ('Terreau céleste', 'soil', 0xE0D8B0, 0xF0C040),
    'terreau_abyssal': ('Terreau abyssal', 'soil', 0x2A2A34, 0x50B0D0),
    'terreau_infernal': ('Terreau infernal', 'soil', 0x6A2A20, 0xF07020),
    'terreau_vide': ('Terreau du vide', 'soil', 0xC8C090, 0xA060E0),
    'porte_relais': ('Porte de relais', 'gate', 0x405080, 0x90D0FF),
}

# Familiars
FAMILIARS = [
    ('glaneur', 'Glaneur', 'Récolte', 'harvest', 1, [('wheat', 16), ('lien_familier', 1)],
     'Récolte les cultures mûres autour de vous et les replante.',
     [('mousse', 'Mousse', (0x70A040, 0xC0A060, 0xF0E080), ('base', None, 0)),
      ('moisson', 'Moisson', (0xD0A040, 0x8A5A2E, 0xFFF0A0), ('level', None, 5)),
      ('petales', 'Pétales', (0xF090C0, 0x60A050, 0xFFF0F8), ('biome', 'jardins_de_petales', 0)),
      ('serre', 'Serre', (0x80D0A0, 0xE8F8F0, 0xF0C040), ('building', 'serre_des_cendres', 5))]),
    ('eclaireur', 'Éclaireur', 'Repérage', 'scout', 2, [('feather', 8), ('lien_familier', 1)],
     'Révèle les monstres proches et signale les coffres encore fermés.',
     [('plume', 'Plume', (0xA08060, 0xE0D0B0, 0xF0C040), ('base', None, 0)),
      ('faucon', 'Faucon', (0x6A5040, 0xC0A080, 0xF08040), ('level', None, 5)),
      ('azur', 'Azur', (0x4060C0, 0xA0C0F0, 0xFFFFFF), ('biome', 'foret_azur', 0)),
      ('astral', 'Astral', (0x303060, 0xE0C060, 0xFFFFFF), ('building', 'observatoire', 5))]),
    ('gardien', 'Gardien', 'Combat', 'combat', 3, [('iron_ingot', 8), ('lien_familier', 1)],
     'Attaque les monstres qui vous menacent et vous protège.',
     [('croc', 'Croc', (0x8A8A90, 0x505058, 0xF0D060), ('base', None, 0)),
      ('veteran', 'Vétéran', (0xA03030, 0x404048, 0xF0C040), ('level', None, 5)),
      ('ecarlate', 'Écarlate', (0xD04030, 0x602020, 0xFFC040), ('biome', 'terres_ecarlates', 0)),
      ('caserne', 'Caserne', (0xC0C8D0, 0x3050A0, 0xF0C040), ('building', 'caserne', 5))]),
    ('ondin', 'Ondin', 'Eau', 'water', 4, [('kelp', 8), ('lien_familier', 1)],
     'Vous aide à respirer et nager sous l’eau, et rapporte parfois une prise.',
     [('ecume', 'Écume', (0x40A0D0, 0xC0F0FF, 0xFFFFFF), ('base', None, 0)),
      ('corail', 'Corail', (0xF08080, 0xFFE0C0, 0xFFFFFF), ('level', None, 5)),
      ('turquoise', 'Turquoise', (0x20C0B0, 0x106060, 0xE0FFF8), ('biome', 'marais_turquoise', 0)),
      ('alchimie', 'Alchimie', (0x60D080, 0x8060C0, 0xF0FFC0), ('building', 'alchimiste', 5))]),
    ('passeur', 'Passeur', 'Dimensions', 'dimension', 6, [('ender_pearl', 2), ('lien_familier', 1)],
     'Vous protège selon la dimension où vous êtes et y trouve des ressources.',
     [('brume', 'Brume', (0x8060C0, 0x302040, 0xE0C0FF), ('base', None, 0)),
      ('faille', 'Faille', (0xC040E0, 0x201030, 0xFFE0FF), ('level', None, 5)),
      ('celeste', 'Céleste', (0xF8F4E8, 0xE0C060, 0xFFFFFF), ('biome', 'prairies_celestes', 0)),
      ('relais', 'Relais', (0x405080, 0x90D0FF, 0xFFFFFF), ('building', 'relais_dimensions', 5))]),
]

FACTION_BUILDINGS = {
    'gardiens': ('bastion_gardiens', 'Bastion des Gardiens', 'Champion de l’Aube', (0xE0E0E8, 0xC83C30, 0xF0C040)),
    'moissonneurs': ('grange_moissonneurs', 'Grange des Moissonneurs', 'Colosse des champs', (0xC8A050, 0x608030, 0xF0E080)),
    'artisans': ('forge_artisans', 'Atelier des Artisans', 'Automate de la Guilde', (0xC87840, 0x505058, 0x60E0F0)),
    'arpenteurs': ('comptoir_arpenteurs', 'Comptoir des Arpenteurs', 'Pisteur des brumes', (0x3C8A6A, 0xD8C080, 0xF0F0C0)),
}


def registry():
    return {
        'items': [{'id': i, **({'food': list(FOOD[i])} if i in FOOD else {}),
                   **({'stack': 1} if i in ('carte_dessinee', 'carte_stellaire') or i.startswith('relique_batisseur_') else {}),
                   **({'rare': True} if i in RARE or i.startswith('relique_batisseur_') or i in ('echo_fracture', 'sceau_alliance') else {}),
                   **({'drink': True} if i in ('nectar_vide', 'cidre_declin', 'the_givre') else {})} for i in ITEMS],
        'blocks': [{'id': b, 'kind': k} for b, (_, k, _, _) in BLOCKS.items()],
        'crops': [{'id': c, 'kind': k, **({'soil': s} if s else {})} for c, (k, s, *_) in CROPS.items()],
    }
