# Attributes_LD audit (2026-12-19)

## Scope and what the mod is

- Minecraft 1.21.1, Fabric (loader 0.18.4, Fabric API 0.116.9), Mojang mappings, Java 21. No other compile dependencies.
- **Audited source: the working tree, not commit 9db986a.** HEAD is still `mod_version=1.0-SNAPSHOT` and has none of the
  1.2.x code. The live 1.2.1 code exists only as uncommitted changes. I checked that the working tree matches the deployed
  jar `server-updates/2026-11-15-attributes-ld-1.2.1-tick-skip/mods/Attributes_LD-1.2.1.jar`: same class list, same
  constants, and byte-identical tags and lang files.
- What the mod does:
  - Registers 23 weapon-type attributes (`<type>_damage`, `shield_bonus`), one `_percent` twin for each, and 11
    config-defined percent converters (`ranged_damage_percent`, `<school>_power_percent`) in `BuiltInRegistries.ATTRIBUTE`.
    The registration runs from `Attributes.<clinit>`.
  - Adds these attributes to players.
  - On the server player tick, sets one transient `ADD_MULTIPLIED_TOTAL` modifier on attack damage, worked out from the
    item tags of the held items. It also sets one `ADD_MULTIPLIED_BASE` modifier on each converter target
    (`ranged_weapon:damage`, `spell_power:*`).
  - 1.2.1 adds an attribute-map change counter so unchanged players skip the recompute.
- **Not in this mod:** crit, evasion, haste, damage reduction and the 100+% storage do not exist in this repo. They must
  live elsewhere (e.g. Eden_LD) and were not audited.
- **Files reviewed:** all 31 Java files, the mixin config, `fabric.mod.json`, `build.gradle`, all 23 item tags and both
  lang files.
- **Cross-checks:**
  - Vanilla 1.21.1 bytecode: `AttributeSupplier.Builder.build` uses `buildKeepingLast`; `getModifiers` copies;
    `RangedAttribute.sanitizeValue` handles NaN.
  - Better Combat 2.4.0 bytecode: `PlayerAttackHelper.swapHandAttributes`.
  - Live tag contents through the Inspector MCP.
  - Live `attributes_ld.json` copy from 2026-11-27, which equals the defaults.
- **Limitations:** nothing was built or run. Spell Power, Ranged Weapon API and Kev's attribute panel were reasoned
  about, not decompiled. There is no security or dupe surface: the mod has no packets, commands, inventory or block
  entities, and stores nothing persistent. Its only state is transient modifiers.

No Critical or High findings.

**Status 2026-12-20:** all five Mediums are fixed (1.2.2 is live); the M5 commits are not pushed yet. Lows (1.2.3, not committed): L3, L4, L5 fixed; L2 partly; L1 documented, display change needs LeDok.

---

## Medium

### M1. Registry contents come from a local, unsynced config file, so config drift breaks joins and bad keys crash startup
**Status: fixed in 1.2.2 (live 2026-12-20).** Converter names are fixed in code (`config/PercentConverters.java`, same 11 and order as 1.2.1); the config only sets targets; unknown keys are ignored with a warning, invalid targets turn the converter off with a warning.
`src/main/java/net/ledok/attributes_ld/registry/AttributeRegistry.java:73-85`, `config/AttributesLdConfig.java:23-50`

**Problem.** Every key in `percentConverters` becomes a registry entry `attributes_ld:<key>`. This happens on both
client and server, each reading its own `config/attributes_ld.json`. The pack ships no copy of this file
(`falleneden/` has none), so clients always use the defaults. Attribute holders go over the network by registry id
(attribute sync packets, item components).

**Impact.**
- Adding or renaming a converter in the live server config makes the server's registry contain entries the clients lack.
  Fabric registry sync then disconnects every player on join. The reverse case only leaves orphan entries.
- A key that is not a valid resource path throws `ResourceLocationException` inside `Attributes.<clinit>`. Examples:
  upper case, a space, or `Fire_Power`. The result is an `ExceptionInInitializerError` at bootstrap that never names the
  config file.
