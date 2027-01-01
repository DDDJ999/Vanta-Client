package dev.vanta;

import com.google.gson.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/** The player's own AI (Ollama), on this PC or in the house, for what Vanta's plain words don't cover. It can only answer, or pick from the things a player could say to Vanta. Nothing goes to the internet. */
final class Brain {
    private static final HttpClient WEB = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).version(HttpClient.Version.HTTP_1_1).build();
    /** The smaller ones first: the game needs the graphics card too. */
    private static final List<String> LIKED = List.of("qwen3.5:4b", "qwen3.5:9b", "qwen3.5:latest", "qwen3:8b", "qwen3:4b", "qwen2.5:7b", "llama3.1:8b", "qwen2.5-coder:7b", "deepseek-r1:8b", "qwen3:14b", "qwen2.5-coder:14b", "deepseek-r1:14b");
    static volatile String status = "not looked yet"; private static volatile String model = ""; private static volatile long looked; private static volatile boolean busy; static int asked;

    /** Only this PC or an address inside the house. */
    static URI base() {
        try { URI u = URI.create(Fighter.AI_URL.get().trim().replaceAll("/+$", "")); String h = u.getHost(); if (h == null || !"http".equals(u.getScheme()) || u.getUserInfo() != null) return null;
            if (h.equals("localhost") || h.equals("[::1]")) return u; if (!h.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return null; InetAddress a = InetAddress.getByName(h); return a.isLoopbackAddress() || a.isSiteLocalAddress() ? u : null;
        } catch (IllegalArgumentException | UnknownHostException e) { return null; }
    }
    static boolean on() { return Fighter.AI.get(); }

    /** Finds out whether it's there and which model to use. */
    static CompletableFuture<Boolean> look() {
        if (!on()) { status = "off"; return CompletableFuture.completedFuture(false); } URI u = base(); if (u == null) { status = "that address isn't on this PC or in your house"; return CompletableFuture.completedFuture(false); }
        if (System.currentTimeMillis() - looked < 30_000 && !model.isEmpty()) return CompletableFuture.completedFuture(true); looked = System.currentTimeMillis();
        return WEB.sendAsync(HttpRequest.newBuilder(u.resolve("/api/tags")).timeout(Duration.ofSeconds(5)).build(), HttpResponse.BodyHandlers.ofString()).thenApply(r -> {
            List<String> l = new ArrayList<>(); for (JsonElement e : JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonArray("models")) l.add(e.getAsJsonObject().get("name").getAsString());
            model = choose(l, Fighter.AI_MODEL.get().trim()); status = model.isEmpty() ? "Ollama runs, but has no model yet" : "ready, " + model; return !model.isEmpty();
        }).exceptionally(x -> { model = ""; status = "Ollama isn't running on this PC"; return false; });
    }
    static String choose(List<String> have, String want) {
        if (!want.isEmpty()) for (String s : have) if (s.equals(want) || s.equals(want + ":latest")) return s; for (String s : LIKED) if (have.contains(s)) return s;
        return have.stream().filter(s -> !s.contains("embed")).findFirst().orElse("");
    }

    private static final String RULES = """
        You are Vanta, a helper bot inside a modded Minecraft game. The player talks to you in chat. Turn what they want into commands from the list, or answer their question in one or two short plain sentences.
        Commands (replace the example things, keep the form): get me 20 pistons | make 3 stacks of torches | mine 32 diamonds | mine iron and gold | farm ender pearls | keep 64 steak in stock | where are my diamonds | how many iron ingots | sort the chests | come home | gear up | look for loot | harvest the crops | go to <waypoint> | find a village | what are you doing | pause | continue | stop
        Rules: use only these forms. Use English item names. Use no command when it's only a question. Several commands only when all of them get, make or keep things. Never invent facts about this game: when the notes below don't tell you, say you don't know.
        Asked why something went wrong or kept repeating: work it out from what happened in the notes, name the cause in plain words, and say what would help.""";
    private static JsonObject schema() { return JsonParser.parseString("{\"type\":\"object\",\"properties\":{\"commands\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}},\"answer\":{\"type\":\"string\"}},\"required\":[\"commands\",\"answer\"]}").getAsJsonObject(); }
    /** What it may know: how the player and the job are doing. No chat, names, addresses or files. */
    private static final java.util.regex.Pattern WHY = java.util.regex.Pattern.compile("(?i)\\b(why|loop\\w*|stuck|wrong|circles?|problem|happen\\w*|again)\\b");
    static String notes(LocalPlayer p) {
        StringBuilder b = new StringBuilder("Health " + (int) p.getHealth() + " of " + (int) p.getMaxHealth() + ", hunger " + p.getFoodData().getFoodLevel() + " of 20, food in the bag " + Gear.food(p) + ". ");
        b.append(Shift.on || Shift.busy() ? "Working: " + Shift.describe() + ". " : "Not working. ").append(Home.set() ? "Home is set, with " + Home.chests().size() + " chests. " : "No home is set yet. ");
        if (!Unstick.last.isEmpty()) b.append("Last time stuck because: ").append(Unstick.last).append(". "); if (BaritoneLink.onPause()) b.append("Baritone is paused. ");
        Map<String, Integer> bag = new LinkedHashMap<>(); for (ItemStack s : p.getInventory().items) if (!s.isEmpty()) bag.merge(Craft.name(s.getItem()), s.getCount(), Integer::sum); StringJoiner j = new StringJoiner(", "); bag.entrySet().stream().limit(24).forEach(e -> j.add(e.getValue() + " " + e.getKey())); return b + "In the bag: " + (bag.isEmpty() ? "nothing" : j) + ".";
    }
    private static JsonObject says(String who, String what) { JsonObject o = new JsonObject(); o.addProperty("role", who); o.addProperty("content", what); return o; }
    private static String body(String said, String notes, boolean think) {
        JsonObject o = new JsonObject(); o.addProperty("model", model); o.addProperty("stream", false); if (think) o.addProperty("think", false); o.addProperty("keep_alive", "3m"); o.add("format", schema());
        JsonObject opt = new JsonObject(); opt.addProperty("temperature", 0.2); opt.addProperty("num_predict", 300); opt.addProperty("num_ctx", 8192); o.add("options", opt); JsonArray m = new JsonArray(); m.add(says("system", RULES + "\nNotes: " + notes)); m.add(says("user", said)); o.add("messages", m); return o.toString();
    }
    private static final String PICK = "You help a bot that plays modded Minecraft by itself. It has a problem and its own fixes didn't work. Pick the one step from the list that most likely solves the cause, not just the symptom. Food comes before everything when health is low. Never repeat a step that was already tried. Answer with the step's id, and the reason in one short plain sentence.";
    private static final String SEE = "You watch a bot that plays modded Minecraft by itself, through pictures of what it sees. Judge only what's in the pictures. Digging a tunnel or a shaft is normal when it's mining. Say fine unless something is clearly wrong. Answer with one verdict, and what you see in one short plain sentence.";
    static String model() { return model; }
    private static volatile String checked = ""; private static volatile boolean sees;
    /** Can this model look at pictures? */
    private static CompletableFuture<Boolean> vision() {
        String m = model; if (m.equals(checked)) return CompletableFuture.completedFuture(sees); JsonObject o = new JsonObject(); o.addProperty("model", m);
        return WEB.sendAsync(HttpRequest.newBuilder(base().resolve("/api/show")).timeout(Duration.ofSeconds(8)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(o.toString())).build(), HttpResponse.BodyHandlers.ofString()).thenApply(r -> { boolean v = false; if (r.statusCode() == 200 && JsonParser.parseString(r.body()).getAsJsonObject().get("capabilities") instanceof JsonArray a) for (JsonElement e : a) v |= e.getAsString().equals("vision"); sees = v; checked = m; return v; }).exceptionally(x -> false);
    }
    /** One of these steps and why, or null when there's no AI to ask. It can't answer with anything else. Pictures only go along when the model can see them. */
    static CompletableFuture<String[]> pick(String problem, List<String> ids, List<byte[]> pics) { return choose(PICK, problem, ids, pics, false); }
    static CompletableFuture<String[]> see(String question, List<byte[]> pics, List<String> verdicts) { return choose(SEE, question, verdicts, pics, true); }
    private static CompletableFuture<String[]> choose(String rules, String text, List<String> ids, List<byte[]> pics, boolean must) {
        return look().thenCompose(yes -> yes ? pics.isEmpty() ? CompletableFuture.completedFuture(false) : vision() : CompletableFuture.completedFuture((Boolean) null)).thenCompose(v -> { if (v == null || must && !v) return CompletableFuture.completedFuture((String[]) null);
            JsonObject f = JsonParser.parseString("{\"type\":\"object\",\"properties\":{\"reason\":{\"type\":\"string\"},\"step\":{\"type\":\"string\"}},\"required\":[\"reason\",\"step\"]}").getAsJsonObject(); JsonArray e = new JsonArray(); ids.forEach(e::add); f.getAsJsonObject("properties").getAsJsonObject("step").add("enum", e);
            java.util.function.Function<Boolean, String> body = think -> { JsonObject o = JsonParser.parseString(body("", "", think)).getAsJsonObject(); o.add("format", f); JsonArray m = new JsonArray(); m.add(says("system", rules)); JsonObject u = says("user", v ? text : text.replaceAll("\n?\\[pictures: [^\\]]*\\]", "")); if (v) { JsonArray g = new JsonArray(); for (byte[] b : pics) g.add(Base64.getEncoder().encodeToString(b)); u.add("images", g); } m.add(u); o.add("messages", m); return o.toString(); };
            return post(body.apply(true)).thenCompose(r -> r.statusCode() == 400 ? post(body.apply(false)) : CompletableFuture.completedFuture(r)).thenApply(r -> { if (r.statusCode() != 200) throw new IllegalStateException("it answered with error " + r.statusCode()); return chosen(JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonObject("message").get("content").getAsString(), ids); }); });
    }
    static String[] chosen(String text, List<String> ids) {
        String t = text.replaceAll("(?s)<think>.*?</think>", "").trim(); int a = t.indexOf('{'), z = t.lastIndexOf('}'); if (a < 0 || z < a) return null;
        try { JsonObject o = JsonParser.parseString(t.substring(a, z + 1)).getAsJsonObject(); String s = o.get("step").getAsString().trim(); if (!ids.contains(s)) return null; String why = o.get("reason") instanceof JsonPrimitive q ? q.getAsString().replaceAll("[\\p{Cntrl}\u00a7]+", " ").trim() : ""; return new String[]{s, why.length() > 160 ? why.substring(0, 160) + "..." : why}; } catch (JsonParseException | IllegalStateException | NullPointerException | UnsupportedOperationException e) { return null; }
    }
    private static CompletableFuture<HttpResponse<String>> post(String body) { return WEB.sendAsync(HttpRequest.newBuilder(base().resolve("/api/chat")).timeout(Duration.ofSeconds(90)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(), HttpResponse.BodyHandlers.ofString()); }

    /** Thinks about it next to the game and comes back in chat. other: what to say when there's no AI to ask. */
    static void ask(LocalPlayer p, String said, String other) {
        if (busy) { Fighter.say("I'm still thinking about the last thing you asked."); return; } busy = true; String words = said.length() > 400 ? said.substring(0, 400) : said, notes = notes(p) + (WHY.matcher(words).find() ? " " + Loops.story(p, 16) : ""); var level = p.level(); Minecraft mc = Minecraft.getInstance();
        look().thenCompose(yes -> { if (!yes) return CompletableFuture.completedFuture((String) null); mc.execute(() -> Fighter.say("Let me think.")); asked++;
            return post(body(words, notes, true)).thenCompose(r -> r.statusCode() == 400 ? post(body(words, notes, false)) : CompletableFuture.completedFuture(r)).thenApply(r -> { if (r.statusCode() != 200) throw new IllegalStateException("it answered with error " + r.statusCode()); return JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonObject("message").get("content").getAsString(); }); })
            .whenComplete((text, x) -> mc.execute(() -> { busy = false; if (mc.player == null || mc.level != level) return;
                if (x != null) { looked = 0; RunLog.add("The local AI didn't answer: " + x); Fighter.say("My AI didn't answer in time. " + other); return; } if (text == null) { Fighter.say(other); return; }
                try { Fighter.say(act(mc.player, text, other, Talk.question(words) || words.trim().split("\\s+").length < 2)); } catch (RuntimeException | LinkageError e) { Report.crashed(e); Fighter.say(other); } }));
    }
    private static final java.util.regex.Pattern MANY = java.util.regex.Pattern.compile("^(?:get|make|craft|keep|bring|cook)\\b.*"), MAY = java.util.regex.Pattern.compile("^(?:get|make|craft|keep|bring|cook|mine|farm|hunt|where|how many|sort|come home|gear up|look for loot|harvest|go to|find|what are you doing|pause|continue|stop)\\b.*");
    /** Does what came back, as if the player had said it, but only the harmless kinds of things. */
    static String act(LocalPlayer p, String text, String other) { return act(p, text, other, false); }
    private static final java.util.regex.Pattern ASKS = java.util.regex.Pattern.compile("^(?:where|how many|what are you doing)\\b.*");
    /** asked: it was only a question, so nothing may start and no setting may change, whatever the AI makes of it */
    static String act(LocalPlayer p, String text, String other, boolean asked) {
        String t = text.replaceAll("(?s)<think>.*?</think>", "").trim(); int a = t.indexOf('{'), z = t.lastIndexOf('}'); if (a < 0 || z < a) return other; JsonObject o; try { o = JsonParser.parseString(t.substring(a, z + 1)).getAsJsonObject(); } catch (JsonParseException | IllegalStateException e) { return other; }
        List<String> l = new ArrayList<>(); if (o.get("commands") instanceof JsonArray c) for (JsonElement e : c) if (e.isJsonPrimitive()) { String s = e.getAsString().trim().toLowerCase(Locale.ROOT); if (s.length() < 120 && (asked ? ASKS : MAY).matcher(s).matches()) l.add(s); }
        if (l.size() > 1 && !l.stream().allMatch(s -> MANY.matcher(s).matches())) l = l.subList(0, 1); if (l.size() > 5) l = l.subList(0, 5);
        String said = o.get("answer") instanceof JsonPrimitive q ? q.getAsString().replaceAll("[\\p{Cntrl}\u00a7]+", " ").trim() : ""; if (said.length() > 300) said = said.substring(0, 300) + "..."; if (l.isEmpty()) return said.isEmpty() ? other : said;
        StringBuilder b = new StringBuilder(); for (String s : l) { RunLog.add("The local AI understood: " + s); b.append(b.isEmpty() ? "" : " ").append(Talk.hear(p, s)); } return b.toString();
    }
}
