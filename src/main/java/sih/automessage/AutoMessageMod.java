package sih.automessage;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.command.CommandSource;
import net.minecraft.scoreboard.ReadableScoreboardScore;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardEntry;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.Team;
import net.minecraft.scoreboard.number.StyledNumberFormat;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AutoMessageMod implements ClientModInitializer {

    // ===== Настройки =====
    private static final float HP_THRESHOLD = 4.0f;          // 4 HP = 2 сердечка
    private static final double RANGE = 40.0;                // радиус слежения, блоков
    private static final long PLAYER_COOLDOWN_MS = 10_000;   // одному игроку не чаще раза в 10 сек
    private static final int DEBUG_INTERVAL_TICKS = 40;      // как часто писать диагностику

    // Строка боковой панели вида "ник: 2 хп"
    private static final Pattern HP_LINE = Pattern.compile(
            "([A-Za-z0-9_]{3,16})\\s*[:\\-]\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:хп|hp|xp|❤|♥)",
            Pattern.CASE_INSENSITIVE);

    // Число из текста, который сервер показывает под ником
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d+)?");

    // ===== Фразы =====
    private static final List<String> PHRASES = List.of(
            "кидай шар/элитры и я отпускаю!",
            "кидай шар/элитры или яйца кусаю!",
            "кидай шар/элитры или кота на тебя натравлю!",
            "кидай шар/элитры, с таким ПВП они тебе всё равно не пригодятся!",
            "кидай шар/элитры, рак, не тяни время!",
            "кидай шар/элитры, у тебя два сердечка, а у меня вся жизнь впереди!",
            "кидай шар/элитры, ты и так уже одной ногой на респавне!",
            "кидай шар/элитры, нуб, не усложняй!",
            "кидай шар/элитры, твоё ПВП сейчас закончится вместе с хп!",
            "кидай шар/элитры, я хотя бы красиво убиваю, а ты красиво умираешь!",
            "кидай шар/элитры, это лучшая сделка за весь твой ПВП!",
            "кидай шар/элитры, я же вижу, что ты сдался, осталось оформить!",
            "кидай шар/элитры, хп у тебя как настроение в понедельник!",
            "кидай шар/элитры, а то запишу тебя в статистику как лёгкий килл!",
            "кидай шар/элитры, пока ещё помнишь, как это делается!",
            "кидай шар/элитры, обещаю сделать вид, что ты сопротивлялся!",
            "кидай шар/элитры, тотем тебе уже не поможет, хоть три держи!",
            "кидай шар/элитры, бот и то лучше защищался!",
            "кидай шар/элитры, ты неплохо держался, целых десять секунд!",
            "кидай шар/элитры, не позорься, у тебя же есть гордость и два сердца!",
            "кидай шар/элитры, ты же понимаешь, что это неизбежно!",
            "кидай шар/элитры, у меня хорошее настроение, а у тебя хп нет!",
            "кидай шар/элитры, на спавне тебе выдадут новые!",
            "кидай шар/элитры, я принимаю донаты только шарами и элитрами!",
            "кидай шар/элитры, твой инвентарь уже плачет!",
            "кидай шар/элитры, и разойдёмся как два профи, один из которых я!",
            "кидай шар/элитры, ты только что подарил мне отличное настроение!",
            "кидай шар/элитры, я же вижу, как у тебя трясутся руки!",
            "кидай шар/элитры, ты хороший соперник, особенно когда сдаёшься!",
            "кидай шар/элитры, не заставляй гоняться за тобой по всей карте!",
            "кидай шар/элитры, ну ты и жук, но жук с двумя сердечками!",
            "кидай шар/элитры, пинг у тебя лучше, чем скилл!",
            "кидай шар/элитры, без шара ты просто рак с красивым ником!",
            "кидай шар/элитры, не заставляй меня добивать, мне тебя почти жалко!",
            "кидай шар/элитры, а то я начну играть в полную силу!",
            "кидай шар/элитры, я уже записал тебя в список лёгких побед!",
            "кидай шар/элитры, тебе всё равно через секунду на респавн!",
            "кидай шар/элитры, хилки закончились раньше, чем скилл!",
            "кидай шар/элитры, ты сегодня герой, но недолго!",
            "кидай шар/элитры, и можешь считать, что почти победил!",
            "кидай шар/элитры, тебя спасёт только чудо, а чудес на этом сервере нет!"
    );

    private static KeyBinding toggleKey;

    private final Random random = new Random();
    private final Map<UUID, Long> lastSent = new HashMap<>();
    private final Set<UUID> inDanger = new HashSet<>();
    private final Set<String> friends = new TreeSet<>();
    private final Deque<String> deck = new ArrayDeque<>();
    private Path friendsFile;
    private boolean enabled = true;
    private boolean debug = false;
    private int debugTicks = 0;

    @Override
    public void onInitializeClient() {
        friendsFile = FabricLoader.getInstance().getConfigDir().resolve("automessage-friends.txt");
        loadFriends();

        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("automessage", "main"));
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.automessage.toggle", GLFW.GLFW_KEY_G, category));

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        registerCommands();
    }

    // ===== Команды =====
    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("amdebug")
                    .executes(ctx -> {
                        debug = !debug;
                        ctx.getSource().sendFeedback(Text.literal("§e[AutoMessage] Диагностика: "
                                + (debug ? "§aВКЛ" : "§cВЫКЛ")));
                        return 1;
                    }));

            dispatcher.register(ClientCommandManager.literal("amfriend")
                    .then(ClientCommandManager.literal("add")
                            .then(ClientCommandManager.argument("nick", StringArgumentType.word())
                                    .suggests((ctx, b) -> CommandSource.suggestMatching(
                                            ctx.getSource().getPlayerNames(), b))
                                    .executes(ctx -> {
                                        String nick = StringArgumentType.getString(ctx, "nick");
                                        boolean added = friends.add(nick.toLowerCase());
                                        saveFriends();
                                        ctx.getSource().sendFeedback(Text.literal(added
                                                ? "§a[AutoMessage] " + nick + " добавлен в друзья"
                                                : "§e[AutoMessage] " + nick + " уже в списке"));
                                        return 1;
                                    })))
                    .then(ClientCommandManager.literal("remove")
                            .then(ClientCommandManager.argument("nick", StringArgumentType.word())
                                    .suggests((ctx, b) -> CommandSource.suggestMatching(friends, b))
                                    .executes(ctx -> {
                                        String nick = StringArgumentType.getString(ctx, "nick");
                                        boolean removed = friends.remove(nick.toLowerCase());
                                        saveFriends();
                                        ctx.getSource().sendFeedback(Text.literal(removed
                                                ? "§c[AutoMessage] " + nick + " удалён из друзей"
                                                : "§e[AutoMessage] " + nick + " не найден в списке"));
                                        return 1;
                                    })))
                    .then(ClientCommandManager.literal("list")
                            .executes(ctx -> {
                                ctx.getSource().sendFeedback(Text.literal(friends.isEmpty()
                                        ? "§e[AutoMessage] Список друзей пуст"
                                        : "§a[AutoMessage] Друзья: §f" + String.join(", ", friends)));
                                return 1;
                            })));
        });
    }

    private void loadFriends() {
        try {
            if (Files.exists(friendsFile)) {
                for (String line : Files.readAllLines(friendsFile)) {
                    String s = line.trim().toLowerCase();
                    if (!s.isEmpty()) friends.add(s);
                }
            }
        } catch (IOException ignored) {}
    }

    private void saveFriends() {
        try {
            Files.write(friendsFile, friends);
        } catch (IOException ignored) {}
    }

    // ===== Запасные источники здоровья =====

    private List<String> sidebarLines(Scoreboard sb) {
        List<String> lines = new ArrayList<>();
        try {
            ScoreboardObjective obj = sb.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
            if (obj == null) return lines;
            for (ScoreboardEntry e : sb.getScoreboardEntries(obj)) {
                Text line = Team.decorateName(sb.getScoreHolderTeam(e.owner()), e.name());
                lines.add(line.getString());
            }
        } catch (Throwable ignored) {}
        return lines;
    }

    private Map<String, Float> parseSidebar(List<String> lines) {
        Map<String, Float> map = new HashMap<>();
        for (String s : lines) {
            Matcher m = HP_LINE.matcher(s);
            while (m.find()) {
                try {
                    map.put(m.group(1).toLowerCase(), Float.parseFloat(m.group(2).replace(',', '.')));
                } catch (NumberFormatException ignored) {}
            }
        }
        return map;
    }

    private Float belowNameHealth(Scoreboard sb, AbstractClientPlayerEntity p) {
        try {
            ScoreboardObjective obj = sb.getObjectiveForSlot(ScoreboardDisplaySlot.BELOW_NAME);
            if (obj == null) return null;
            String title = obj.getDisplayName().getString().toLowerCase();
            boolean looksLikeHealth = title.contains("❤") || title.contains("♥") || title.contains("hp")
                    || title.contains("хп") || title.contains("health") || title.contains("здоров");
            if (!looksLikeHealth) return null;
            ReadableScoreboardScore score = sb.getScore(p, obj);
            if (score == null) return null;
            // Как в FixHP: берём число так, как его показывает сервер (с учётом формата)
            try {
                MutableText shown = ReadableScoreboardScore.getFormattedScore(
                        score, obj.getNumberFormatOr(StyledNumberFormat.EMPTY));
                Matcher m = NUMBER.matcher(shown.getString());
                if (m.find()) return Float.parseFloat(m.group().replace(',', '.'));
            } catch (Throwable ignored) {}
            return (float) score.getScore();
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ===== Основная логика =====
    private void onTick(MinecraftClient client) {
        if (client.player == null || client.world == null || client.getNetworkHandler() == null) {
            inDanger.clear();
            return;
        }

        while (toggleKey.wasPressed()) {
            enabled = !enabled;
            inDanger.clear();
            client.player.sendMessage(Text.literal("[AutoMessage by Sih] "
                    + (enabled ? "§aВКЛ" : "§cВЫКЛ")), true);
        }

        if (!enabled) return;

        Scoreboard sb = client.world.getScoreboard();
        Map<String, Float> sidebarHp = parseSidebar(sidebarLines(sb));

        boolean printDebug = debug && ++debugTicks >= DEBUG_INTERVAL_TICKS;
        if (printDebug) debugTicks = 0;

        long now = System.currentTimeMillis();
        double maxDistSq = RANGE * RANGE;

        for (AbstractClientPlayerEntity p : client.world.getPlayers()) {
            if (p == client.player) continue;

            String nick = p.getGameProfile().name();
            UUID id = p.getUuid();

            // Главный источник: getHealth(). Он плавно меняется и точнее боковой панели.
            // Запасные источники нужны, только если getHealth() показывает ровно 20+
            // (сервер скрывает здоровье или игрок полностью здоров).
            float real = p.getHealth();
            float hp = real;
            String source = "getHealth()";
            if (real >= 20.0f) {
                Float side = sidebarHp.get(nick.toLowerCase());
                Float below = belowNameHealth(sb, p);
                if (side != null) {
                    hp = side;
                    source = "боковая панель";
                } else if (below != null) {
                    hp = below;
                    source = "значение под ником";
                }
            }

            if (printDebug && client.player.squaredDistanceTo(p) <= maxDistSq) {
                client.player.sendMessage(Text.literal("§7[AM debug] " + nick + ": " + hp
                        + " (" + source + "), getHealth()=" + real
                        + ", под ником=" + belowNameHealth(sb, p)), false);
            }

            boolean low = p.isAlive() && hp > 0 && hp <= HP_THRESHOLD;

            if (!low) {
                inDanger.remove(id);
                continue;
            }

            if (inDanger.contains(id)) {
                if (printDebug) client.player.sendMessage(Text.literal("§8[AM debug] " + nick
                        + ": не пишу, уже писал в этой опасной зоне (жду, пока HP станет выше "
                        + HP_THRESHOLD + ")"), false);
                continue;
            }
            if (friends.contains(nick.toLowerCase())) {
                if (printDebug) client.player.sendMessage(Text.literal("§8[AM debug] " + nick
                        + ": не пишу, он в друзьях"), false);
                continue;
            }
            if (client.player.squaredDistanceTo(p) > maxDistSq) continue;

            Long last = lastSent.get(id);
            if (last != null && now - last < PLAYER_COOLDOWN_MS) {
                if (printDebug) client.player.sendMessage(Text.literal("§8[AM debug] " + nick
                        + ": не пишу, кулдаун ещё " + ((PLAYER_COOLDOWN_MS - (now - last)) / 1000 + 1) + " с"), false);
                continue;
            }

            sendTo(client, p, hp, source);
            inDanger.add(id);
            lastSent.put(id, now);
        }
    }

    private String nextPhrase() {
        if (deck.isEmpty()) {
            List<String> shuffled = new ArrayList<>(PHRASES);
            Collections.shuffle(shuffled, random);
            deck.addAll(shuffled);
        }
        return deck.poll();
    }

    private void sendTo(MinecraftClient client, AbstractClientPlayerEntity target, float hp, String source) {
        String nick = target.getGameProfile().name();
        String text = nick + ", " + nextPhrase();
        client.getNetworkHandler().sendChatMessage(text);
        if (debug) {
            client.player.sendMessage(Text.literal("§a[AM debug] отправлено (" + hp + " HP, "
                    + source + "): " + text), false);
        }
    }
}
