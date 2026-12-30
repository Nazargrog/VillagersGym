package ua.villagerbattles;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.gitlab.srcmc.rctapi.api.RCTApi;
import com.gitlab.srcmc.rctapi.api.battle.BattleFormat;
import com.gitlab.srcmc.rctapi.api.battle.BattleRules;
import com.gitlab.srcmc.rctapi.api.models.TrainerModel;
import com.gitlab.srcmc.rctapi.api.trainer.Trainer;
import com.gitlab.srcmc.rctapi.api.trainer.TrainerNPC;
import com.gitlab.srcmc.rctapi.api.trainer.TrainerPlayer;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import kotlin.Unit;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.TraderLlama;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class VillagerBattles implements ModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("villagerbattles");
    private static final String TRAINER_TAG = "vbm.tr3=";   // який тренер RCT дістався селянину
    private static final String PET_TAG = "vbm.pet";
    private static final String FROZEN_TAG = "vb.frozen";
    private static final String IS_TRAINER_TAG = "vbm.trainer";
    private static final String CIVILIAN_TAG = "vbm.civilian";

    private static final String REST_TAG = "vbm.rest=";     // до якого ігрового часу переможений селянин чи крамар відпочиває

    // ---- налаштування: можна міняти ці числа ----
    private static final double TRAINER_CHANCE = 0.30;   // шанс, що дорослий селянин стане тренером
    private static final int MAX_TRAINERS_NEARBY = 4;    // не більше тренерів у радіусі 48 блоків
    private static final int PET_VISIBLE_MIN = 30, PET_VISIBLE_MAX = 90;   // секунди поруч
    private static final int PET_HIDDEN_MIN = 60, PET_HIDDEN_MAX = 180;    // секунди без покемона
    private static final long REST_TICKS = 24000;        // відпочинок після поразки: 1 доба Minecraft (20 хв)
    private static final int MAX_PET_HEIGHT = 15;        // найбільший зріст супутника, у дециметрах (15 = 1,5 м)
    private static final int BASE_MAX_LEVEL = 20;       // стеля рівнів без професії
    private static final int[] PROFESSION_BONUS = {5, 10, 15, 20, 25};   // +5 за кожен рівень професії 1-4 (майстер нижче)
    private static final int MASTER_MIN_LEVEL = 40, MASTER_MAX_LEVEL = 45;   // команда майстра
    private static final int SPECIAL_EVOLUTION_LEVEL = 35;   // з цього рівня еволюції за каменем, обміном чи дружбою
    private static final int TRADER_MIN_LEVEL = 30, TRADER_MAX_LEVEL = 50;   // команда крамаря
    // нагороди: рівні 1-10, 11-20, 21-30, 31-40, майстер: {найменше, найбільше}
    private static final int[][] BREAD_REWARD   = {{1, 2}, {2, 3}, {3, 4}, {4, 5}, {8, 10}};
    private static final int[][] EMERALD_REWARD = {{0, 1}, {1, 2}, {1, 3}, {2, 4}, {6, 9}};
    private static final int[][] BALL_REWARD    = {{0, 0}, {1, 2}, {1, 3}, {2, 4}, {3, 4}};   // покеболи з 11 рівня
    private static final double HIGH_BALL_CHANCE = 0.70;   // шанс покеболів у майстра
    // тільки для майстра
    private static final int[][] IRON_REWARD    = {{4, 7}};
    private static final double[] DIAMOND_CHANCE = {0.30};   // шанс на алмази
    private static final int[][] DIAMOND_REWARD = {{1, 1}};
    private static final String[][] RARE_BALLS  = {
            {"great_ball", "quick_ball", "dusk_ball", "net_ball"}};
    private static final double BALL_CHANCE = 0.40;   // шанс, що випадуть покеболи
    private static final RCTApi RCT = RCTApi.initInstance("villagerbattles");
    private static final Gson GSON = RCT.gsonBuilder().create();

    private record Template(JsonObject json, String companion, int level, boolean hasCamerupt, List<Set<String>> types) {}
    private record Fight(Mob mob, UUID battleId, String trainerId, ServerPlayer player, Vec3 spot, long started,
                         Set<Pokemon> team, Set<Pokemon> down,
                         Set<UUID> placed) {}   // placed: покемони селянина, вже поставлені перед ним   // для боїв CobbleAction
    private record Grudge(UUID player, long until) {}   // на кого злиться супутник селянина
    private record LabSpot(ServerLevel level, BlockPos pos) {}
    private static final String[] ILLAGER_PETS = {"poochyena", "houndour", "zubat", "murkrow", "sneasel"};
    private final Map<UUID, Grudge> grudges = new HashMap<>();
    private final List<LabSpot> labs = new ArrayList<>();
    private static final String LEADER_TAG = "vbm.leader";
    private static final int BADGE_COUNT = 5;

    /** Селище одного біому: значок, колір ніка й команда лідера (покемон, потім атаки). */
    private record Village(String badge, ChatFormatting color, String[][] team) {}
    private static final int[] LEADER_LEVELS = {39, 41, 43, 45};
    private static final Map<VillagerType, Village> VILLAGES = Map.of(
            VillagerType.PLAINS, new Village("badge_plains", ChatFormatting.GREEN, new String[][]{
                    {"roserade", "gigadrain", "sludgebomb", "shadowball", "sleeppowder"},
                    {"leafeon", "leafblade", "xscissor", "quickattack", "swordsdance"},
                    {"snorlax", "bodyslam", "crunch", "earthquake", "rest"},
                    {"venusaur", "petalblizzard", "sludgebomb", "earthquake", "synthesis"}}),
            VillagerType.DESERT, new Village("badge_desert", ChatFormatting.YELLOW, new String[][]{
                    {"krookodile", "earthquake", "crunch", "outrage", "stoneedge"},
                    {"flygon", "earthpower", "dragonpulse", "uturn", "fireblast"},
                    {"hippowdon", "earthquake", "stoneedge", "crunch", "slackoff"},
                    {"garchomp", "earthquake", "dragonclaw", "firefang", "swordsdance"}}),
            VillagerType.SAVANNA, new Village("badge_savanna", ChatFormatting.RED, new String[][]{
                    {"talonflame", "bravebird", "flareblitz", "uturn", "roost"},
                    {"pyroar", "flamethrower", "hypervoice", "darkpulse", "willowisp"},
                    {"arcanine", "flareblitz", "extremespeed", "wildcharge", "crunch"},
                    {"charizard", "flamethrower", "airslash", "dragonpulse", "roost"}}),
            VillagerType.SNOW, new Village("badge_snow", ChatFormatting.AQUA, new String[][]{
                    {"glaceon", "icebeam", "shadowball", "watergun", "calmmind"},
                    {"weavile", "iciclecrash", "nightslash", "iceshard", "swordsdance"},
                    {"mamoswine", "earthquake", "iciclecrash", "iceshard", "stoneedge"},
                    {"lapras", "surf", "icebeam", "thunderbolt", "bodyslam"}}),
            VillagerType.TAIGA, new Village("badge_taiga", ChatFormatting.DARK_PURPLE, new String[][]{
                    {"crobat", "crosspoison", "airslash", "uturn", "confuseray"},
                    {"umbreon", "foulplay", "moonlight", "toxic", "quickattack"},
                    {"absol", "nightslash", "psychocut", "suckerpunch", "swordsdance"},
                    {"gengar", "shadowball", "sludgebomb", "thunderbolt", "willowisp"}}));

    // куди веде карта лідера: сніг -> тайга -> рівнини -> саванна -> пустеля -> сніг
    private record NextVillage(ResourceKey<Structure> structure, String name) {}
    private static final Map<VillagerType, NextVillage> NEXT_VILLAGE = Map.of(
            VillagerType.SNOW, new NextVillage(BuiltinStructures.VILLAGE_TAIGA, "селище в тайзі"),
            VillagerType.TAIGA, new NextVillage(BuiltinStructures.VILLAGE_PLAINS, "селище на рівнинах"),
            VillagerType.PLAINS, new NextVillage(BuiltinStructures.VILLAGE_SAVANNA, "селище в савані"),
            VillagerType.SAVANNA, new NextVillage(BuiltinStructures.VILLAGE_DESERT, "селище в пустелі"),
            VillagerType.DESERT, new NextVillage(BuiltinStructures.VILLAGE_SNOWY, "засніжене селище"));

    // команда крамаря-чемпіона; камерупт виходить останнім
    private static final String[][] CHAMPION_TEAM = {
            {"togekiss", "airslash", "dazzlinggleam", "aurasphere", "roost"},
            {"gyarados", "waterfall", "crunch", "icefang", "dragondance"},
            {"tyranitar", "stoneedge", "crunch", "earthquake", "firepunch"},
            {"metagross", "meteormash", "zenheadbutt", "earthquake", "bulletpunch"},
            {"dragonite", "outrage", "extremespeed", "firepunch", "dragondance"},
            {"camerupt", "eruption", "earthpower", "flashcannon", "rockslide"}};
    private static final int[] CHAMPION_LEVELS = {50, 51, 52, 53, 54, 55};

    private final Map<String, Item> badges = new HashMap<>();
    private final List<BlockPos> leaderSpots = new ArrayList<>();
    private record PetCycle(boolean visible, long until) {}
    private record Species(Set<String> types, int height, JsonArray evolutions) {}
    private record Built(String key, JsonObject json, String companion, int level) {}

    private final Map<String, Template> templates = new TreeMap<>();
    private final Map<UUID, Fight> fights = new HashMap<>();
    private final Map<UUID, Entity> pets = new HashMap<>();   // власник -> супутник
    private final Map<UUID, PetCycle> cycles = new HashMap<>();
    private final Map<UUID, Built> teams = new HashMap<>();   // готова команда кожного тренера
    private Map<String, Species> speciesData = new HashMap<>();
    private final Random random = new Random();
    private int ticks;

    @Override
    public void onInitialize() {
        for (Village village : VILLAGES.values()) {
            badges.put(village.badge(), Registry.register(BuiltInRegistries.ITEM,
                    ResourceLocation.fromNamespaceAndPath("villagerbattles", village.badge()),
                    new Item(new Item.Properties().stacksTo(1).fireResistant())));
        }
        ServerLifecycleEvents.SERVER_STARTED.register(this::loadLeaderSpots);

        // вимикаємо прогрес RCT: до завантаження конфігу і ще раз після (на випадок, якщо файл щойно створився)
        ServerLifecycleEvents.SERVER_STARTING.register(VillagerBattles::disableRctProgress);
        ServerLifecycleEvents.SERVER_STARTED.register(VillagerBattles::disableRctProgress);
        // гравцям, які вже мають прогрес, вмикаємо вільний режим
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() ->
                server.getCommands().performPrefixedCommand(
                        server.createCommandSourceStack().withSuppressedOutput(),
                        "rctmod player set series freeroam " + handler.player.getScoreboardName())));

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            fights.clear();
            pets.clear();
            grudges.clear();
            cycles.clear();
            teams.clear();
            RCT.getTrainerRegistry().init(server);
            loadTemplates(server);
        });

        // гравець переміг: селянин або крамар іде відпочивати
        CobblemonEvents.BATTLE_VICTORY.subscribe(Priority.NORMAL, event -> {
            for (var actor : event.getWinners()) {
                for (UUID winner : actor.getPlayerUUIDs()) {
                    for (Fight fight : fights.values()) {
                        if (fight.player().getUUID().equals(winner)) win(fight);
                    }
                }
            }
            return Unit.INSTANCE;
        });

        // CobbleAction не оголошує переможця, тому запам'ятовуємо, хто з команди селянина вибув
        CobblemonEvents.POKEMON_FAINTED.subscribe(Priority.NORMAL, event -> {
            for (Fight fight : fights.values()) {
                if (fight.team().contains(event.getPokemon())) fight.down().add(event.getPokemon());
            }
            return Unit.INSTANCE;
        });

        // гравець ударив селянина чи крамаря: його супутник заступається (30 секунд)
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (source.getEntity() instanceof ServerPlayer attacker && entity.getTags().contains(IS_TRAINER_TAG)
                    && !fights.containsKey(entity.getUUID())) {
                grudges.put(entity.getUUID(), new Grudge(attacker.getUUID(), ticks + 600));
            }
            return true;
        });

        // шукаємо мітки лабораторії (бочка з назвою vbm.lab під капсулою)
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                if (chunk.getBlockState(pos).is(Blocks.BARREL)) labs.add(new LabSpot(level, pos.immutable()));
            }
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(player instanceof ServerPlayer serverPlayer) || hand != InteractionHand.MAIN_HAND
                    || !player.isShiftKeyDown() || !(entity instanceof Mob mob)
                    || !mob.getTags().contains(IS_TRAINER_TAG)) {
                return InteractionResult.PASS;
            }
            start(serverPlayer, mob);
            return InteractionResult.SUCCESS; // щоб не відкрилася торгівля
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            fights.values().removeIf(fight -> {
                boolean arena = inArena(fight.player());
                if (arena) collectTeam(fight);
                boolean wasArena = !fight.team().isEmpty();   // цей бій іде в CobbleAction
                boolean known = fight.battleId() != null && RCT.getBattleManager().getState(fight.battleId()) != null;
                // перші 5 секунд вважаємо, що бій триває, поки він запускається
                boolean starting = !wasArena && ticks - fight.started() < 100;
                boolean active = arena || starting || (!wasArena && (known || inBattle(fight.player())));
                boolean abandoned = !arena && (fight.player().hasDisconnected()
                        || fight.player().level() != fight.mob().level()
                        || fight.player().distanceToSqr(fight.mob()) > 64 * 64);
                if (active && !abandoned && fight.mob().isAlive()) {
                    hold(fight);
                    return false;
                }
                // перемога в CobbleAction: вибули всі покемони селянина
                if (wasArena && fight.down().containsAll(fight.team())) win(fight);
                if (known) {
                    try {
                        RCT.getBattleManager().end(fight.battleId(), true);
                    } catch (Exception e) {
                        LOG.warn("Не вдалося закрити бій {}", fight.battleId(), e);
                    }
                }
                LOG.info("Бій {} закінчено", fight.battleId());
                unfreeze(fight.mob());
                RCT.getTrainerRegistry().unregisterById(fight.trainerId());
                return true;
            });
            if (++ticks % 20 == 0) {
                sweep(server);
                buildLabs();
                if (ticks % 100 == 0) spawnLeaders(server);
            }
            if (ticks % 10 == 0) walkPets(server);
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Mob mob && entity.getTags().contains(FROZEN_TAG)) unfreeze(mob);
        });
    }

    /** Виставляє в конфігах RCT значення, які вимикають стелю рівнів, серії та появу тренерів. */
    private static void disableRctProgress(MinecraftServer server) {
        Map<String, String> wanted = new LinkedHashMap<>();
        wanted.put("initialLevelCap", "100");
        wanted.put("allowOverLeveling", "true");
        wanted.put("initialSeries", "\"freeroam\"");
        wanted.put("freeroamRequiresCompletedSeries", "false");
        wanted.put("globalSpawnChance", "0.0");
        wanted.put("globalSpawnChanceMinimum", "0.0");
        wanted.put("maxTrainersPerPlayer", "0");
        wanted.put("maxTrainersTotal", "0");
        wanted.put("spawnTrainerAssociation", "false");
        wanted.put("forceBattleOnSight", "false");

        for (Path file : List.of(FabricLoader.getInstance().getConfigDir().resolve("rctmod-server.toml"),
                server.getWorldPath(LevelResource.ROOT).resolve("serverconfig/rctmod-server.toml"))) {
            if (!Files.exists(file)) continue;
            try {
                String old = Files.readString(file, StandardCharsets.UTF_8);
                String text = old;
                for (var entry : wanted.entrySet()) {
                    text = text.replaceAll("(?m)^([ \\t]*" + entry.getKey() + "[ \\t]*=[ \\t]*)[^\r\n]*",
                            "$1" + entry.getValue());
                }
                if (!text.equals(old)) {
                    Files.writeString(file, text, StandardCharsets.UTF_8);
                    LOG.info("Прогрес RCT вимкнено у {}", file);
                }
            } catch (IOException e) {
                LOG.warn("Не вдалося змінити {}", file, e);
            }
        }
    }

    /** Картка тренера без прогресу не потрібна: прибираємо її з інвентарів. */
    private static void removeTrainerCards(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            var inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("rctmod:trainer_card")) {
                    inventory.setItem(slot, ItemStack.EMPTY);
                }
            }
        }
    }

    /** Читає всіх тренерів RCT (з мода та датапаків), які підходять для бою 1 на 1. */
    private void loadTemplates(MinecraftServer server) {
        templates.clear();
        speciesData = loadSpecies(server);
        server.getResourceManager().listResources("trainers",
                id -> id.getNamespace().equals("rctmod") && id.getPath().endsWith(".json")
        ).forEach((id, resource) -> {
            try (Reader reader = resource.openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                if (json.has("battleFormat") && !json.get("battleFormat").getAsString().endsWith("SINGLES")) return;
                String lead = null;
                String companion = null;
                int level = 0;
                boolean camerupt = false;
                List<Set<String>> types = new ArrayList<>();
                for (JsonElement element : json.getAsJsonArray("team")) {
                    JsonObject pokemon = element.getAsJsonObject();
                    String species = pokemon.get("species").getAsString().replace("cobblemon:", "");
                    if (lead == null) lead = species;
                    camerupt |= species.equals("camerupt");
                    Species data = speciesData.getOrDefault(normalize(species), new Species(Set.of(), 0, new JsonArray()));
                    if (companion == null && data.height() <= MAX_PET_HEIGHT) companion = species;
                    types.add(data.types());
                    level = Math.max(level, pokemon.has("level") ? pokemon.get("level").getAsInt() : 1);
                }
                if (lead != null) templates.put(id.getPath(), new Template(json, companion, level, camerupt, types));
            } catch (Exception e) {
                LOG.warn("Пропущено тренера {}", id, e);
            }
        });
        LOG.info("Завантажено тренерів RCT: {}", templates.size());
    }

    private static String normalize(String species) {
        return species.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** Типи та зріст усіх покемонів із даних Cobblemon. */
    private Map<String, Species> loadSpecies(MinecraftServer server) {
        Map<String, Species> result = new HashMap<>();
        server.getResourceManager().listResources("species",
                id -> id.getNamespace().equals("cobblemon") && id.getPath().endsWith(".json")
        ).forEach((id, resource) -> {
            try (Reader reader = resource.openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                Set<String> types = new HashSet<>();
                for (String key : new String[]{"primaryType", "secondaryType"}) {
                    if (json.has(key)) types.add(json.get(key).getAsString().toLowerCase(Locale.ROOT));
                }
                String file = id.getPath().substring(id.getPath().lastIndexOf('/') + 1).replace(".json", "");
                int height = json.has("height") ? json.get("height").getAsInt() : 0;
                result.put(normalize(file), new Species(types, height,
                        json.has("evolutions") ? json.getAsJsonArray("evolutions") : new JsonArray()));
            } catch (Exception e) {
                LOG.warn("Не вдалося прочитати {}", id, e);
            }
        });
        return result;
    }

    /** Які типи підходять селянину за його одягом (тип задається біомом народження). */
    private static Set<String> villagerTypes(Villager villager) {
        VillagerType type = villager.getVillagerData().getType();
        if (type == VillagerType.DESERT) return Set.of("ground", "rock", "fire");
        if (type == VillagerType.SAVANNA) return Set.of("fire", "ground", "normal");
        if (type == VillagerType.JUNGLE) return Set.of("grass", "bug", "poison");
        if (type == VillagerType.SWAMP) return Set.of("poison", "water", "ghost");
        if (type == VillagerType.SNOW) return Set.of("ice");
        if (type == VillagerType.TAIGA) return Set.of("normal", "dark", "fighting", "ice");
        return Set.of("normal", "flying", "grass"); // рівнинний одяг
    }

    /** Тренери, у яких щонайменше половина команди підходить. */
    private List<String> forBiome(Set<String> wanted, List<String> pool) {
        for (double needed : new double[]{0.5, 0.01}) {
            List<String> found = pool.stream().filter(id -> {
                List<Set<String>> team = templates.get(id).types();
                long matching = team.stream().filter(t -> !Collections.disjoint(t, wanted)).count();
                return matching >= needed * team.size();
            }).toList();
            if (!found.isEmpty()) return found;
        }
        return pool;
    }

    /** Команди, з яких можна вибирати цьому тренеру: бажано не вище BASE_MAX_LEVEL. */
    private List<String> candidates(Mob mob) {
        List<String> all = new ArrayList<>(templates.keySet());
        List<String> low = all.stream().filter(id -> templates.get(id).level() <= BASE_MAX_LEVEL).toList();
        if (mob instanceof WanderingTrader) {
            List<String> camerupt = low.stream().filter(id -> templates.get(id).hasCamerupt()).toList();
            if (camerupt.isEmpty()) camerupt = all.stream().filter(id -> templates.get(id).hasCamerupt()).toList();
            if (!camerupt.isEmpty()) return camerupt;
        }
        List<String> pool = low.isEmpty() ? all : low;
        return mob instanceof Villager villager ? forBiome(villagerTypes(villager), pool) : pool;
    }

    /** Раз на секунду: рівні над головами, супутники, лами крамаря. */
    private void sweep(MinecraftServer server) {
        removeTrainerCards(server);
        if (templates.isEmpty()) return;
        for (ServerLevel level : server.getAllLevels()) {
            List<Entity> entities = new ArrayList<>();
            level.getAllEntities().forEach(entities::add);
            for (Entity entity : entities) {
                if (entity.getTags().contains(PET_TAG) || entity.getTags().contains("vb.pet")) {
                    if (!pets.containsValue(entity)) entity.discard(); // старі супутники після перезапуску
                    continue;
                }
                if (entity instanceof AbstractIllager illager) {   // розбійники: супутник без боїв
                    int roll = Math.floorMod(illager.getUUID().hashCode(), 1000);
                    follow(level, illager, ILLAGER_PETS[roll % ILLAGER_PETS.length], 10 + roll % 21);
                    continue;
                }
                boolean trader = entity instanceof WanderingTrader;
                if (!(trader || entity instanceof Villager villager && !villager.isBaby())
                        || entity.isInvisible() || entity.getTags().contains("rctapi:dummy")) {
                    continue;
                }
                Mob mob = (Mob) entity;
                if (mob.getTags().contains(LEADER_TAG)) {
                    Village village = VILLAGES.get(((Villager) mob).getVillagerData().getType());
                    nameplate(mob, "Лідер селища", team(mob).level(), village == null ? ChatFormatting.GREEN : village.color());
                    continue;
                }
                if (trader) {
                    mob.addTag(IS_TRAINER_TAG);
                    removeLlamas(level, mob);
                } else if (!mob.getTags().contains(IS_TRAINER_TAG) && !mob.getTags().contains(CIVILIAN_TAG)) {
                    chooseRole(level, mob);
                }
                if (!mob.getTags().contains(IS_TRAINER_TAG)) {
                    unlabel(mob);
                    continue;
                }
                Built team = team(mob);
                if (trader) {
                    nameplate(mob, "Крамар-чемпіон", team.level(), ChatFormatting.GOLD);
                    removePet(mob);
                    continue;
                }
                label(mob, team.level());
                if (!fights.containsKey(mob.getUUID()) && team.companion() != null
                        && (grudges.containsKey(mob.getUUID()) || !resting(mob) && petTime(mob))) {
                    follow(level, mob, team.companion(), team.level());
                } else {
                    removePet(mob);
                }
            }
        }
        pets.entrySet().removeIf(entry -> {
            Entity owner = null;
            for (ServerLevel level : server.getAllLevels()) {
                if (owner == null) owner = level.getEntity(entry.getKey());
            }
            if (owner != null && owner.isAlive()) return false;
            entry.getValue().discard();
            return true;
        });
        teams.keySet().removeIf(id -> {
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(id) != null) return false;
            }
            return true;
        });
        cycles.keySet().removeIf(id -> {
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(id) != null) return false;
            }
            return true;
        });
    }

    /** Вирішується один раз: для дорослих одразу, для дітей після того як виростуть. */
    private void chooseRole(ServerLevel level, Mob mob) {
        int trainers = level.getEntitiesOfClass(Villager.class, mob.getBoundingBox().inflate(48),
                villager -> villager.getTags().contains(IS_TRAINER_TAG)).size();
        boolean trainer = trainers < MAX_TRAINERS_NEARBY && random.nextDouble() < TRAINER_CHANCE;
        mob.addTag(trainer ? IS_TRAINER_TAG : CIVILIAN_TAG);
    }

    /** Прибирає підпис у звичайних селян, яким його дала попередня версія. */
    private void unlabel(Mob mob) {
        if (!mob.hasCustomName()) return;
        String name = mob.getCustomName().getString();
        if (!name.matches(".* · рів\\. \\d+$")) return;
        String base = name.replaceAll(" · рів\\. \\d+$", "");
        mob.setCustomName(base.equals("Селянин") || base.equals("Житель") ? null : Component.literal(base));
        mob.setCustomNameVisible(false);
    }

    /** Покемон то є поруч, то його немає. */
    private boolean petTime(Mob owner) {
        long now = ticks;
        PetCycle cycle = cycles.get(owner.getUUID());
        if (cycle == null || now >= cycle.until()) {
            boolean visible = cycle == null ? random.nextInt(3) == 0 : !cycle.visible();
            int min = visible ? PET_VISIBLE_MIN : PET_HIDDEN_MIN;
            int max = visible ? PET_VISIBLE_MAX : PET_HIDDEN_MAX;
            cycle = new PetCycle(visible, now + 20L * (min + random.nextInt(max - min + 1)));
            cycles.put(owner.getUUID(), cycle);
        }
        return cycle.visible();
    }

    /** Кожен тік бою: селянин стоїть на місці й дивиться то на свого покемона, то на покемона гравця. */
    private void hold(Fight fight) {
        Mob mob = fight.mob();
        if (mob.isSleeping()) mob.stopSleeping();
        mob.setNoAi(true);
        mob.getNavigation().stop();
        mob.setDeltaMovement(Vec3.ZERO);
        mob.teleportTo(fight.spot().x, fight.spot().y, fight.spot().z);

        PokemonEntity own = null, enemy = null;
        for (PokemonEntity entity : mob.level().getEntitiesOfClass(PokemonEntity.class,
                mob.getBoundingBox().inflate(24), e -> e.isAlive() && !e.getTags().contains(PET_TAG))) {
            UUID owner = entity.getPokemon().getOwnerUUID();
            if (fight.player().getUUID().equals(owner)) {
                if (entity.getBattleId() != null || !fight.team().isEmpty()) enemy = closer(mob, enemy, entity);
            } else if (fight.team().contains(entity.getPokemon())
                    || owner == null && entity.getBattleId() != null) {
                own = closer(mob, own, entity);
            }
        }
        if (own != null && !fight.placed().contains(own.getUUID())) {
            fight.placed().add(own.getUUID());
            placeInFront(fight, own);
        }

        // кожні 2 секунди переводить погляд
        boolean atOwn = (ticks - fight.started()) / 40 % 2 == 0;
        Entity target = atOwn ? own : enemy;
        if (target == null) target = atOwn ? enemy : own;
        if (target == null) target = fight.player();
        mob.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
        mob.setYBodyRot(mob.getYRot());
    }

    private static PokemonEntity closer(Mob mob, PokemonEntity current, PokemonEntity other) {
        return current == null || other.distanceToSqr(mob) < current.distanceToSqr(mob) ? other : current;
    }

    /** Ставить покемона між селянином і гравцем; якщо там стіна, лишає де був. */
    private static void placeInFront(Fight fight, PokemonEntity pokemon) {
        Vec3 way = fight.player().position().subtract(fight.spot()).multiply(1, 0, 1);
        double distance = Math.min(2.5, way.length() / 2);
        Vec3 target = fight.spot().add(way.normalize().scale(distance));
        AABB moved = pokemon.getBoundingBox().move(target.subtract(pokemon.position()));
        if (pokemon.level().noCollision(pokemon, moved)) pokemon.teleportTo(target.x, target.y, target.z);
    }

    private Template template(Mob mob) {
        String current = null;
        for (String tag : mob.getTags()) {
            if (tag.startsWith(TRAINER_TAG)) current = tag.substring(TRAINER_TAG.length());
        }
        Template found = current == null ? null : templates.get(current);
        if (found != null && found.level() <= BASE_MAX_LEVEL) return found;
        List<String> ids = candidates(mob);
        if (found != null && ids.contains(current)) return found;
        mob.getTags().removeIf(tag -> tag.startsWith(TRAINER_TAG));
        String id = ids.get(random.nextInt(ids.size()));
        mob.addTag(TRAINER_TAG + id);
        return templates.get(id);
    }

    private static boolean hasProfession(Villager villager) {
        VillagerProfession profession = villager.getVillagerData().getProfession();
        return profession != VillagerProfession.NONE && profession != VillagerProfession.NITWIT;
    }

    /** Команда тренера з урахуванням стелі, професії, еволюцій і нових покемонів. */
    private Built team(Mob mob) {
        if (mob instanceof WanderingTrader) return custom(mob, "champion", CHAMPION_TEAM, CHAMPION_LEVELS);
        if (mob.getTags().contains(LEADER_TAG) && mob instanceof Villager leader) {
            VillagerType type = leader.getVillagerData().getType();
            Village village = VILLAGES.getOrDefault(type, VILLAGES.get(VillagerType.PLAINS));
            return custom(mob, "leader", village.team(), LEADER_LEVELS);
        }
        Template template = template(mob);
        int rank = mob instanceof Villager villager && hasProfession(villager)
                ? Math.max(1, Math.min(5, villager.getVillagerData().getLevel())) : 0;
        String key = System.identityHashCode(template) + ":" + rank;
        Built old = teams.get(mob.getUUID());
        if (old != null && old.key().equals(key)) return old;

        int bonus = rank == 0 ? 0 : PROFESSION_BONUS[rank - 1];
        // випадковість прив'язана до селянина, тому команда не змінюється від разу до разу
        Random own = new Random(mob.getUUID().getLeastSignificantBits());
        JsonObject json = template.json().deepCopy();
        JsonArray members = json.getAsJsonArray("team");
        Set<String> names = new HashSet<>();
        for (JsonElement element : members) names.add(speciesName(element.getAsJsonObject()));

        // нові покемони: один з 3 рівня професії, ще один з 5
        int extra = rank >= 5 ? 2 : rank >= 3 ? 1 : 0;
        if (extra > 0 && mob instanceof Villager villager) {
            Set<String> wanted = villagerTypes(villager);
            List<String> ids = candidates(mob);
            for (int attempt = 0; attempt < 50 && extra > 0 && members.size() < 6; attempt++) {
                JsonArray donor = templates.get(ids.get(own.nextInt(ids.size()))).json().getAsJsonArray("team");
                JsonObject pokemon = donor.get(own.nextInt(donor.size())).getAsJsonObject();
                Species data = speciesData.get(normalize(speciesName(pokemon)));
                if (data == null || Collections.disjoint(data.types(), wanted)) continue;
                if (!names.add(speciesName(pokemon))) continue;
                members.add(pokemon.deepCopy());
                extra--;
            }
        }

        String companion = null;
        int top = 1;
        for (JsonElement element : members) {
            JsonObject pokemon = element.getAsJsonObject();
            int level = pokemon.has("level") ? pokemon.get("level").getAsInt() : 1;
            level = Math.min(level, BASE_MAX_LEVEL);
            // усі покемони крамаря 30-50 рівня
            if (mob instanceof WanderingTrader) level = TRADER_MIN_LEVEL + level * (TRADER_MAX_LEVEL - TRADER_MIN_LEVEL) / BASE_MAX_LEVEL;
            // у майстра всі покемони 45-50 рівня: що сильніший був покемон, то вищий рівень
            else if (rank == 5) level = MASTER_MIN_LEVEL + level * (MASTER_MAX_LEVEL - MASTER_MIN_LEVEL) / BASE_MAX_LEVEL;
            else level += bonus;
            pokemon.addProperty("level", level);
            if (rank > 0) evolve(pokemon, level, own);
            top = Math.max(top, level);
            Species data = speciesData.get(normalize(speciesName(pokemon)));
            if (companion == null && (data == null || data.height() <= MAX_PET_HEIGHT)) {
                companion = speciesName(pokemon);
            }
        }

        Built built = new Built(key, json, companion, top);
        teams.put(mob.getUUID(), built);
        if (old != null && !(mob instanceof WanderingTrader)) removePet(mob); // щоб з'явився вже новий супутник
        return built;
    }

    private static String speciesName(JsonObject pokemon) {
        return pokemon.get("species").getAsString().replace("cobblemon:", "");
    }

    /** Еволюціонує покемона, доки дозволяє рівень. */
    private void evolve(JsonObject pokemon, int level, Random own) {
        for (int stage = 0; stage < 2; stage++) {
            Species data = speciesData.get(normalize(speciesName(pokemon)));
            if (data == null) return;
            List<String> options = new ArrayList<>();
            for (JsonElement element : data.evolutions()) {
                JsonObject evolution = element.getAsJsonObject();
                if (!evolution.has("result")) continue;
                int needed = SPECIAL_EVOLUTION_LEVEL;
                if (evolution.has("requirements")) {
                    for (JsonElement requirement : evolution.getAsJsonArray("requirements")) {
                        JsonObject rule = requirement.getAsJsonObject();
                        if (rule.has("minLevel")) needed = rule.get("minLevel").getAsInt();
                    }
                }
                String result = evolution.get("result").getAsString().split(" ")[0].replace("cobblemon:", "");
                if (level >= needed && speciesData.containsKey(normalize(result))) options.add(result);
            }
            if (options.isEmpty()) return;
            pokemon.addProperty("species", options.get(own.nextInt(options.size())));
            pokemon.remove("ability");   // у нової форми свої здібності
            pokemon.remove("nickname");
        }
    }

    private void label(Mob mob, int level) {
        String base = mob.hasCustomName() ? mob.getCustomName().getString()
                : mob instanceof WanderingTrader ? "Мандрівний крамар" : "Селянин";
        base = base.replaceAll(" · рів\\. \\d+$", "");
        if (base.equals("Житель")) base = "Селянин"; // підпис із попередньої версії
        String name = base + " · рів. " + level;
        if (!mob.hasCustomName() || !mob.getCustomName().getString().equals(name)) {
            mob.setCustomName(Component.literal(name));
            mob.setCustomNameVisible(true);
        }
    }

    private void removeLlamas(ServerLevel level, Mob trader) {
        for (TraderLlama llama : level.getEntitiesOfClass(TraderLlama.class, trader.getBoundingBox().inflate(12))) {
            llama.dropLeash(true, false);
            llama.discard();
        }
    }

    private void follow(ServerLevel level, Mob owner, String species, int petLevel) {
        Entity pet = pets.get(owner.getUUID());
        if (pet == null || !pet.isAlive() || pet.level() != level) {
            if (pet != null) pet.discard();
            pet = spawnPet(level, owner, species, petLevel);
            if (pet != null) pets.put(owner.getUUID(), pet);
        }
    }

    private void removePet(Mob owner) {
        Entity pet = pets.remove(owner.getUUID());
        if (pet != null) pet.discard();
    }

    /** Двічі на секунду: супутник іде за власником, а якщо сильно відстав, переноситься до нього. */
    private void walkPets(MinecraftServer server) {
        pets.forEach((ownerId, pet) -> {
            for (ServerLevel level : server.getAllLevels()) {
                Entity owner = level.getEntity(ownerId);
                if (owner == null || pet.level() != level) continue;
                double distance = pet.distanceToSqr(owner);
                LivingEntity target = petTarget(level, ownerId, owner);
                if (target != null && pet instanceof Mob mob && pet.distanceToSqr(target) < 24 * 24) {
                    attack(level, mob, target);
                } else if (distance > 12 * 12) {
                    pet.teleportTo(owner.getX(), owner.getY(), owner.getZ());
                } else if (pet instanceof Mob mob) {
                    mob.setTarget(null);
                    if (distance > 2.5 * 2.5) mob.getNavigation().moveTo(owner, 0.9);
                    else mob.getNavigation().stop();
                }
            }
        });
    }

    /** Кого має бити супутник: ціль розбійника або гравця, що вдарив селянина. */
    private LivingEntity petTarget(ServerLevel level, UUID ownerId, Entity owner) {
        LivingEntity target = null;
        if (owner instanceof AbstractIllager illager) {
            target = illager.getTarget();
        } else {
            Grudge grudge = grudges.get(ownerId);
            if (grudge != null && ticks >= grudge.until()) grudges.remove(ownerId);
            else if (grudge != null) target = level.getServer().getPlayerList().getPlayer(grudge.player());
        }
        if (target == null || !target.isAlive() || target.level() != level) return null;
        if (target instanceof ServerPlayer player && (player.isCreative() || player.isSpectator())) return null;
        return target;
    }

    /** Нападає сам, тож працює і без Fight or Flight. Викликається двічі на секунду. */
    private void attack(ServerLevel level, Mob pet, LivingEntity target) {
        pet.setTarget(target);
        pet.getNavigation().moveTo(target, 1.2);
        if (ticks % 20 == 0 && pet.distanceToSqr(target) < 2.5 * 2.5) {
            target.hurt(level.damageSources().mobAttack(pet), 3.0F);
        }
    }

    /** Добудовує лабораторію: капсулу й нерухомого м'юту. Мітка зникає, тож лише раз. */
    private void buildLabs() {
        labs.removeIf(lab -> {
            ServerLevel level = lab.level();
            BlockPos pos = lab.pos();
            if (!level.isPositionEntityTicking(pos)) return !level.isLoaded(pos);
            if (!(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) || barrel.getCustomName() == null
                    || !barrel.getCustomName().getString().equals("vbm.lab")) return true;
            level.setBlockAndUpdate(pos, Blocks.DARK_OAK_PLANKS.defaultBlockState());

            var tank = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("cobblemon:restoration_tank"));
            level.setBlock(pos.above(), part(tank.defaultBlockState(), "lower", "bottom"), 2);
            level.setBlock(pos.above(2), part(tank.defaultBlockState(), "upper", "top"), 2);

            spawnMewtwo(level, pos.above());
            return true;
        });
    }

    /** Вибирає половину високого блока, як би не називалась ця властивість. */
    private static BlockState part(BlockState state, String... names) {
        for (Property<?> property : state.getProperties()) {
            for (String name : names) {
                var value = property.getValue(name);
                if (value.isPresent()) return with(state, property, value.get());
            }
        }
        return state;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, Object value) {
        return state.setValue(property, (T) value);
    }

    private void spawnMewtwo(ServerLevel level, BlockPos tank) {
        // стає з протилежного від аналізатора боку капсули
        Direction side = Direction.SOUTH;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(tank.relative(direction)).getBlock()).toString();
            if (id.equals("cobblemon:fossil_analyzer")) side = direction.getOpposite();
        }
        BlockPos spot = tank.relative(side, 2);
        AABB area = new AABB(spot).inflate(2);
        Set<UUID> before = new HashSet<>();
        level.getEntities((Entity) null, area, e -> true).forEach(e -> before.add(e.getUUID()));

        MinecraftServer server = level.getServer();
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withLevel(level).withSuppressedOutput(),
                String.format(Locale.ROOT, "pokespawnat %.2f %d %.2f mewtwo level=70",
                        spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5));

        for (Entity entity : level.getEntities((Entity) null, area, e -> !before.contains(e.getUUID()))) {
            if (entity instanceof PokemonEntity mewtwo) {
                mewtwo.setNoAi(true);
                mewtwo.setPersistenceRequired();
            }
        }
    }

    /** Готова команда лідера чи чемпіона. Решту полів бере з будь-якого тренера RCT. */
    private Built custom(Mob mob, String key, String[][] members, int[] levels) {
        Built built = teams.get(mob.getUUID());
        if (built != null && built.key().equals(key)) return built;
        JsonObject json = templates.values().iterator().next().json().deepCopy();
        JsonObject skeleton = json.getAsJsonArray("team").get(0).getAsJsonObject();
        for (String field : new String[]{"ability", "moveset", "heldItem", "gender", "aspects", "shiny", "nickname"}) {
            skeleton.remove(field);
        }
        json.remove("bag");
        JsonArray team = new JsonArray();
        for (int i = 0; i < members.length; i++) {
            JsonObject pokemon = skeleton.deepCopy();
            pokemon.addProperty("species", members[i][0]);
            pokemon.addProperty("level", levels[i]);
            JsonArray moves = new JsonArray();
            for (int m = 1; m < members[i].length; m++) moves.add(members[i][m]);
            pokemon.add("moveset", moves);
            // камерупт чемпіона тримає мегакамінь, якщо мод із мегаеволюціями встановлений
            if (members[i][0].equals("camerupt")
                    && BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("mega_showdown:cameruptite"))) {
                pokemon.addProperty("heldItem", "mega_showdown:cameruptite");
            }
            team.add(pokemon);
        }
        json.add("team", team);
        built = new Built(key, json, null, levels[levels.length - 1]);
        teams.put(mob.getUUID(), built);
        return built;
    }

    private static void nameplate(Mob mob, String title, int level, ChatFormatting color) {
        mob.setCustomName(Component.literal(title + " · рів. " + level).withStyle(color, ChatFormatting.BOLD));
        mob.setCustomNameVisible(true);
    }

    /** Раз на 5 секунд: біля дзвона села, де ще немає лідера, з'являється лідер. */
    private void spawnLeaders(MinecraftServer server) {
        ServerLevel level = server.overworld();
        for (ServerPlayer player : level.players()) {
            List<BlockPos> bells = level.getPoiManager().findAll(type -> type.is(PoiTypes.MEETING), pos -> true,
                    player.blockPosition(), 64, PoiManager.Occupancy.ANY).toList();
            for (BlockPos bell : bells) {
                if (leaderSpots.stream().anyMatch(spot -> spot.distSqr(bell) < 128 * 128)) continue;
                // дзвін без жителів не вважається селом
                if (!level.isPositionEntityTicking(bell)
                        || level.getEntitiesOfClass(Villager.class, new AABB(bell).inflate(48)).size() < 3) continue;
                BlockPos place = freeSpot(level, bell);
                if (place == null) continue;
                Villager leader = EntityType.VILLAGER.spawn(level, place, MobSpawnType.EVENT);
                if (leader == null) continue;
                VillagerType type = VillagerType.byBiome(level.getBiome(bell));
                if (!VILLAGES.containsKey(type)) type = VillagerType.PLAINS;
                leader.setVillagerData(leader.getVillagerData().setType(type).setProfession(VillagerProfession.NITWIT));
                leader.setAge(0);
                leader.addTag(IS_TRAINER_TAG);
                leader.addTag(LEADER_TAG);
                leader.setInvulnerable(true);
                leader.setPersistenceRequired();
                var scale = leader.getAttribute(Attributes.SCALE);
                if (scale != null) scale.setBaseValue(1.12);
                leaderSpots.add(bell.immutable());
                saveLeaderSpots(server);
            }
        }
    }

    private static BlockPos freeSpot(ServerLevel level, BlockPos bell) {
        for (BlockPos pos : BlockPos.betweenClosed(bell.offset(-4, -3, -4), bell.offset(4, 2, 4))) {
            if (level.getBlockState(pos.below()).isSolidRender(level, pos.below())
                    && level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()) {
                return pos.immutable();
            }
        }
        return null;
    }

    private static Path leaderFile(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("villagerbattles_leaders.txt");
    }

    private void loadLeaderSpots(MinecraftServer server) {
        leaderSpots.clear();
        Path file = leaderFile(server);
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) leaderSpots.add(BlockPos.of(Long.parseLong(line.trim())));
        } catch (IOException | NumberFormatException e) {
            LOG.warn("Не вдалося прочитати {}", file, e);
        }
    }

    private void saveLeaderSpots(MinecraftServer server) {
        try {
            Files.write(leaderFile(server), leaderSpots.stream().map(p -> Long.toString(p.asLong())).toList());
        } catch (IOException e) {
            LOG.warn("Не вдалося зберегти лідерів", e);
        }
    }

    private int badgesOf(ServerPlayer player) {
        return (int) badges.values().stream().filter(badge -> player.getInventory().countItem(badge) > 0).count();
    }

    /** Значок селища та карта до селища наступного біому. */
    private void leaderReward(ServerPlayer player, Villager leader) {
        VillagerType type = leader.getVillagerData().getType();
        if (!VILLAGES.containsKey(type)) type = VillagerType.PLAINS;
        Item badge = badges.get(VILLAGES.get(type).badge());
        if (player.getInventory().countItem(badge) == 0) give(player, new ItemStack(badge));
        give(player, villageMap(leader, player, NEXT_VILLAGE.get(type)));
    }

    /** Карта з позначкою на найближчому селищі потрібного біому. */
    private static ItemStack villageMap(Villager leader, ServerPlayer player, NextVillage next) {
        ServerLevel level = (ServerLevel) leader.level();
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(next.structure());
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(
                level, HolderSet.direct(structure), leader.blockPosition(), 100, false);
        if (found == null) {
            player.sendSystemMessage(Component.literal("Не вдалося знайти: " + next.name() + "."));
            return ItemStack.EMPTY;
        }
        BlockPos target = found.getFirst();
        ItemStack map = MapItem.create(level, target.getX(), target.getZ(), (byte) 2, true, true);
        MapItem.renderBiomePreviewMap(level, map);
        MapItemSavedData.addTargetDecoration(map, target, "+", MapDecorationTypes.RED_X);
        map.set(DataComponents.CUSTOM_NAME, Component.literal("Карта: " + next.name()));
        return map;
    }

    private void championReward(ServerPlayer player) {
        give(player, new ItemStack(Items.DIAMOND, 10));
        give(player, new ItemStack(Items.EMERALD, 10));
        give(player, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("cobblemon:ultra_ball")), 10));
        give(player, endCompass(player));
    }

    /** Компас, що веде до кімнати з порталом у найближчій фортеці. */
    private static ItemStack endCompass(ServerPlayer player) {
        ServerLevel overworld = player.server.overworld();
        BlockPos target = overworld.findNearestMapStructure(
                StructureTags.EYE_OF_ENDER_LOCATED, player.blockPosition(), 100, false);
        if (target == null) {
            player.sendSystemMessage(Component.literal("Фортецю з порталом не знайдено."));
            return ItemStack.EMPTY;
        }
        var chunk = overworld.getChunk(target.getX() >> 4, target.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS);
        for (var start : chunk.getAllStarts().values()) {
            for (var piece : start.getPieces()) {
                if (piece.getType() == StructurePieceType.STRONGHOLD_PORTAL_ROOM) {
                    target = piece.getBoundingBox().getCenter();
                }
            }
        }
        ItemStack compass = new ItemStack(Items.COMPASS);
        compass.set(DataComponents.LODESTONE_TRACKER,
                new LodestoneTracker(Optional.of(GlobalPos.of(Level.OVERWORLD, target)), false));
        compass.set(DataComponents.CUSTOM_NAME, Component.literal("Компас Енду"));
        return compass;
    }

    /** Перемога гравця: нагорода й відпочинок. Поки селянин відпочиває, вдруге нагорода не видається. */
    private void win(Fight fight) {
        Mob mob = fight.mob();
        if (resting(mob)) return;
        rest(mob);
        ServerPlayer player = fight.player();
        if (mob instanceof WanderingTrader) {
            championReward(player);
        } else if (mob instanceof Villager leader && mob.getTags().contains(LEADER_TAG)) {
            leaderReward(player, leader);
        } else {
            boolean master = mob instanceof Villager villager && hasProfession(villager)
                    && villager.getVillagerData().getLevel() >= 5;
            giveLevelReward(player, team(mob).level(), master);
            give(player, tradeReward(mob));   // бонус за професію
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return;
        player.sendSystemMessage(Component.literal("Нагорода за перемогу: ")
                .append(stack.getHoverName()).append(" ×" + stack.getCount()));
        if (!player.getInventory().add(stack)) player.drop(stack, false); // інвентар повний
    }

    /** Базова нагорода: хліб, смарагди та інколи покеболи; майстер дає більше, а ще залізо й шанс на алмаз. */
    private void giveLevelReward(ServerPlayer player, int level, boolean master) {
        int tier = master ? 4 : Math.max(0, Math.min((level - 1) / 10, 3));
        give(player, new ItemStack(Items.BREAD, roll(BREAD_REWARD[tier])));
        give(player, new ItemStack(Items.EMERALD, roll(EMERALD_REWARD[tier])));   // 0 смарагдів give пропустить
        int high = tier - 4;   // 0: майстер, менше 0: решта
        if (high >= 0) {
            give(player, new ItemStack(Items.IRON_INGOT, roll(IRON_REWARD[high])));
            if (random.nextDouble() < DIAMOND_CHANCE[high]) give(player, new ItemStack(Items.DIAMOND, roll(DIAMOND_REWARD[high])));
        }
        if (tier > 0 && random.nextDouble() < (high < 0 ? BALL_CHANCE : HIGH_BALL_CHANCE)) {
            String ball = high < 0 ? "poke_ball" : RARE_BALLS[high][random.nextInt(RARE_BALLS[high].length)];
            give(player, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("cobblemon:" + ball)),
                    roll(BALL_REWARD[tier])));
        }
    }

    /** Випадкове число від range[0] до range[1] включно. */
    private int roll(int[] range) {
        return range[0] + random.nextInt(range[1] - range[0] + 1);
    }

    /** З професією (і крамар): безкоштовно товар із найдорожчої угоди. Без професії: нічого. */
    private ItemStack tradeReward(Mob mob) {
        if (mob instanceof Villager villager) {
            if (!hasProfession(villager)) return ItemStack.EMPTY;
        }
        if (!(mob instanceof AbstractVillager merchant)) return ItemStack.EMPTY;
        List<MerchantOffer> best = new ArrayList<>();
        int bestPrice = -1;
        for (MerchantOffer offer : merchant.getOffers()) {
            int price = emeralds(offer.getBaseCostA()) + emeralds(offer.getCostB());
            if (price > bestPrice) {
                best.clear();
                bestPrice = price;
            }
            if (price == bestPrice) best.add(offer);
        }
        if (best.isEmpty()) return ItemStack.EMPTY;
        return best.get(random.nextInt(best.size())).getResult().copy();
    }

    private static int emeralds(ItemStack stack) {
        return stack.is(Items.EMERALD) ? stack.getCount() : 0;
    }

    private static void rest(Mob mob) {
        mob.getTags().removeIf(tag -> tag.startsWith(REST_TAG));
        mob.addTag(REST_TAG + (mob.level().getGameTime() + REST_TICKS));
    }

    /** Скільки тіків відпочинку лишилося (0, якщо вже можна битися). */
    private static long restLeft(Mob mob) {
        for (String tag : mob.getTags()) {
            if (tag.startsWith(REST_TAG)) {
                long left = Long.parseLong(tag.substring(REST_TAG.length())) - mob.level().getGameTime();
                return Math.max(0, left);
            }
        }
        return 0;
    }

    private static boolean resting(Mob mob) {
        return restLeft(mob) > 0;
    }

    private Entity spawnPet(ServerLevel level, Mob owner, String species, int petLevel) {
        AABB area = owner.getBoundingBox().inflate(3);
        Set<UUID> before = new HashSet<>();
        level.getEntities((Entity) null, area, e -> true).forEach(e -> before.add(e.getUUID()));

        String command = String.format(Locale.ROOT, "pokespawnat %.2f %.2f %.2f %s level=%d uncatchable=true",
                owner.getX(), owner.getY(), owner.getZ(), species, petLevel);
        MinecraftServer server = level.getServer();
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withLevel(level).withSuppressedOutput(), command);

        for (Entity entity : level.getEntities((Entity) null, area, e -> !before.contains(e.getUUID()))) {
            if (BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals("cobblemon:pokemon")) {
                entity.addTag(PET_TAG);
                entity.setInvulnerable(true);
                if (entity instanceof Mob mob) mob.setPersistenceRequired();
                return entity;
            }
        }
        return null;
    }

    private void start(ServerPlayer player, Mob mob) {
        if (fights.containsKey(mob.getUUID())) {
            player.sendSystemMessage(Component.literal("Він уже б'ється."));
            return;
        }
        if (resting(mob)) {
            long seconds = (restLeft(mob) + 19) / 20;
            player.sendSystemMessage(Component.literal(String.format(
                    "Він ще відпочиває після поразки: %d:%02d", seconds / 60, seconds % 60)));
            return;
        }
        if (inBattle(player)) {
            player.sendSystemMessage(Component.literal("Ви вже берете участь у бою."));
            return;
        }
        if (mob instanceof WanderingTrader && badgesOf(player) < BADGE_COUNT) {
            player.sendSystemMessage(Component.literal(String.format(
                    "Чемпіон прийме виклик, коли матимеш усі значки: %d/%d", badgesOf(player), BADGE_COUNT)));
            return;
        }
        Built team = team(mob);
        String id = "vb_" + mob.getUUID();
        var registry = RCT.getTrainerRegistry();
        registry.unregisterById(id);

        try {
            JsonObject json = team.json().deepCopy();
            json.addProperty("name", mob.getName().getString());
            TrainerNPC npc = registry.registerNPC(id, GSON.fromJson(json, TrainerModel.class));
            npc.setEntity(mob);

            List<Trainer> side1 = List.of(new TrainerPlayer(player));
            List<Trainer> side2 = List.of(npc);
            UUID battleId = RCT.getBattleManager().startBattle(
                    side1, side2, BattleFormat.GEN_9_SINGLES, new BattleRules.Builder().build());

            // CobbleAction скасовує звичайний бій і запускає свій, тому номера бою може не бути
            if (battleId == null && !inBattle(player) && arenaClass() == null) {
                registry.unregisterById(id);
                return;
            }
            mob.addTag(FROZEN_TAG);
            mob.setNoAi(true);
            fights.put(mob.getUUID(), new Fight(mob, battleId, id, player, mob.position(), ticks,
                    new HashSet<>(), new HashSet<>(), new HashSet<>()));
            LOG.info("Бій {} почався", battleId);

            grudges.remove(mob.getUUID());
            // супутник селянина зникає на час бою
            removePet(mob);
        } catch (Exception e) {
            registry.unregisterById(id);
            LOG.error("Не вдалося почати бій", e);
            player.sendSystemMessage(Component.literal("Не вдалося почати бій, деталі в logs/latest.log"));
        }
    }

    private static boolean inBattle(ServerPlayer player) {
        return inArena(player) || BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null;
    }

    // ---- CobbleAction (необов'язковий мод, тому звертаємося до нього через reflection) ----

    private static Class<?> arenaClass() {
        try {
            return Class.forName("dev.cobbleaction.server.ArenaManager");
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    private static boolean inArena(ServerPlayer player) {
        Class<?> arena = arenaClass();
        if (arena == null) return false;
        try {
            return (boolean) arena.getMethod("isInArena", UUID.class).invoke(null, player.getUUID());
        } catch (ReflectiveOperationException e) {
            LOG.warn("Не вдалося перевірити бій CobbleAction", e);
            return false;
        }
    }

    /** Запам'ятовує покемонів селянина: того, що на арені, і тих, що чекають своєї черги. */
    private static void collectTeam(Fight fight) {
        try {
            Object session = arenaClass().getMethod("get", UUID.class).invoke(null, fight.player().getUUID());
            if (session == null) return;
            addPokemon(fight, field(session, "foe"));
            if (field(session, "foes") instanceof Collection<?> foes) foes.forEach(foe -> addPokemon(fight, foe));
            if (field(session, "foeReserve") instanceof Collection<?> reserve) {
                reserve.forEach(pokemon -> addPokemon(fight, pokemon));
            }
        } catch (ReflectiveOperationException e) {
            LOG.warn("Не вдалося прочитати команду з CobbleAction", e);
        }
    }

    private static void addPokemon(Fight fight, Object value) {
        if (value == null) return;
        if (value instanceof Pokemon pokemon) {
            fight.team().add(pokemon);
            return;
        }
        try {
            if (field(value, "pokemon") instanceof Pokemon pokemon) fight.team().add(pokemon);
        } catch (ReflectiveOperationException e) {
            LOG.warn("Не вдалося прочитати покемона з CobbleAction", e);
        }
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void unfreeze(Mob mob) {
        mob.setNoAi(false);
        mob.removeTag(FROZEN_TAG);
    }
}