- New converter keys have no lang entries, so tooltips show the raw key.
- Setting `enabledAttributes` differently on client and server does not break the registry. It only makes the client log
  "Entity ... does not have attribute ..." on every attribute sync.

**Fix.**
- Treat the registry set as code: hard-code the converter names and keep only the targets configurable. Alternatively,
  ship `attributes_ld.json` in the pack and document that it must match the server.
- Validate keys with `ResourceLocation.isValidPath`, skip invalid ones and log a warning.

### M2. A config parse error silently replaces the owner's config with defaults
**Status: fixed in 1.2.2 (live 2026-12-20).** A parse error is logged and the file is left alone (defaults in memory only); `null` counts as off; write errors are logged.
`config/AttributesLdConfig.java:46-47, 58, 72`

**Problem.**
- Any `JsonParseException` (for example a trailing comma after a hand edit) makes `load()` write the defaults over the
  file. Nothing is logged. `save()` also swallows `IOException`.
- `"x": null` inside `enabledAttributes` unboxes `null` in `isEnabled` and throws an NPE during `Attributes.<clinit>`.

**Impact.** A typo silently re-enables every attribute and restores the default converter targets on the next start. The
edited file is gone, so nobody notices until the balance is wrong.

**Fix.**
- On a parse error, log an error and keep running on the defaults in memory, without saving. If saving is wanted, first
  rename the broken file to `attributes_ld.json.bad`.
- Treat a `null` value as `false`.
- Log the `IOException` in `save()`.

### M3. Overlapping weapon tags compound multiplicatively, and flat bonuses get multiplied by later tags
**Status: fixed in 1.2.2 (live 2026-12-20).** Additive: all matching tags of a hand are summed and the formula runs once (`util/WeaponBonus.java`), so each matching class counts but nothing compounds. The off-hand shield bonus still applies on top of the main hand.
`mixin/PlayerEntityMixin.java:166-206` together with the tag data

**Problem.** `applyHand` runs the full formula `(d*(1+b)+a)*t` once for every tag the item is in, in registration order.
The live Inspector shows how often items are in several tags:

| Item | Tags it is in |
|---|---|
| `paladins:iron_claymore` | `claymore`, `paladin_weapon`, `warrior_weapon` |
| `rogues:iron_double_axe` | `axe`, `berserker_weapon`, `warrior_weapon` |
| Every sword in `#attributes_ld:sword` | `sword`, `warrior_weapon`, `tundra_hunter_weapon` |
| Daggers and sickles | their type tag, `rogue_weapon`, `deadeye_weapon` |

As a result:
- +10% from each of 3 nodes gives +33.1%, not +30%.
- A flat `a` from an earlier tag, such as an origin's +2 claymore damage, is multiplied by every later tag's `b`.
- Reordering `registerAll()` changes the damage.

**Impact.** Weapons that sit in many class tags scale faster than the skill-tree numbers suggest. A negative flat value
(origin -4) is likewise amplified or damped depending on position. This is hard to balance and invisible to players.

**Fix.** If additive stacking is intended:
- Collect `a`, `b` and `t` over all matching tags first.
- Apply `(d*(1+Σb)+Σa)*Πt` once.

If compounding is intended, document it next to the formula and in the codex.

### M4. Better Combat off-hand attacks use the main-hand weapon's type bonus
**Status: fixed in 1.2.2 (live 2026-12-20).** The bonus is also recomputed at the start of every server-side `Player.attack`, so Better Combat's swapped off-hand hit uses the off-hand weapon. Dev self-test passes; not yet checked with real players.
`mixin/PlayerEntityMixin.java:107-108, 166-172`

**Problem.**
- The bonus is one modifier computed from the main-hand item's tags. The off hand only counts for `shield_bonus`.
- Better Combat 2.4.0 `swapHandAttributes` performs an off-hand attack synchronously during packet handling:
  1. Swaps the hand stacks and the item attribute modifiers.
  2. Runs the attack.
  3. Swaps back.
- No tick runs during the swap, so `attributes_ld:final_bonus_damage` stays the one computed for the main-hand weapon.

