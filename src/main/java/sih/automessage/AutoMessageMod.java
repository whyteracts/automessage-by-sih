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
            "не позорься, кидай шар/элитры и свободен!",
            "кидай шар/элитры, рак, у тебя все равно нет шансов!",
            "кидай шар/элитры, кормушка, не тяни время!",
            "ты уже труп, просто кидай шар/элитры!",
            "кидай шар/элитры, нуб, и я сделаю вид, что ты боролся!",
            "кидай шар/элитры по хорошему, а то будет больно и унизительно!",
            "кидай шар/элитры, у тебя хп как у скилла, почти нет!",
            "кидай шар/элитры, слабак, я даже не вспотел!",
            "кидай шар/элитры, бездарь, на большее ты не способен!",
            "ты даже умереть красиво не умеешь, кидай шар/элитры, хоть так пригодишься!",
            "кидай шар/элитры, пинг у тебя хороший, а толку ноль!",
            "кидай шар/элитры, ты не воин, ты донор лута!",
            "кидай шар/элитры, не заставляй тратить на тебя вторую хилку!",
            "кидай шар/элитры, а то так и будешь ходить с пустым инвентарем и пустой головой!",
            "кидай шар/элитры, ты стал отличным уроком для всех нубов!",
            "кидай шар/элитры, и я позволю тебе умереть с достоинством!",
            "без шара и элитр ты просто ходячий килл для статистики, кидай!",
            "кидай шар/элитры, у тебя осталось два сердца и ни одной идеи!",
            "кидай шар/элитры, ты проиграл еще до первого удара!",
            "кидай шар/элитры, я даже мозг не включал!",
            "кидай шар/элитры, тотем есть, а победы нет!",
            "кидай шар/элитры, рак, ты же сам видишь исход!",
            "кидай шар/элитры, а потом иди плакать админу в личку!",
            "кидай шар/элитры, ты сегодня мой любимый донор!",
            "кидай шар/элитры, мне скучно, а ты еще не отдал лут!",
            "кидай шар/элитры, ты бегаешь так, будто тебе платят за поражения!",
            "кидай шар/элитры, сдавайся уже, твое ПВП это стыд!",
            "кидай шар/элитры, иначе я расскажу всем в чате, как ты сегодня играл!",
            "кидай шар/элитры, ты хуже бота с лагом!",
            "кидай шар/элитры, у тебя шансов столько же, сколько у меня сочувствия!",
            "кидай шар/элитры, пока я не заставил тебя смотреть повтор своего позора!",
            "кидай шар/элитры и передай всем, что тебя уделал лучший!",
            "кидай шар/элитры, у тебя не скилл, а недоразумение!",
            "кидай шар/элитры, твоя сила только в громком нике!",
            "кидай шар/элитры, так и быть, я не буду записывать это на видео!",
            "кидай шар/элитры, тебя уже можно лутать, но я даю шанс сдаться красиво!",
            "кидай шар/элитры, я уже вижу твой респавн!",
            "лучше отдай сам, чем я заберу и еще посмеюсь, кидай шар/элитры!",
            "кидай шар/элитры, зрителей нет, позориться можно спокойно!",
            "кидай шар/элитры, твои хилки кончились раньше твоей храбрости!",
            "кидай шар/элитры, или оставайся раком и дальше!",
            "кидай шар/элитры, мой кот ржет над твоей игрой!",
            "кидай шар/элитры, у тебя два сердца и один выход!",
            "кидай шар/элитры, ты хотел ПВП, ты его получил!",
            "кидай шар/элитры, мне даже жаль, что так быстро!",
            "кидай шар/элитры и считай это платой за урок!",
            "кидай шар/элитры, у тебя красивый скин, жаль, что руки не дотягивают!",
            "кидай шар/элитры, пока твой ник еще что то значит!",
            "кидай шар/элитры, ты такой слабый, что даже добивать жалко!",
            "сдавайся, нуб, и кидай шар/элитры, пока я добрый!",
            "кидай шар/элитры, тебя в этой драке вообще никто не ждал!",
            "кидай шар/элитры, ты тут чисто для массовки!",
            "кидай шар/элитры, лучше быть живым донором, чем мертвым рак!"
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
