# EcoShop — shop.yml Creation Reference

Complete reference for creating and editing `plugins/EcoShop/shop.yml` (EcoShop 1.10.0).

## Table of contents

1. [The basics](#the-basics)
2. [Categories](#categories)
3. [Entry type 1: regular items](#entry-type-1-regular-items)
4. [Entry type 2: enchanted books](#entry-type-2-enchanted-books)
5. [Entry type 3: command entries (virtual products)](#entry-type-3-command-entries-virtual-products)
6. [Entry type 4: gambling entries](#entry-type-4-gambling-entries)
7. [The main menu layout](#the-main-menu-layout)
8. [Error handling and validation](#error-handling-and-validation)
9. [Field quick reference](#field-quick-reference)
10. [A complete example file](#a-complete-example-file)

---

## The basics

- The file lives at `plugins/EcoShop/shop.yml`.
- On the first server start, EcoShop writes a default `shop.yml` (18 categories,
  700+ priced items) into the plugin folder automatically. You edit that copy;
  the jar only rewrites it if the file is missing.
- After editing, run `/ecoshop reload` (permission `ecoshop.admin`). The shop,
  GUI and messages are re-read without a restart.
- The whole file is one map: `categories:`. Every category has an `items:`
  list, and every list element is a map describing one product.

```yaml
categories:
  my-category:
    name: '&aMy Category'
    icon: DIAMOND
    slot: 10
    items:
    - {material: STONE, buy: 1, sell: 0.7}
```

**Formatting notes**

- Prices are plain decimals (`buy: 50`, `buy: 29999.99`). Two decimal places
  are kept internally; more precision is rounded on charge.
- `material` values are Bukkit `Material` enum names (`GRASS_BLOCK`,
  `NETHERITE_INGOT`, ...) targeting the Paper 26.2 registry.
- Color codes in `name` / `lore` use the `&x` format (`&a` green, `&l` bold,
  `&7` gray, ...).
- Item entries can be written inline (`- {material: X, buy: 1, sell: 0.7}`)
  or as expanded blocks (required when using multi-line `lore` or `command`
  lists).

## Categories

```yaml
categories:
  terrain:
    name: '&aStone & Terrain'   # optional; default "&f<id>"
    icon: GRASS_BLOCK           # optional; default CHEST
    slot: 10                    # optional; auto-placed when omitted
    items:
    - ...
```

| Field  | Required | Default        | Meaning                                                       |
|--------|----------|----------------|---------------------------------------------------------------|
| `name` | no       | `&f<category-id>` | Display name in the GUI title and category page title.     |
| `icon` | no       | `CHEST`        | Item shown in the main menu. Any valid item material. An invalid icon logs a warning and falls back to `CHEST`. |
| `slot` | no       | auto           | Fixed position in the 54-slot main menu. Only honoured if it is a usable interior slot (9–52) that is not already taken or reserved; otherwise the category is auto-placed. |
| `items`| yes      | —              | List of entries (see below). A category with no valid items still appears but is empty. |

- Category ids are case-insensitive internally (lowercased on load). Keep them
  stable: the automatic product keys of regular items are built from them
  (`<category-id>:<MATERIAL>`).
- Duplicate ids in YAML: the last one wins.

## Entry type 1: regular items

```yaml
items:
- {material: COBBLESTONE, buy: 0.45, sell: 0.32}
- {material: DIAMOND, buy: 4000, sell: 2800}
- {material: BARRIER, buy: 40, sell: 0}     # buy-only
```

| Field     | Required | Meaning |
|-----------|----------|---------|
| `material`| yes      | Bukkit material name. Unknown or non-item materials are skipped with a log warning. |
| `buy`     | see rule | Price the player pays. `buy > 0` makes the item buyable; `buy: 0` = display/sell-only. |
| `sell`    | see rule | Payout per item when selling (`/sell` menu, `/sellall`, `/sellhand`). `sell: 0` = not sellable. |

Rules:

- Both prices must be `>= 0`. A negative price makes the entry **skipped**
  with a log warning.
- Regular entries are identified by material alone, server-wide. When the same
  material appears in several categories, lookups use the **first** match in
  file order — list a material only once to keep buy/sell prices unambiguous.
- Bought items go straight to the player's inventory; if it is full the
  purchase is aborted (no partial charge).

## Entry type 2: enchanted books

```yaml
items:
- {material: ENCHANTED_BOOK, enchant: efficiency, level: 5, buy: 8200, sell: 0}
```

| Field     | Required | Meaning |
|-----------|----------|---------|
| `material`| yes      | Must be `ENCHANTED_BOOK` — the `enchant` field on any other material is rejected. |
| `enchant` | yes      | Minecraft enchantment id, snake_case: `aqua_affinity`, `sharpness`, `protection`, `efficiency`, `mending`, ... Unknown ids are skipped. |
| `level`   | no       | Default 1. Clamped to `[1, enchantment max level]`. |
| `buy`     | yes      | Must be `> 0`, otherwise the entry is skipped. |
| `sell`    | —        | **Always forced to 0** (buy-only). This prevents buy-low/sell-high loops. The shop GUI shows the enchantment and level on the book. |

Multiple books share the `ENCHANTED_BOOK` material; they are distinguished by
`enchant` + `level`, so you can stock every level of every enchantment as
separate products.

## Entry type 3: command entries (virtual products)

Buys no item: instead the configured commands run **as console**. Use this for
pets, ranks, music discs from another plugin, custom items — anything another
plugin or command can grant.

```yaml
items:
- material: PUFFERFISH
  name: '&d&lglorp'
  buy: 29999.99
  id: glorp                  # stable identity for purchase tracking
  max-per-player: 1          # one purchase per player, forever
  sell: 0
  lore:
  - '&7This hatches Glorp.'
  command:
  - 'lp user {player} permission set mcpets.access.glorp true'
  - 'mcpets spawn glorp {player} {checkPerm:false} -s'
```

| Field            | Required | Meaning |
|------------------|----------|---------|
| `material`       | yes      | Item shown in the GUI (icon only; nothing is handed over). |
| `command` / `commands` | yes | A single string or a list. `commands:` is the accepted plural alias. Commands run from console in order. `{player}` is replaced with the buyer's name. |
| `buy`            | yes      | Must be `> 0`, otherwise skipped. Buying always purchases exactly **1** (amount selection is bypassed). |
| `name`           | no       | Custom display name of the GUI icon (color codes allowed). |
| `lore`           | no       | List of lore lines on the GUI icon. |
| `id`             | no       | Stable product key used for purchase tracking and stats. Default: `<category>:<MATERIAL>:<hash of commands>`. **Set it explicitly** if you use `max-per-player` — see below. |
| `max-per-player` | no       | Purchase limit per player (command entries only). `0`/omitted = unlimited. The count is stored in SQLite and survives restarts. |
| `sell`           | no       | Ignored — command entries can never be sold (a `sell > 0` logs a warning). |

Notes:

- The player is charged **before** the commands run; a failed charge aborts
  the sale entirely.
- Once a player reaches `max-per-player`, further buys are blocked with the
  "already-owned" message.
- Keep `id` stable across edits. If you rely on the auto-generated key and
  later change the commands, the hash changes and purchase counters (and
  purchase stats) start from zero again. Changing `id` has the same effect —
  pick one and keep it.

## Entry type 4: gambling entries

A nested `gambling:` map turns the entry into a lottery ticket or slot-machine
roll. Two types exist.

### Jackpot ticket

```yaml
- material: PAPER
  id: mystery-jackpot-ticket
  name: '&c&lMYSTERY JACKPOT TICKET'
  buy: 50
  lore:
  - '&71% CHANCE TO WIN THE WHOLE ENTIRE JACKPOT!'
  gambling:
    type: jackpot
    win-chance: 1
    jackpot: 200
    increase-per-purchase: true
    increase-amount: 10
```

| Field                    | Required | Meaning |
|--------------------------|----------|---------|
| `type`                   | yes      | `jackpot` |
| `win-chance`             | yes      | Win probability in percent, `0 < x <= 100`. |
| `jackpot`                | yes      | Seed pot, must be `> 0`. |
| `increase-per-purchase`  | no       | `true` = every purchase grows the pot by `increase-amount`. `false`/omitted = fixed pot. |
| `increase-amount`        | no       | Pot growth per purchase, `>= 0`. |

- A win pays out the **entire current pot**, which then resets to the seed.
- The current pot is persisted in SQLite under the entry's product key and
  shown live in the shop GUI lore.
- `buy` must be `> 0`; buying is always exactly 1 ticket. `sell` is forced 0.
- `name`, `lore` and `id` work exactly like on command entries. The jackpot
  pot is stored under the product key, so **keep `id` stable** — changing it
  starts a new pot from the seed value.

### Random roll (slot machine)

```yaml
- material: AMETHYST_SHARD
  id: spin-for-netherite
  name: '&d&lSPIN FOR NETHERITE!!!'
  buy: 10
  gambling:
    type: random
    roll-seconds: 10
    use-percentages: true
    items:
    - {material: NETHERITE_INGOT, chance: 1}
    - {material: POISONOUS_POTATO, chance: 99}
```

| Field            | Required | Meaning |
|------------------|----------|---------|
| `type`           | yes      | `random` |
| `roll-seconds`   | no       | Spin animation length, clamped to 1–30. Default 5. |
| `use-percentages`| no       | `false`/omitted = every prize has equal odds (chance fields ignored). `true` = per-prize weights apply; weights are normalised, so they do **not** need to sum to 100. |
| `items`          | no       | Prize pool. Empty/omitted = every survival-obtainable item at equal odds (the default pool excludes creative/technical items like barrier, bedrock, spawn eggs). |

Each prize is either an **item prize** or a **command prize**:

```yaml
items:
# Item prize: the winner receives the item itself.
- {material: NETHERITE_INGOT, chance: 1}
# Command prize: winning runs console commands ({player} substituted) -
# any virtual product (pet, rank, custom item) can be rolled like an item.
- command: 'give {player} minecraft:light[block_state={level:"10"}]'
  display: LANTERN            # material shown on the spinning reel (default PAPER)
  name: '&d&lLight Level 10'  # label on the reel and in chat (default "Special Prize")
  chance: 5
```

| Prize field | Applies to     | Meaning |
|-------------|----------------|---------|
| `material`  | item prizes    | What the winner receives. Invalid materials are skipped with a warning. |
| `command`   | command prizes | String or list, run from console on win, `{player}` substituted. |
| `display`   | command prizes | Reel icon material. Optional; defaults to `PAPER`. |
| `name`      | command prizes | Label on the reel and in win messages. Optional. |
| `chance`    | both           | Weight. Only read when `use-percentages: true`; must be `> 0` then. |

A prize with neither `material` nor `command` makes the whole entry fail
validation and get skipped. As with the other special entries: `buy > 0`
required, exactly 1 purchase per click, `sell` forced 0, and `name`, `lore`,
`id` supported on the entry itself.

## The main menu layout

The main menu is a 54-slot chest (6 rows):

- Slot 0–8 and the outer edge: glass border.
- **Reserved slots** (a category `slot` pointing here is ignored and
  auto-placed): player head 45, stats button 51, close button 49, balance 53.
- **Auto-placement grid** (used when `slot` is omitted/invalid/taken), in
  order: `10, 12, 14, 16, 19, 21, 23, 25, 28, 30, 32, 34, 37, 39, 41, 43`
  (16 slots), then the gap columns `11, 13, 15, 17, 20, 22, 24, 26, 29, 31,
  33, 35, 38, 40, 42, 44` (another 16), then the free bottom-row spots
  `46, 47, 48, 50, 52` — 37 categories total before things run out.
- Valid range for a fixed `slot` is **9–52**; below 9 or above 52 the value is
  ignored.

Each category opens its own paginated view: 45 items per page (top 5 rows)
with Previous/Next page arrows in the bottom row. Categories are ordered by
their position in shop.yml, so the file order is also the display order.

## Error handling and validation

EcoShop never crashes on a bad shop.yml — invalid pieces are skipped with a
log line, everything else loads. What you will see in the console:

| Problem | Result |
|---|---|
| No `categories:` section | Severe error; no shop loads. |
| Unknown material / non-item material | Entry skipped, warning logged. |
| Negative `buy` or `sell` (regular items) | Entry skipped, warning logged. |
| `enchant` on a material other than `ENCHANTED_BOOK` | Entry skipped, warning logged. |
| Unknown enchantment id | Entry skipped, warning logged. |
| Book / command / gambling entry with `buy <= 0` | Entry skipped, warning logged. |
| `level` above the enchantment's max | Silently clamped to max. |
| `sell > 0` on a book/command/gambling entry | Sell ignored (warning for command entries). |
| Invalid category icon | Falls back to `CHEST`, warning logged. |
| Gambling `type` not `jackpot`/`random` | Entry skipped, warning logged. |
| `win-chance` outside `(0, 100]`, `jackpot <= 0`, negative `increase-amount`, `roll-seconds` outside 1–30 (after clamping), `chance <= 0` with `use-percentages`, prize without `material` and `command` | Gambling entry skipped, warning logged with the exact reason. |

After loading, the console prints
`Loaded <n> shop categories, <m> items` — check that count after editing to
catch silent skip mistakes.

## Field quick reference

| Field | Where | Type | Default | Notes |
|---|---|---|---|---|
| `name` | category / command / gambling | string | category: `&f<id>`; entries: item name | Color codes allowed. |
| `icon` | category | material | `CHEST` | Main-menu icon. |
| `slot` | category | int | auto | 9–52, unused, non-reserved. |
| `items` | category | list | — | Product entries. |
| `material` | all entries | material | — | Required. Icon for command/gambling entries. |
| `buy` | all entries | double | 0 | `> 0` required for books, command and gambling entries. |
| `sell` | regular / book / command / gambling | double | 0 | Forced 0 for books, command and gambling entries. |
| `enchant` | book entries | string | — | Snake_case enchantment id. |
| `level` | book entries | int | 1 | Clamped to enchantment max. |
| `command` / `commands` | command entries; random prizes | string/list | — | Console commands, `{player}` substituted. |
| `lore` | command / gambling | list | none | GUI lore lines. |
| `max-per-player` | command entries | int | 0 | 0 = unlimited. Persisted per player. |
| `id` | command / gambling | string | auto key | Stable product identity for limits, jackpot pots, stats. Keep stable. |
| `gambling.type` | gambling | `jackpot`/`random` | — | Required. |
| `gambling.win-chance` | jackpot | double | — | Percent, `0 < x <= 100`. |
| `gambling.jackpot` | jackpot | double | — | Seed pot, `> 0`. |
| `gambling.increase-per-purchase` | jackpot | bool | false | Grow the pot per purchase. |
| `gambling.increase-amount` | jackpot | double | 0 | Pot growth, `>= 0`. |
| `gambling.roll-seconds` | random | int | 5 | Clamped 1–30. |
| `gambling.use-percentages` | random | bool | false | Weighted vs equal odds. |
| `gambling.items` | random | list | survival pool | Prize list. |
| `gambling.items[].material` | random prize | material | — | Item prize. |
| `gambling.items[].command` | random prize | string/list | — | Command prize. |
| `gambling.items[].chance` | random prize | double | 0 | Weight, needs `use-percentages: true`. |
| `gambling.items[].display` | random command prize | material | `PAPER` | Reel icon. |
| `gambling.items[].name` | random command prize | string | `&dSpecial Prize` | Reel/chat label. |

## A complete example file

A minimal but complete shop.yml exercising every entry type:

```yaml
categories:
  blocks:
    name: '&aBlocks'
    icon: GRASS_BLOCK
    slot: 10
    items:
    - {material: DIRT, buy: 0.5, sell: 0.36}
    - {material: DIAMOND_BLOCK, buy: 36000, sell: 25200}
  books:
    name: '&dEnchanting'
    icon: ENCHANTED_BOOK
    slot: 12
    items:
    - {material: ENCHANTED_BOOK, enchant: mending, level: 1, buy: 22000, sell: 0}
    - {material: ENCHANTED_BOOK, enchant: sharpness, level: 5, buy: 5100, sell: 0}
  ranks:
    name: '&6Ranks'
    icon: NETHER_STAR
    slot: 14
    items:
    - material: NETHER_STAR
      name: '&6&lVIP Rank'
      buy: 10000
      id: vip-rank
      max-per-player: 1
      lore:
      - '&7One-time purchase.'
      command:
      - 'lp user {player} parent add vip'
      - 'broadcast &6{player} &7just bought &6VIP&7!'
  casino:
    name: '&cCasino'
    icon: DIAMOND
    slot: 16
    items:
    - material: PAPER
      id: big-jackpot
      name: '&c&lJACKPOT TICKET'
      buy: 100
      gambling:
        type: jackpot
        win-chance: 2
        jackpot: 500
        increase-per-purchase: true
        increase-amount: 25
    - material: AMETHYST_SHARD
      id: lucky-spin
      name: '&d&lLucky Spin'
      buy: 10
      gambling:
        type: random
        roll-seconds: 5
        use-percentages: true
        items:
        - {material: NETHERITE_INGOT, chance: 1}
        - {material: DIAMOND, chance: 9}
        - {material: POISONOUS_POTATO, chance: 90}
        - command: 'lp user {player} parent add lucky'
          display: NETHER_STAR
          name: '&d&lLucky Rank'
          chance: 1
```

Save it as `plugins/EcoShop/shop.yml`, run `/ecoshop reload`, and check the
console for `Loaded 4 shop categories, 7 items` plus any warnings.
