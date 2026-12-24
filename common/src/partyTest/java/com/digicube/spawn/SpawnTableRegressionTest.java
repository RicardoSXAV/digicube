package com.digicube.spawn;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpecies;
import com.digicube.digimon.DigimonSpeciesBootstrap;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digimon.DigimonStage;
import com.digicube.digimon.Progression;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.util.List;
import java.util.function.Predicate;

/** Validates the bundled spawn tables, their regions and level bands, the loader's rejections, the filters, the weighted pick and the settings codec. */
public final class SpawnTableRegressionTest {
    private SpawnTableRegressionTest() {}

    private static final Predicate<Identifier> KNOWN_SPECIES = id -> DigimonSpeciesRegistry.get(id).isPresent();

    /** @param args unused */
    public static void main(String[] args) {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            DigimonSpeciesBootstrap.registerBuiltIn();
            checkBundledTables();
            checkRegions();
            checkValidation();
            checkFilters();
            checkWeightedPick();
            checkSettings();
            Constants.LOG.info("Spawn table regression checks passed: bundled tables, regions and bands, validation, filters, weighted pick and settings.");
        } finally {
            Util.shutdownExecutors();
        }
    }

    private static void checkBundledTables() {
        List<SpawnTable> tables = BundledSpawnTableLoader.load(KNOWN_SPECIES);
        check(tables.size() == 1 && tables.getFirst().dimension().equals(Level.OVERWORLD), "one bundled table, for the overworld");
        SpawnTable overworld = tables.getFirst();
        check(overworld.entries().stream().allMatch(entry -> KNOWN_SPECIES.test(entry.species())), "every entry names a known species");
        for (DigimonSpecies species : DigimonSpeciesRegistry.all()) {
            long count = overworld.entries().stream().filter(entry -> entry.species().equals(species.id())).count();
            check(count == 1, species.id() + " must have exactly one wild entry");
        }
        for (SpawnEntry entry : overworld.entries()) {
            DigimonStage stage = DigimonSpeciesRegistry.getOrThrow(entry.species()).stage();
            int[] calm = switch (stage) {
                case BABY_II -> new int[] {24, 1, 6, 3};
                case CHILD -> new int[] {16, 3, 11, 2};
                default -> new int[] {4, 12, 22, 1};
            };
            check(entry.weight() == calm[0] && entry.minLevel() == calm[1] && entry.maxLevel() == calm[2] && entry.maxPack() == calm[3],
                    entry.species() + " has its stage's weight, calm levels and pack");
            check(entry.biomes().isEmpty() && !entry.regions().isEmpty(), entry.species() + " lives in named regions");
        }
        check(overworld.entries().getFirst().species().equals(Constants.id("koromon")), "Koromon leads the table as the common early spawn");
        SpawnEntry gesomon = entry(overworld, "gesomon");
        check(gesomon.placement() == SpawnPlacement.WATER && gesomon.time() == SpawnTime.NIGHT, "Gesomon rises from warm seas at night");
        SpawnEntry biyomon = entry(overworld, "piyomon");
        SpawnEntry birdramon = entry(overworld, "birdramon");
        check(biyomon.regions().equals(List.of("meadows", "forests", "savannas"))
                && birdramon.regions().equals(List.of("savannas", "badlands")), "Biyomon and Birdramon share the savannas");
        for (SpawnEntry bird : List.of(biyomon, birdramon)) {
            check(bird.placement() == SpawnPlacement.LAND && bird.time() == SpawnTime.DAY && bird.minPack() == 1,
                    bird.species() + " appears on land during the day");
        }

        // The bands: calm, wild and dangerous land, each a step up for Baby II and Rookies; Champions stay 12-22.
        check(overworld.levelBonus(SpawnDanger.CALM, DigimonStage.CHILD) == 0 && overworld.levelBonus(SpawnDanger.WILD, DigimonStage.BABY_II) == 2
                && overworld.levelBonus(SpawnDanger.WILD, DigimonStage.CHILD) == 4 && overworld.levelBonus(SpawnDanger.DANGEROUS, DigimonStage.BABY_II) == 4
                && overworld.levelBonus(SpawnDanger.DANGEROUS, DigimonStage.CHILD) == 8 && overworld.levelBonus(SpawnDanger.DANGEROUS, DigimonStage.ADULT) == 0
                && overworld.levelBonus(SpawnDanger.DANGEROUS, DigimonStage.ARMOR) == 0, "bands: Baby II +2/+4, Rookies +4/+8, Champions none");
        for (SpawnEntry entry : overworld.entries()) {
            DigimonStage stage = DigimonSpeciesRegistry.getOrThrow(entry.species()).stage();
            for (String id : entry.regions()) {
                int top = entry.maxLevel() + overworld.levelBonus(overworld.region(id).danger(), stage);
                check(stage != DigimonStage.CHILD || top < Progression.CHAMPION_LEVEL, entry.species() + " in " + id + " stays below the Champion level");
                check(stage != DigimonStage.BABY_II || top <= Progression.GROWTH_LEVEL, entry.species() + " in " + id + " stays a Baby II's level");
            }
        }
        check(overworld.danger(Identifier.parse("minecraft:plains")) == SpawnDanger.CALM
                && overworld.danger(Identifier.parse("minecraft:dark_forest")) == SpawnDanger.WILD
                && overworld.danger(Identifier.parse("minecraft:eroded_badlands")) == SpawnDanger.DANGEROUS
                && overworld.danger(Identifier.parse("minecraft:deep_dark")) == SpawnDanger.CALM, "a biome's danger is its region's, else calm");
        check(overworld.region(Identifier.parse("minecraft:snowy_slopes")).id().equals("mountains"), "the mountains hold the snowy slopes");

        // Every family has young Digimon in calm land, and Rookies where the land is dangerous.
        for (String[] family : new String[][] {{"koromon", "agumon", "betamon"}, {"tsunomon", "gabumon", "elecmon"},
                {"pukamon", "gomamon", "ganimon"}, {"mochimon", "tentomon", "gotsumon"}, {"pyocomon", "muchomon", "piyomon"}}) {
            check(entry(overworld, family[0]).regions().stream().anyMatch(id -> overworld.region(id).danger() == SpawnDanger.CALM),
                    family[0] + " lives in calm land");
            check(java.util.Arrays.stream(family).skip(1).anyMatch(rookie -> entry(overworld, rookie).regions().stream()
                    .anyMatch(id -> overworld.region(id).danger() == SpawnDanger.DANGEROUS)), family[0] + "'s family has Rookies in dangerous land");
        }
        check(entry(overworld, "agumon").regions().contains("badlands") && entry(overworld, "gabumon").regions().contains("mountains"),
                "Agumon roams the badlands and Gabumon the mountains");
        SpawnTables.registerBuiltIn();
        check(SpawnTables.size() == 1 && SpawnTables.get(Level.OVERWORLD).isPresent() && SpawnTables.get(Level.NETHER).isEmpty(),
                "the registry serves the overworld only");
    }

    private static SpawnEntry entry(SpawnTable table, String species) {
        return table.entries().stream().filter(entry -> entry.species().equals(Constants.id(species))).findFirst().orElseThrow();
    }

    private static void checkRegions() {
        JsonObject table = GsonHelper.parse("""
                {"dimension":"minecraft:overworld","bands":{"dangerous":{"child":10}},
                 "regions":[{"id":"fields","danger":"calm","biomes":["plains","sunflower_plains"]},
                            {"id":"rough","danger":"dangerous","biomes":["minecraft:badlands"]}],
                 "entries":[{"species":"agumon","weight":10,"level":[4,9],"regions":["rough"],"biomes":["minecraft:desert"]},
                            {"species":"koromon","weight":10,"level":[1,4],"regions":["fields"]}]}
                """);
        SpawnTable parsed = BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES);
        SpawnEntry agumon = parsed.entries().getFirst();
        check(agumon.matches(SpawnPlacement.LAND, true, false, id -> false, tag -> false, "rough"), "a region on the entry's list matches");
        check(!agumon.matches(SpawnPlacement.LAND, true, false, id -> false, tag -> false, "fields"), "another region does not");
        check(agumon.matches(SpawnPlacement.LAND, true, false, id -> id.equals(Identifier.parse("minecraft:desert")), tag -> false, null),
                "an entry's biomes still match outside its regions");
        check(parsed.candidates(SpawnPlacement.LAND, true, false, id -> false, tag -> false, "fields").equals(List.of(parsed.entries().get(1))),
                "candidates filter by the spot's region");
        check(parsed.levelBonus(SpawnDanger.DANGEROUS, DigimonStage.CHILD) == 10 && parsed.levelBonus(SpawnDanger.DANGEROUS, DigimonStage.BABY_II) == 0
                && parsed.levelBonus(SpawnDanger.WILD, DigimonStage.CHILD) == 0, "missing bands add nothing");
        check(parsed.danger(Identifier.parse("minecraft:sunflower_plains")) == SpawnDanger.CALM
                && parsed.danger(Identifier.parse("minecraft:badlands")) == SpawnDanger.DANGEROUS, "bare region biomes are vanilla ids");

        JsonObject entry = table.getAsJsonArray("entries").get(1).getAsJsonObject();
        JsonArray unknown = new JsonArray();
        unknown.add("nowhere");
        entry.add("regions", unknown);
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "an unknown region rejected");
        JsonArray fields = new JsonArray();
        fields.add("fields");
        entry.add("regions", fields);
        JsonObject rough = table.getAsJsonArray("regions").get(1).getAsJsonObject();
        JsonArray twice = new JsonArray();
        twice.add("plains");
        rough.add("biomes", twice);
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "a biome in two regions rejected");
        JsonArray tagged = new JsonArray();
        tagged.add("#minecraft:is_badlands");
        rough.add("biomes", tagged);
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "a tag in a region rejected");
        JsonArray badlands = new JsonArray();
        badlands.add("badlands");
        rough.add("biomes", badlands);
        rough.addProperty("danger", "deadly");
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "an unknown danger rejected");
        rough.addProperty("danger", "dangerous");
        rough.addProperty("id", "Rough Land");
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "a malformed region id rejected");
        rough.addProperty("id", "fields");
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "a region id twice rejected");
        rough.addProperty("id", "rough");
        table.getAsJsonObject("bands").getAsJsonObject("dangerous").addProperty("child", -2);
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "a band that lowers levels rejected");
        table.getAsJsonObject("bands").getAsJsonObject("dangerous").remove("child");
        table.getAsJsonObject("bands").getAsJsonObject("dangerous").addProperty("toddler", 2);
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "an unknown stage in a band rejected");
    }

    private static void checkValidation() {
        JsonObject table = GsonHelper.parse("""
                {"dimension":"minecraft:overworld","entries":[{"species":"koromon","weight":30,"level":[1,4],"pack":[1,3],
                 "biomes":["minecraft:plains","#minecraft:is_forest"],"placement":"land","time":"any"}]}
                """);
        JsonObject entry = table.getAsJsonArray("entries").get(0).getAsJsonObject();
        SpawnTable parsed = BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES);
        check(parsed.entries().size() == 1 && parsed.entries().getFirst().species().equals(Constants.id("koromon")), "a valid table parses");

        entry.addProperty("species", "digicube:unknownmon");
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "unknown species rejected");
        entry.addProperty("species", "koromon");
        for (int weight : new int[] {0, -1}) {
            entry.addProperty("weight", weight);
            rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "weight " + weight + " rejected");
        }
        entry.remove("weight");
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "missing weight rejected");
        entry.addProperty("weight", 30);
        for (int[] level : new int[][] {{0, 4}, {5, 3}, {1, 51}}) {
            entry.add("level", array(level));
            rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "level range " + level[0] + ".." + level[1] + " rejected");
        }
        entry.add("level", array(new int[] {1}));
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "one-element level range rejected");
        entry.addProperty("level", 5);
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "scalar level rejected");
        entry.add("level", array(new int[] {1, 4}));
        for (int[] pack : new int[][] {{0, 1}, {3, 2}, {1, 9}}) {
            entry.add("pack", array(pack));
            rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "pack range " + pack[0] + ".." + pack[1] + " rejected");
        }
        entry.remove("pack");
        check(BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES).entries().getFirst().maxPack() == 1, "pack defaults to a single Digimon");
        entry.addProperty("placement", "sky");
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "unknown placement rejected");
        entry.remove("placement");
        entry.addProperty("time", "dusk");
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "unknown time rejected");
        entry.remove("time");
        SpawnEntry defaults = BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES).entries().getFirst();
        check(defaults.placement() == SpawnPlacement.LAND && defaults.time() == SpawnTime.ANY, "placement and time default to land and any");
        JsonArray biomes = new JsonArray();
        biomes.add("not a valid id!");
        entry.add("biomes", biomes);
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "malformed biome id rejected");
        biomes.remove(0);
        biomes.add("#Bad Tag");
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "malformed biome tag rejected");
        entry.remove("biomes");
        check(BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES).entries().getFirst().biomes().isEmpty(), "biomes default to any");
        table.addProperty("dimension", "Not A Dimension");
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "malformed dimension rejected");
        table.addProperty("dimension", "minecraft:overworld");
        table.add("entries", new JsonArray());
        rejects(() -> BundledSpawnTableLoader.parse("test", table, KNOWN_SPECIES), "empty table rejected");
    }

    private static void checkFilters() {
        Identifier koromon = Constants.id("koromon");
        Predicate<Identifier> plains = id -> id.equals(Identifier.parse("minecraft:plains"));
        Predicate<TagKey<Biome>> forest = tag -> tag.equals(BiomeTags.IS_FOREST);
        SpawnEntry meadow = new SpawnEntry(koromon, 10, 1, 4, 1, 1,
                List.of(BiomeFilter.parse("minecraft:plains"), BiomeFilter.parse("#minecraft:is_forest")),
                SpawnPlacement.LAND, SpawnTime.ANY);
        check(meadow.matches(SpawnPlacement.LAND, true, false, plains, tag -> false), "a biome id matches");
        check(meadow.matches(SpawnPlacement.LAND, false, true, id -> false, forest), "a biome tag matches");
        check(!meadow.matches(SpawnPlacement.LAND, true, false, id -> false, tag -> false), "another biome does not");
        check(!meadow.matches(SpawnPlacement.WATER, true, false, plains, forest), "placement must agree");
        SpawnEntry anywhere = new SpawnEntry(koromon, 10, 1, 4, 1, 1, List.of(), SpawnPlacement.WATER, SpawnTime.ANY);
        check(anywhere.matches(SpawnPlacement.WATER, false, false, id -> false, tag -> false), "no biome list means every biome");
        SpawnEntry night = new SpawnEntry(koromon, 10, 1, 4, 1, 1, List.of(), SpawnPlacement.LAND, SpawnTime.NIGHT);
        check(night.matches(SpawnPlacement.LAND, false, true, id -> false, tag -> false)
                && !night.matches(SpawnPlacement.LAND, true, false, id -> false, tag -> false)
                && !night.matches(SpawnPlacement.LAND, false, false, id -> false, tag -> false), "night entries wait for the dark, not dusk");
        SpawnEntry day = new SpawnEntry(koromon, 10, 1, 4, 1, 1, List.of(), SpawnPlacement.LAND, SpawnTime.DAY);
        check(day.matches(SpawnPlacement.LAND, true, false, id -> false, tag -> false)
                && !day.matches(SpawnPlacement.LAND, false, true, id -> false, tag -> false), "day entries need daylight");
        SpawnTable table = new SpawnTable(Level.OVERWORLD, List.of(meadow, anywhere, night, day));
        check(table.candidates(SpawnPlacement.LAND, true, false, plains, forest).equals(List.of(meadow, day)), "candidates keep table order");
        check(table.candidates(SpawnPlacement.WATER, false, true, id -> false, tag -> false).equals(List.of(anywhere)), "water at night");
        rejects(() -> new SpawnEntry(koromon, 0, 1, 4, 1, 1, List.of(), SpawnPlacement.LAND, SpawnTime.ANY), "entries validate themselves");
        rejects(() -> new SpawnTable(Level.OVERWORLD, List.of()), "tables validate themselves");
        rejects(() -> BiomeFilter.parse("#"), "an empty tag reference is rejected");
        check(BiomeFilter.parse("plains").reference().equals("minecraft:plains"), "bare biome names are vanilla biomes");
    }

    private static void checkWeightedPick() {
        Identifier koromon = Constants.id("koromon");
        SpawnEntry common = new SpawnEntry(koromon, 30, 1, 4, 1, 1, List.of(), SpawnPlacement.LAND, SpawnTime.ANY);
        SpawnEntry rare = new SpawnEntry(Constants.id("agumon"), 10, 4, 9, 1, 1, List.of(), SpawnPlacement.LAND, SpawnTime.ANY);
        SpawnEntry excluded = new SpawnEntry(Constants.id("greymon"), 1000, 14, 20, 1, 1, List.of(), SpawnPlacement.WATER, SpawnTime.ANY);
        SpawnTable table = new SpawnTable(Level.OVERWORLD, List.of(common, rare, excluded));
        List<SpawnEntry> candidates = table.candidates(SpawnPlacement.LAND, true, false, id -> false, tag -> false);
        RandomSource random = RandomSource.create(42L);
        int picks = 20000;
        int commons = 0;
        for (int index = 0; index < picks; index++) {
            SpawnEntry picked = SpawnTable.pick(random, candidates);
            check(picked == common || picked == rare, "a filtered-out entry is never picked");
            if (picked == common) commons++;
        }
        double fraction = commons / (double) picks;
        check(fraction > 0.72 && fraction < 0.78, "weights 30:10 pick the common entry about three times in four, got " + fraction);
        // A crowd: three Koromon already near divide its weight by four, 30 -> 7 against 10.
        java.util.Map<Identifier, Integer> crowd = java.util.Map.of(common.species(), 3);
        check(SpawnTable.crowdedWeight(common, crowd) == 7 && SpawnTable.crowdedWeight(rare, crowd) == 10, "each one near divides its species' weight");
        check(SpawnTable.crowdedWeight(rare, java.util.Map.of(rare.species(), 50)) == 1, "a crowded species keeps a weight of one");
        int crowdedCommons = 0;
        for (int index = 0; index < picks; index++) if (SpawnTable.pick(random, candidates, crowd) == common) crowdedCommons++;
        double crowded = crowdedCommons / (double) picks;
        check(crowded > 0.38 && crowded < 0.45, "with three Koromon near, Koromon falls from three in four to 7 in 17, got " + crowded);
        check(SpawnTable.pick(random, List.of()) == null, "nothing to pick from gives null");
        check(SpawnTable.pick(random, List.of(rare)) == rare, "a single candidate always wins");
        for (int index = 0; index < 200; index++) {
            int level = rare.rollLevel(random);
            int pack = common.rollPack(random);
            check(level >= 4 && level <= 9 && pack == 1, "rolls stay inside the entry's ranges");
        }
    }

    private static void checkSettings() {
        WildSpawnSettings settings = new WildSpawnSettings();
        check(settings.enabled() && settings.intervalTicks() == 200 && settings.maxPerPlayer() == 8 && settings.maxPerLevel() == 48
                && settings.minDistance() == 24 && settings.maxDistance() == 48 && settings.levelBonusPer500Blocks() == 0
                && !settings.debug(), "defaults match the design");
        check(!settings.isDirty(), "a fresh settings object is clean");
        check(settings.roomFor(7, 47) && !settings.roomFor(8, 0) && !settings.roomFor(0, 48), "the cap counts around a player and in the whole dimension");
        WildSpawnSettings fromEmpty = WildSpawnSettings.CODEC.parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        check(fromEmpty.intervalTicks() == 200 && fromEmpty.maxDistance() == 48 && fromEmpty.enabled(), "missing fields fill in the defaults");

        settings.setEnabled(false);
        check(settings.setIntervalTicks(5) == 20 && settings.intervalTicks() == 20, "intervals never drop below one second");
        settings.setCaps(2, -3);
        check(settings.maxPerPlayer() == 2 && settings.maxPerLevel() == 0, "caps clamp at zero");
        settings.setDistance(60, 40);
        check(settings.minDistance() == 60 && settings.maxDistance() == 60, "an inverted ring collapses onto its minimum");
        settings.setDistance(0, 500);
        check(settings.minDistance() == 1 && settings.maxDistance() == WildSpawnSettings.MAX_DISTANCE, "distances stay within 1..128");
        settings.setLevelBonusPer500Blocks(2);
        settings.setDebug(true);
        check(settings.isDirty(), "changes mark the data for saving");

        var encoded = WildSpawnSettings.CODEC.encodeStart(NbtOps.INSTANCE, settings).getOrThrow();
        WildSpawnSettings decoded = WildSpawnSettings.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow();
        check(!decoded.enabled() && decoded.intervalTicks() == 20 && decoded.maxPerPlayer() == 2 && decoded.maxPerLevel() == 0
                && decoded.minDistance() == 1 && decoded.maxDistance() == WildSpawnSettings.MAX_DISTANCE
                && decoded.levelBonusPer500Blocks() == 2 && decoded.debug(), "settings round-trip through the codec");

        SpawnAttempt attempt = new SpawnAttempt(1200, SpawnAttempt.Result.CAP, "24 / 24");
        settings.record(Level.OVERWORLD, attempt);
        check(settings.lastAttempt(Level.OVERWORLD).orElseThrow() == attempt && settings.lastAttempt(Level.NETHER).isEmpty(),
                "the last attempt is remembered per dimension");
        check(!attempt.succeeded() && SpawnAttempt.of(0, SpawnAttempt.Result.SPAWNED).succeeded()
                && attempt.result().translationKey().equals("commands.digicube.wild.result.cap"), "attempt outcomes translate");
    }

    private static JsonArray array(int[] values) {
        JsonArray array = new JsonArray();
        for (int value : values) array.add(value);
        return array;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void rejects(Runnable operation, String message) {
        try {
            operation.run();
        } catch (IllegalArgumentException | JsonParseException expected) {
            return;
        }
        throw new AssertionError(message);
    }
}
