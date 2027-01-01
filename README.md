# Itemwright (NeoForge 1.21.1)

Make your own items: names, stats, enchantments, food, skills, slots for runes, gems or anything else, and a forge to make them in. Items are simple text files. No Java needed.

You need Minecraft 1.21.1 with [NeoForge](https://neoforged.net) 21.1.150 or newer. Put the jar in your `mods` folder. On a
server, the server and every player need the same version.

It works by itself, and gets better with these:

| Mod | What you get |
|---|---|
| **Spellwright** 0.1.0-beta.7 or newer (it was called MagicSpells before beta.8) | Items can cast spells (`spell: fireball`), and spells can make your items |
| **Mobwright** 0.1.0-beta.6 or newer | Mobs can drop, wear and trade your items, and items can use Mobwright's skills (`do: ...`) |

## 1. Your first item

Start a world with cheats on. All items are on the **Itemwright** page of the creative menu.

Items are in `config/itemwright/items/`, in files ending in `.yml`. There can be many in one file, and you can have as many
files as you like. The first start puts some examples there.

```yaml
thunder_axe:
  item: iron_axe
  name: "&bThunder Axe"
  lore:
    - "&7It hums a little."
  stats: { damage: 10, attack-speed: 0.9, health: 4, speed: 5% }
  enchantments: { unbreaking: 3 }
```

After a change, type `/itemwright reload`. Mistakes are shown with their line number. A broken item keeps its old version until
you fix it.

| Command | What it does |
|---|---|
| `/itemwright give <player> <item> [amount]` | Gives one of your items. `@s` is yourself |
| `/itemwright list` | Shows all items. Click one to fill in the give command |
| `/itemwright slots <kind> <amount>` | Changes how many slots of that kind the item in your hand has |
| `/itemwright reload` | Reads the files again |

You need cheats on for these, or to be an admin on a server.

## 2. Options

| Option | Meaning |
|---|---|
| `item` | The normal item it's made from. It can be from another mod: `othermod:ruby_sword`. The only one you need |
| `name`, `lore` | The name, and lines of text under it. `&6` and `&#ff8800` give colors |
| `stats` | See below |
| `enchantments` | Like `{ sharpness: 3 }`. Higher than normal is fine |
| `durability`, `unbreakable` | How many uses it lasts, or `unbreakable: true` |
| `glow` | `true` to shine like something enchanted, `false` to never do that |
| `rarity` | `common`, `uncommon`, `rare` or `epic`. The color of a name without a color |
| `color` | For leather armor, like `"#ff8800"` |
| `model-data` | The number that resource packs use to give it another look |
| `fire-proof` | `true`: doesn't burn in lava |
| `food` | `food: 4`, or `{ hunger: 4, saturation: 5, seconds: 1.6, always: true }`. Makes anything edible |
| `skills` | See below |
| `needs` | Who can use it, see [Classes and jobs](#classes-and-jobs-needs-spellwright) |
| `slots`, `gear`, `fits`, `gives`, `takes-out` | See [Slots](#4-slots-runes-gems-and-so-on) |

**Stats** count while you hold it, or wear it if it's something to wear. They are `damage`, `attack-speed`, `health`,
`armor`, `armor-toughness`, `knockback-resistance`, `speed`, `jump`, `reach`, `mining-speed`, `luck`, `scale`, and others
with `attributes: { generic.step_height: 1 }`. For a weapon, `damage: 10` is the number you see on the item. With most
others you write what is added: a player has 20 health and 0.1 speed. `speed: 10%` is easier: that makes you 10% faster.

### Codes in the lore

Lore can show real values of whoever looks at the item. The codes are the same ones as in Spellwright and Mobwright:

```yaml
soul_charm:
  item: amethyst_shard
  name: "&5Soul Charm"
  lore:
    - "&7Life: &c%player:health:0%/%player:max-health%"
    - "&7Mana: &b%player:mana:0%/%player:max-mana%"
```

They only work in `lore`, not in `name`.

Start with who it's about, then what to show. A number can end with how many decimals you want: `%player:health:0%`.

| After `player:` | It becomes |
|---|---|
| `name`, `health`, `max-health`, `world`, `x`, `y`, `z`, `xp-level` | As you'd expect |
| `mana`, `max-mana`, `magic-level` | From Spellwright |
| `class`, `subclass`, `job-level:miner` | From Spellwright 0.1.0-beta.10 or newer |
| `rank:fireball`, `cooldown:fireball` | The mastery rank of a spell, and the seconds until it's ready. From Spellwright |
| `resource:heat`, `max-resource:heat` | Another resource from Spellwright's `config.yml` |

Variables of Spellwright, like `%var:souls%`, work too. The magic ones need Spellwright 0.1.0-beta.9 or newer.
A mistake is shown when you type `/itemwright reload`.

## 3. Skills

A skill says **when** something happens, and then a spell, a list of things to do, or `pull`.

| `when` | |
|---|---|
| `use` | You right-clicked with it. The item then doesn't do its normal thing any more |
| `attack` | You damaged something |
| `hurt` | You took damage and survived |
| `kill` | You killed something |
| `hook` | You reeled in a mob or player with this fishing rod. It still works as a normal rod |
| `consume` | You ate or drank it |
| `timer` | Again and again, with `every: 5` for every 5 seconds |

The item has to be where it belongs: a sword in your hand, a helmet on your head. Mobs that hold or wear it use its skills too.

### Spells (needs Spellwright)

```yaml
storm_axe:
  item: iron_axe
  skills:
    - when: attack
      spell: lightning
      chance: 20%
      cooldown: 3
```

| Option | Meaning |
|---|---|
| `spell` | The name of any spell, also your own from the Spell Forge. The player doesn't have to know it |
| `target` | `aim`: where you look. `self`: you. `other`: who you hit, or who hit you. Normally `aim` for `use`, `other` for `attack`, `hurt` and `hook`, and `self` for the rest |
| `chance` | How likely it is (100%) |
| `cooldown` | Seconds before it can happen again (0.5). For `use`, the time left shows above your hotbar |
| `power` | How strong the spell is (1) |
| `cost` | `true`: it takes what the spell normally costs, and the spell's own cooldown counts too. Otherwise it's free |

A spell that protects or heals you needs `target: self` with `when: hurt`, or it helps whoever hit you.

### Pull (needs no other mod)

`- { when: hook, pull: 1 }` brings whoever you hooked to you. With `pull: 0.5` they come about half way. It also works with
`attack` and `hurt`, and with `chance` and `cooldown`. Something that can't be knocked back can't be pulled either.

### Mobwright skills (needs Mobwright)

```yaml
healing_wand:
  item: stick
  skills:
    - when: use
      cooldown: 10
      target: self
      do:
        - heal: 6
        - sound: entity.player.levelup
```

These have the same options as the skills of mobs, with `if`, `target`, `cooldown` and everything you can write under `do`. They
are explained in Mobwright's README.

### Classes and jobs (needs Spellwright)

With Spellwright 0.1.0-beta.10 or newer, an item can be for some players only:

```yaml
ember_staff:
  item: blaze_rod
  name: "&6Ember Staff"
  needs: { class: fire_mage, magic-level: 5 }
  stats: { damage: 9 }
  skills:
    - { when: use, spell: fireball, cooldown: 2 }
```

| Under `needs` (all of it has to be true) | The player |
|---|---|
| `class: fire_mage` | Has this class or subclass. Or one of several: `[fire_mage, cleric]`. `any` is everyone who has a class |
| `job-level: { smith: 10 }` | Has at least this level in a job, or in all of several |
| `magic-level: 5` | Has at least this magic level |
| `not: { class: fire_mage }` | None of these is true |

The names are the ids in Spellwright's `classes.yml`, so your own classes and jobs work too.

- A line under the item says what it needs: green for what you have, red for what you don't.
- Others can still carry, hold and wear it, but it gives them no stats, no armor and no skills. Enchantments still work, and so does
  mining with it. What's in its slots counts as part of the item.
- Mobs and players in Creative can use everything.
- Without Spellwright, or with its classes or jobs switched off, this isn't checked and everyone can use it.

What a forge makes can have `needs` too, see below.

## 4. Slots: runes, gems and so on

Items can have slots, and other items fit in them. Together those unlock stats and skills. Itemwright itself doesn't know any
runes or gems: you decide what the slots are called, what fits, and what it does.

**Putting something in:** in your inventory, pick up the rune with the mouse and right-click the item with it.

There are three things to write, and the first start puts examples of all of them in `config/itemwright`:

**1. A kind of slot**, in `slots/`:

```yaml
rune:
  name: "&bRune slot"
```

**2. An attunement**, in `attunements/`: what you get for how much of it.

```yaml
fire:
  name: "&cFire"
  bonuses:
    - { at: 1, gear: weapon, each: true, stats: { damage: 1 } }
    - at: 4
      gear: weapon
      text: "&cBurning: &7hits set things on fire"
      skills:
        - { when: attack, spell: combust, cooldown: 2 }
    - { at: 4, gear: armor, text: "&cHot to the touch", stats: { armor: 3 } }
```

**3. The items**, in `items/`:

```yaml
rune_sword:
  item: iron_sword
  slots: { rune: 1-4 }

small_fire_rune:
  item: magma_cream
  fits: rune
  gives: { fire: 1 }

great_fire_rune:
  item: fire_charge
  fits: rune
  gives: { fire: 4 }
```

So four small ones do the same as a great one, and in armor they do something else than in a weapon.

| Option of an item | Meaning |
|---|---|
| `slots` | How many of each kind: `{ rune: 2, gem: 1 }`. With `1-4` every new item gets its own number. At most 12 together |
| `fits` | The kind of slot this goes in, or a list: `[rune, gem]` |
| `gives` | How much of which attunements it gives there: `{ fire: 1, blood: 2 }` |
| `takes-out` | This item takes the last thing out of a slot again. `takes-out: any`, or `{ from: rune, breaks: 25%, used-up: false }`. Without an item like that, things stay in |
| `gear` | What kind of gear this is, in your own words: `gear: staff`. Attunements can ask for it. Instead of what the normal item is |

| Option of a bonus | Meaning |
|---|---|
| `at` | How much of the attunement it takes. `4` is 4 or more. `2-3` stops at 3, for when something better takes its place |
| `gear` | Where it works, or a list. A word: `weapon` (`sword`, `axe`, `bow`, `crossbow`, `trident`, `mace`), `tool` (`pickaxe`, `axe`, `shovel`, `hoe`), `armor` (`helmet`, `chestplate`, `leggings`, `boots`), `shield`, `elytra`, `rod` (fishing rods), or one of your own. Or an item, or a tag like `"#minecraft:swords"`. Without it: everywhere |
| `needs` | Other attunements it also takes: `{ frost: 2 }` |
| `text` | A line on the item. It's gray as long as you don't have enough |
| `stats` | Like the stats of an item, but always added to what's there |
| `each` | `true`: the stats count once for every point |
| `skills` | Like the skills of an item |

With `by-hand: false` at a kind of slot, only [the forge](#5-the-forge) can put things in it.

**Force Pull** is a rune that's ready to use: every fishing rod has a slot for it. Make one in any [forge](#5-the-forge) from 4
amethyst shards and an ender pearl, put it in the rod, hook a mob and reel in. It's in the files called `examples-runes.yml`.
Delete those four if you don't want it.

**Items that aren't yours**, from the game or other mods, are written at the kind of slot:

```yaml
gem:
  name: "&aGem slot"
  fits:                       # what goes in
    emerald: { life: 1 }
    othermod:ruby: { fire: 2 }
  items:                      # what has these slots
    sword: 0-2
    othermod:ruby_sword: 3
```

Gear gets its slots when it's in a player's inventory. Everything that can't be stacked can have them. With
`when: use` in a slot, right-clicking doesn't do the normal thing of that item any more, so a bow can't shoot. Two damaged
items crafted into one lose what was in their slots; an anvil keeps the ones of the first.

## 5. The forge

The forge makes your items in three steps. **Crafting it:** a blast furnace and an anvil, anywhere in the crafting grid.

1. **Craft:** put things in its 3x3 grid. Click something in the list to see what goes where.
2. **Heat:** wait, like with a furnace. It goes on when you close the window.
3. **Anvil:** the result lands on the anvil, in the big slot. Put runes or other things in the four slots next to it, and
   choose what to do from the list. You can also put something there that you already have.

Like with an enchanting table, the blocks around it matter. You choose which ones, so it can be a different forge in every
world. Without the right blocks, the list shows what you could build. Point at something in the list to see what it needs.

Forges are in `config/itemwright/forges/`:

```yaml
blood_forge:
  name: "&4Blood Forge"
  needs: { stone: 8, lava: 2 }        # nothing works without these
  around: { stone: 1, lava: 4 }       # how much power every block gives
  particle: flame
  crafts:
    - gives: blood_blade
      grid:
        - [ none, redstone_block, none ]
        - [ none, redstone_block, none ]
        - [ none, blaze_rod, none ]
      power: 16
      time: 10
      slots: { blood: 1-3 }           # luck decides how many
    - gives: blood_drop
      items: { redstone: 4, ghast_tear: 1 }
      time: 5
```

The rest is like in the chapter about slots. A slot in `slots/`, what it does in `attunements/`, and the things in `items/`:

```yaml
blood:
  name: "&4Blood slot"
  by-hand: false          # only a forge can fill it

fruit:
  name: "&cFruit slot"
  by-hand: false
```

```yaml
blood:
  bonuses:
    - { each: true, stats: { damage: 1 } }

flame:
  bonuses:
    - { text: "&6Hits harder", stats: { damage: 4 } }
```

```yaml
blood_blade:
  item: iron_sword
  name: "&4Blood Blade"

blood_drop:
  item: redstone
  name: "&4Blood Drop"
  fits: blood
  gives: { blood: 1 }

flame_fruit:
  item: apple
  name: "&6Flame Fruit"
  gear: magic_fruit
  fits: fruit
  gives: { flame: 1 }
```

Now the forge makes a Blood Blade, and on the anvil you put Blood Drops in its slots. That last part needs no extra lines: every
forge can fill the slots of an item.

**Changing items on the anvil.** With `anvil` a forge can do more, like letting any weapon eat a fruit:

```yaml
fruit_forge:
  name: "&cFruit Forge"
  around: { redstone_block: 1 }
  anvil:
    - name: "&cEat the fruit"
      item: weapon
      with: { magic_fruit: 1, gold_ingot: 4 }     # the word is from "gear:", so one line works for all your fruits
      power: 8
      levels: 5
      slots: { fruit: 1 }             # the weapon gets room for one fruit
      puts-in: fruit                  # and the fruit goes in there
```

| Option of a forge | Meaning |
|---|---|
| `around` | How much power each block gives. A block, or a tag like `"#minecraft:logs"` |
| `needs` | How many of these have to be there before it works at all. Without `needs` and `around`, every forge can do this |
| `particle` | What flies from the blocks to the forge, like `flame`. Normally the letters of an enchanting table |
| `crafts` | What it makes from the grid |
| `anvil` | What it can do on the anvil, besides filling slots |

| Option under `crafts` | Meaning |
|---|---|
| `gives`, `amount` | What you get, and how many. It can be yours, from the game or from another mod |
| `grid` | At most 3 rows of 3, with `none` for an empty place. Something smaller can lie anywhere in the grid |
| `items` | Instead of `grid`: these, anywhere. `{ redstone: 16 }` is a stack of 16 |
| `time` | How many seconds it takes (10) |
| `power` | How much power it needs. With the same things written twice, the best one you have enough power for counts |
| `slots` | How many slots it gets. With `1-3` that's luck |
| `needs` | Who can make it, like `{ job-level: { smith: 10 } }`. See [Classes and jobs](#classes-and-jobs-needs-spellwright). Whoever last changed the grid counts |
| `name` | What it's called in the list |

| Option under `anvil` | Meaning |
|---|---|
| `item` | What has to lie on the anvil, or a list. Like `gear` of an attunement: a word, an item or a tag. The only one you always need |
| `with` | What it costs. At most 4 different things |
| `power`, `levels` | How much power it needs, and how many of your levels it costs |
| `gives` | The item turns into this one. It keeps its enchantments, its name from an anvil and what's in its slots, and it's as good as new |
| `slots` | How many slots it has afterwards. With `1-3` that's luck, but it's always at least one more than before |
| `needs` | Who can do it, the same as under `crafts` |
| `puts-in` | What it cost isn't gone, but goes in slots of this kind. It has to fit there |
| `name` | What it's called in the list |

In all of these you can write your own words from `gear:` too. Blocks count up to 2 blocks away to every side, from the floor
under the forge to one block above it. Nothing has to stay empty in between. Flowing lava and water don't count, only sources.
One spot can be more than one forge at the same time.

**Job XP:** with Spellwright 0.1.0-beta.10 or newer, working in a forge counts for jobs: what comes out of the grid as `craft`, and what you do
on the anvil as `anvil`. So the Smith of Spellwright's examples learns from it. Only filling slots gives nothing. In `classes.yml` you can also pay for one
of your items: `craft: { "itemwright:thunder_axe": 20 }`.

## 6. Using your items in other mods

- **Mobwright:** use the id everywhere an item is asked for: drops, equipment, `give`, trades. If one of your items has the same
  id as something else, write `itemwright:thunder_axe`. Type `/mobwright reload` if you added a new item.
- **Spellwright:** write `itemwright:thunder_axe` everywhere an item is asked for. For a spell that makes one, use
  *Give item* in the Spell Forge (your items are in its list), or `.instant.ConjureSpell` in a file:

  ```yaml
  summon-axe:
    spell-class: ".instant.ConjureSpell"
    name: SummonAxe
    add-to-inventory: true
    items:
      - itemwright:thunder_axe
      - othermod:ruby 1-3
  ```

- **Other mods:** `setSlots`, `slots` and `attunements` in the API change and read the slots of an item. See `com.example.itemwright.api.ItemwrightApi`.

## 7. Good to know

- When you change an item in the file, the ones in players' inventories change too. They keep their damage and the
  enchantments and name a player gave them. Items in chests change when someone takes them out.
- Custom items made from blocks can't be placed. In crafting, the game sees the normal item they're made from.
- **Made items with an older Mobwright?** Custom items used to be a part of that mod. The first start copies your files from
  `config/mobwright/items/` to `config/itemwright/items/`, and items in your worlds keep working. Change the new files from
  then on: the old ones aren't read any more. `/mobwright item give` is now `/itemwright give`.

Includes [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml) (Apache 2.0).
