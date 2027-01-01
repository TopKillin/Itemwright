Make your own items for Minecraft 1.21.1 in simple text files: names, stats, enchantments, food, skills, slots and forges. No Java needed.

**Install:** put the jar below in the `mods` folder of a NeoForge 1.21.1 install (21.1.150 or newer). On a server, the server and every player need this version. This is a beta, so back up your worlds.

**Start:** make a world with cheats on and look at the **Itemwright** page of the creative menu. The items are in `config/itemwright/items`. After a change, type `/itemwright reload`.

- Names, lore, colors, stats, enchantments, durability, food and rarity
- Skills when you use the item, hit, get hurt, kill, eat, or every few seconds
- Change an item in its file, and the ones players already have change too

**New in this version: classes and jobs** (with Spellwright 0.1.0-beta.10 or newer)

- Items can be for some players only: `needs: { class: fire_mage, magic-level: 5 }`. For others they have no stats and no skills. A line under the item says what you need, and what you have already
- What a forge makes can need a job: `needs: { job-level: { smith: 10 } }`
- Working in a forge gives job XP
- Lore can show `%player:class%`, `%player:subclass%` and `%player:job-level:smith%`

**Codes in the lore**

- The lore of an item can show real values of whoever looks at it: `%player:health%`, `%player:xp-level%` and more
- With Spellwright 0.1.0-beta.9 or newer also `%player:mana%`, `%player:magic-level%`, the rank and cooldown of a spell, and your own variables

**Fishing rods**

- **Force Pull Rune**, ready to use: put it in any fishing rod, hook a mob and reel in, and it flies to you
- Skills can wait for `when: hook`, and `pull: 1` works without any other mod

**The forge**

- A block made from a blast furnace and an anvil. Craft in its 3x3 grid, wait while it heats, and then add runes or other things on the anvil
- The blocks around it matter, and you choose which

**Slots**

- Items can have slots for runes, gems, crystals or whatever fits your world. You choose every name
- What's in the slots adds up to attunements, also yours: a few weak ones can unlock the same as one strong one
- The kind of gear decides what you get: the same rune can do something else in a sword than in a helmet
- Gear and gems from the game and other mods can join in
- The first start adds examples. Slots are explained in the README

**Optional mods:** With Spellwright 0.1.0-beta.7 or newer (it was called MagicSpells before beta.8), items can cast spells and spells can make your items. With [Mobwright](https://github.com/TopKillin/Mobwright) 0.1.0-beta.6 or newer, mobs can drop, wear and trade your items, and items can use its skills.

**Made items with an older Mobwright?** The first start copies your files from `config/mobwright/items` to `config/itemwright/items`, and items in your worlds keep working.

Includes [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml) (Apache 2.0).
