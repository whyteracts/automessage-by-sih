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
    private static final long PLAYER_COOLDOWN_MS = 30_000;   // одному игроку не чаще раза в 30 сек
    private static final int DEBUG_INTERVAL_TICKS = 40;      // как часто писать диагностику

    // Строка боковой панели вида "ник: 2 хп"
    private static final Pattern HP_LINE = Pattern.compile(
            "([A-Za-z0-9_]{3,16})\\s*[:\\-]\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:хп|hp|xp|❤|♥)",
            Pattern.CASE_INSENSITIVE);

    // ===== Фразы =====
    private static final List<String> PHRASES = List.of(
            "кидай шар/элитры = отпускаю!",
            "кидай шар/элитры или яйца кусаю!",
            "кидай шар/элитры или кота на тебя натравлю!",
            "кидай шар/элитры, у меня как раз пустой слот в инвентаре!",
            "кидай шар/элитры, на спавне их всё равно отберут!",
            "кидай шар/элитры, тотема у тебя нет, я проверил!",
            "кидай шар/элитры, у меня в руках меч, у тебя два сердечка. Решай!",
            "кидай шар/элитры, пожалуйста! Я пока ещё вежливо прошу!",
            "кидай шар/элитры, скидка действует только 5 секунд!",
            "кидай шар/элитры, это самый выгодный обмен в твоей жизни!",
            "кидай шар/элитры, потом будет дороже!",
            "кидай шар/элитры, и разойдёмся красиво, как два нуба на спавне!",
            "кидай шар/элитры или будешь рак до конца сезона!",
            "кидай шар/элитры, и я скажу, что это ты победил!",
            "кидай шар/элитры, и мы оба сделаем вид, что этого не было!",
            "кидай шар/элитры, я записал: ты хороший человек!",
            "кидай шар/элитры, я принимаю оплату только красивыми предметами!",
            "кидай шар/элитры или мой кот наденет твой скин!",
            "кидай шар/элитры, а то начну считать твои сердечки вслух: раз, два... всё!",
            "кидай шар/элитры, пока криппер не вмешался в переговоры!",
            "кидай шар/элитры, моя кирка уже нервничает!",
            "кидай шар/элитры или напишу в чат, что ты снова забыл поесть!",
            "кидай шар/элитры, у тебя красивый ник, жалко будет стирать с карты!",
            "кидай шар/элитры, ты же не хочешь стать мемом этого сервера?",
            "кидай шар/элитры, и я поставлю тебе лайк!",
            "кидай шар/элитры, сердечки не бесконечные, в отличие от моего терпения!",
            "кидай шар/элитры или присоединяйся к клубу «Я рак»!",
            "кидай шар/элитры, я сегодня добрый, но завтра могу быть другим!",
            "кидай шар/элитры, у меня акция: один шар = одна жизнь!",
            "кидай шар/элитры, пока эндермен не забрал блок из-под ног!",
            "кидай шар/элитры, а то я начну играть в ПВП по-настоящему!",
            "кидай шар/элитры, мой кот уже точит когти!",
            "кидай шар/элитры, и получишь бесплатный урок тактики!",
            "кидай шар/элитры, я принимаю только наличные, то есть шары!",
            "кидай шар/элитры, а то расскажу всем, что ты ел сырую курицу!",
            "кидай шар/элитры, торопись, у тебя осталось сердечек на два чиха!",
            "кидай шар/элитры, и я забуду твой ник. Ну, почти!",
            "кидай шар/элитры, иначе я начну петь в войс-чате!",
            "кидай шар/элитры, счётчик сердечек уже тикает!",
            "кидай шар/элитры, ну не позорь ник, сдавайся красиво!",
            "кидай шар/элитры, это не грабёж, это добровольный донат!",
            "кидай шар/элитры, и я лично провожу тебя до респавна!"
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
            return score == null ? null : (float) score.getScore();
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
                        + " (" + source + "), getHealth()=" + real), false);
            }

            boolean low = p.isAlive() && hp > 0 && hp <= HP_THRESHOLD;

            if (!low) {
                inDanger.remove(id);
                continue;
            }

            if (inDanger.contains(id)) continue;
            if (friends.contains(nick.toLowerCase())) continue;
            if (client.player.squaredDistanceTo(p) > maxDistSq) continue;

            Long last = lastSent.get(id);
            if (last != null && now - last < PLAYER_COOLDOWN_MS) continue;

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