**Impact.** When dual-wielding mixed weapons (e.g. a sword in the main hand and a dagger in the off hand), off-hand hits
get the sword multiplier and the dagger's type attributes never apply. Hits with two identical weapons are unaffected.

**Fix.**
- Option 1: compute the multiplier on demand instead of caching it on the attribute. For example, hook Better Combat's
  attack, or `Player.attack`, and recompute for the item actually in the main-hand slot at that moment.
- Option 2: accept the behaviour and document it.

### M5. Live source is uncommitted; client and server run different versions
**Status: fixed (2026-12-20), push pending.** 1.2.1 committed as 59c2ea0 and 1.2.2 as e6bc130 on master (local; LeDok said not to push yet). Pack and server both run 1.2.2.
Repository state (`git status`)

**Problem.**
- HEAD (9db986a, `1.0-SNAPSHOT`) lacks all of 1.2.0 and 1.2.1: percent attributes, converters, the six newer class tags,
  `AttributesRegisterMixin` and the tick skip. Those exist only as modified and untracked files.
- The pack ships `Attributes_LD-1.2.0.jar` while the server runs 1.2.1. That is harmless now, because 1.2.1 only changes
  server logic and registers identical entries.

**Impact.** A `git checkout .`, `git stash` or a lost disk loses the only source of the live jar. Bisecting balance
changes is impossible.

**Fix.** Commit the working tree as 1.2.0 and 1.2.1. Keep the pack and server jar versions in step, or note in the
README that the mismatch is intended.

---

## Low

