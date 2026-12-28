Make your own items for Minecraft 1.21.1 in simple text files: names, stats, enchantments, food and skills. No Java needed.

**Install:** put the jar below in the `mods` folder of a NeoForge 1.21.1 install (21.1.150 or newer). On a server, the server and every player need this version. This is a beta, so back up your worlds.

**Start:** make a world with cheats on and look at the **Itemwright** page of the creative menu. The items are in `config/itemwright/items`. After a change, type `/itemwright reload`.

- Names, lore, colors, stats, enchantments, durability, food and rarity
- Skills when you use the item, hit, get hurt, kill, eat, or every few seconds
- Change an item in its file, and the ones players already have change too

**New in this version: slots**

- Items can have slots for runes, gems, crystals or whatever fits your world. You choose every name
- What's in the slots adds up to attunements, also yours: a few weak ones can unlock the same as one strong one
- The kind of gear decides what you get: the same rune can do something else in a sword than in a helmet
- Gear and gems from the game and other mods can join in
- The first start adds examples. Slots are explained in the README

**Fixed:** with both MagicSpells and Mobwright installed, spells or skills on items sometimes didn't work until you started the game again.

**Optional mods:** With MagicSpells 0.1.0-beta.7 or newer, items can cast spells and spells can make your items. With [Mobwright](https://github.com/TopKillin/Mobwright) 0.1.0-beta.6 or newer, mobs can drop, wear and trade your items, and items can use its skills.

**Made items with an older Mobwright?** The first start copies your files from `config/mobwright/items` to `config/itemwright/items`, and items in your worlds keep working.

Includes [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml) (Apache 2.0).