### L1. The displayed attribute values do not match what the mod applies
**Status: fixed in 1.2.4 (display only, LeDok's yes 2026-12-25; not on TEST yet).** The value of a weapon attribute is now the real percent bonus as a fraction, `(1+Σb)·Π(1+t) − 1` (`mixin/AttributeInstanceDisplayMixin.java`, `WeaponBonus.percentPart()`): +5% shows 0.05, −30% shows −0.3, flat bonuses are left out (Kev's tooltip lists them per modifier) and the descriptions say so in en/uk. Not a rebase to 1: saved player data keeps the base value, so old players would have kept base 0. The damage formula reads raw modifiers, so damage is the same as in 1.2.3 (unit tests and dev self-test). Kev's panel shows it as "5%" only with the ids in `percentAttributesBase100` of the pack's `config/attributespanel.json`: pack change for the 7 visible ones (sword, berserker_weapon, forcemaster_weapon, bard_weapon, deadeye_weapon, war_archer_weapon, tundra_hunter_weapon `_damage`), goes with the TEST folder. The other 16 stay in `compact.globalBlacklist` (LeDok: "Keep them hidden"). 1.2.6 (LeDok's yes 2026-12-25): the 23 weapon descriptions were too long for Kev's one-line tooltip (ran off a 1920x1080 screen) and are now one short sentence each, at most 80 characters (checked by `LangFormatTest`).
`mixin/PlayerEntityMixin.java:193-206`, `attribute/*DamageAttribute.java` (min 0, max 10240)

**Problem.**
- The formula reads raw modifiers and ignores the attribute's base value and its clamp.
- Vanilla's value for a weapon attribute with base 0 is `(0+Σadd)*(1+Σbase)*Πtotal`. So a player with only a +5% node
  (`ADD_MULTIPLIED_BASE`) shows `0`. A negative flat shows `0`. Mixed modifiers show a meaningless number. Kev's
  attribute panel and tooltips display that value.
- `/attribute ... base set` on these attributes has no effect.

**Fix.**
- Document that these attributes are modifier containers only.
- Or show the effective percent through a custom tooltip or panel provider.
- Or rebase each attribute to a base of 1 and use `getValue() - 1` as the percent.

### L2. Fragile edge cases in the damage math
**Status: partly fixed in 1.2.3.** A NaN/infinite result is no longer written (bonus skipped, warning logged once). Not changed: the base≈0 case and `max(0, damage)`. They only matter when attack damage is already 0, and an ADD_VALUE modifier there would be re-multiplied by the other multipliers, which is the problem the ratio modifier exists to avoid. The risk is bigger than the effect.
`mixin/PlayerEntityMixin.java:111, 113-126`

**Problem.**
- When `base <= 1e-6` (e.g. negative attack-damage modifiers bring it to 0), the modifier is removed, so flat `a`
  bonuses are lost exactly when they would matter.
- `Math.max(0, damage)` turns a large negative flat into a -100% total multiplier, which means 0 damage.
- A NaN modifier from another mod makes `wanted` NaN. The modifier is then rewritten on every recompute, and
  `sanitizeValue` turns the attack damage into 0.

**Fix.**
- Use `ADD_VALUE` (final minus base) instead of a ratio when base is near 0, or always.
- Guard against `Double.isFinite(wanted)` and log once.

### L3. A redundant override of the player attribute supplier at init
**Status: fixed in 1.2.3.** `EntityAttributeRegistry` deleted; players get the attributes from `PlayerDefaultAttributesMixin` only (dev self-test: the fake player still has them).
`registry/EntityAttributeRegistry.java:9-13`

**Problem.**
- `PlayerDefaultAttributesMixin` already appends every attribute to `Player.createAttributes()`, which `DefaultAttributes`
  uses.
- `EntityAttributeRegistry` calls `Player.createAttributes()` again from `onInitialize` and replaces the PLAYER supplier
  through `FabricDefaultAttributeRegistry`.

**Impact.**
- The result is last-writer-wins against any other mod that registers PLAYER the same way.
- The call also runs every other mod's `createAttributes` mixin at this mod's init time. A mod whose attribute holder is
  not registered yet would add a null holder.
- It is harmless today, but the result depends on load order.

**Fix.** Delete `EntityAttributeRegistry` and rely on the mixin.

### L4. The recompute runs at the head of the tick, before the equipment modifiers update
**Status: fixed in 1.2.3.** The tick hook runs at RETURN of `Player.tick`, after the equipment modifiers update; dev self-test checks a flat bonus right on the swap tick.
`mixin/PlayerEntityMixin.java:70-93`

**Problem.** After a weapon swap, the hook sees the new item at `Player.tick` HEAD. The item's own attack-damage
modifiers are applied later in the same tick (`LivingEntity.tick` calls `detectEquipmentUpdates`). The version change
forces a recompute on the next tick.

**Impact.** For one tick the ratio is based on the old weapon's base damage. This matters only when a flat `a` is
non-zero. The effect on damage is negligible.

**Fix.** Inject at `TAIL`. Optionally, also hook `onEquipItem` or the end of `collectEquipmentChanges`.

### L5. Packaging and maintainability
**Status: fixed in 1.2.3.** `dev/` is excluded from the release jar and loaded by name only with `-Dattributes_ld.skipTest`; `DevFlags.noSkip` is read only when that flag is on. `fabric-api` declared in `depends`. Missing icon line removed. The 16 duplicate attribute classes merged into `WeaponDamageAttribute` (same keys and ranges). Converter modifier ids and target holders cached in `AttributeRegistry`. Not changed: the `getModifiers()` copy (vanilla API; cost minor since the 1.2.1 skip).
- **Dev test in production jar:** `dev/SkipSelfTest.java` and `util/DevFlags.java` ship in the jar. The self-test is
  gated only by a system property and calls `server.halt`. `DevFlags.noSkip` is a public mutable static that is read on
  every player tick. Move both to a dev source set or strip them from the jar.
- **Missing Fabric API dependency:** `fabric.mod.json` uses Fabric API (`FabricDefaultAttributeRegistry`,
  `ServerLifecycleEvents`, `FakePlayer`) but does not declare `fabric-api` in `depends`. Without Fabric API the game
  crashes with `NoClassDefFoundError` instead of a clear dependency error.
- **Missing icon:** `fabric.mod.json` points to `assets/attributes_ld/icon.png`, which does not exist.
- **Duplicate classes:** 16 `*DamageAttribute` classes are identical to the generic `WeaponDamageAttribute`.
- **Unneeded allocations:** each recompute creates a new `ResourceLocation` and does a registry lookup per converter
  (`PlayerEntityMixin.java:141,146`), and `getModifiers()` copies a set. The cost is now minor because of the skip.
  These could be cached once in `AttributeRegistry`.
