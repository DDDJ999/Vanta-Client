package dev.vanta;

import java.util.*;
import java.util.regex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;

/** Plain words in chat: "vanta get me 20 pistons". Nothing of it reaches the server, and it needs no AI. */
final class Talk {
    private static final Pattern CALL = Pattern.compile("^\\s*(?:hey |ok |okay |yo )?vanta\\b[\\s,:!.]*(.*)$", Pattern.CASE_INSENSITIVE);
    /** A line typed into chat. True when it was meant for Vanta, and then it must not be sent. */
    static boolean typed(String line) {
        Matcher m = CALL.matcher(line); if (!m.matches()) return false; var p = Minecraft.getInstance().player; if (p == null) return false;
        p.displayClientMessage(net.minecraft.network.chat.Component.literal("You: " + line.trim()).withStyle(net.minecraft.ChatFormatting.GRAY), false);
        try { answer(p, m.group(1)); } catch (RuntimeException | LinkageError x) { Report.crashed(x); Fighter.say("That went wrong on my side. It's in the report."); } return true;
    }
    /** Its own words first, they're quick and sure. Only what they don't cover goes to the player's own AI. */
    private static void answer(LocalPlayer p, String said) {
        Matcher m = Pattern.compile("(?i)^(?:ask|think about)[\\s,:]+(.+)$").matcher(said.trim()); if (Brain.on() && m.matches()) { Brain.ask(p, m.group(1), "There's no local AI to ask: " + Brain.status + "."); return; }
        String r = hear(p, said); if (Brain.on() && (r.startsWith("I didn't get that") || r.startsWith("I don't know anything called"))) Brain.ask(p, said, r); else Fighter.say(r);
    }
    static final String HELP = "Try: get me 20 pistons, make 3 stacks of torches, mine 32 diamonds, farm ender pearls, keep 64 steak in stock, where are my diamonds, how many iron ingots, sort the chests, come home, build me a house, move base, what are you doing, stop.";

    // ---------------------------------------------------------------- numbers

    private static final Map<String, Integer> WORDS = Map.ofEntries(Map.entry("a", 1), Map.entry("an", 1), Map.entry("one", 1), Map.entry("two", 2), Map.entry("three", 3), Map.entry("four", 4), Map.entry("five", 5), Map.entry("six", 6), Map.entry("seven", 7), Map.entry("eight", 8), Map.entry("nine", 9), Map.entry("ten", 10), Map.entry("twelve", 12), Map.entry("dozen", 12), Map.entry("twenty", 20), Map.entry("fifty", 50), Map.entry("hundred", 100), Map.entry("some", 0), Map.entry("couple", 2));
    /** How many, and what's left of the words. n is 0 when no number was said, -1 when it makes no sense. */
    record Amount(int n, boolean stacks, String rest) { int of(Item i, int usual) { long v = n <= 0 ? usual : stacks ? (long) n * new ItemStack(i).getMaxStackSize() / 2 : n; return (int) Math.min(MOST, v); } }
    static final int MOST = 6400;
    static Amount amount(String s) {
        s = s.trim(); if (s.matches("(?:.* )?[-\u2212]\\d.*|\\d+(?:\\.\\d+|e\\d+) .*")) return new Amount(-1, false, s.replaceFirst("[-\u2212]?[\\d.]+(?:e\\d+)? *", "").trim()); int half = -1; Matcher m = Pattern.compile("^(?:(half a|half) stacks?|(\\d{1,9}|[a-z]+)? ?(?:full |whole )?stacks?)(?: of)? (.+)$").matcher(s);
        if (m.matches()) { if (m.group(1) != null) half = 1; else { Integer v = m.group(2) == null ? Integer.valueOf(1) : number(m.group(2)); if (v != null) half = (int) Math.min(1_000_000, v * 2L); } if (half >= 0) return new Amount(half == 0 ? -1 : half, true, m.group(3).trim()); }
        m = Pattern.compile("^(?:a )?(?:x)?(\\d{1,9})x? +(?:more )?(?:of )?(.+)$").matcher(s); if (m.matches()) return new Amount(Integer.parseInt(m.group(1)) == 0 ? -1 : Integer.parseInt(m.group(1)), false, m.group(2).trim());
        m = Pattern.compile("^(.+?) +x?(\\d{1,9})x?$").matcher(s); if (m.matches()) return new Amount(Integer.parseInt(m.group(2)) == 0 ? -1 : Integer.parseInt(m.group(2)), false, m.group(1).trim());
        m = Pattern.compile("^(?:a )?([a-z]+)(?: more)?(?: of)? (.+)$").matcher(s); if (m.matches() && WORDS.containsKey(m.group(1))) return new Amount(WORDS.get(m.group(1)), false, m.group(2).trim());
        return new Amount(0, false, s);
    }
    private static Integer number(String w) { try { return Integer.valueOf(w); } catch (NumberFormatException e) { return WORDS.get(w); } }

    // ---------------------------------------------------------------- names

    private static final Map<String, String> ALSO = Map.ofEntries(Map.entry("steak", "cooked_beef"), Map.entry("wood", "oak_log"), Map.entry("log", "oak_log"), Map.entry("tree", "oak_log"), Map.entry("plank", "oak_planks"), Map.entry("iron", "iron_ingot"), Map.entry("gold", "gold_ingot"), Map.entry("copper", "copper_ingot"), Map.entry("netherite", "netherite_ingot"), Map.entry("cobble", "cobblestone"), Map.entry("lapis", "lapis_lazuli"), Map.entry("quartz", "quartz"), Map.entry("totem", "totem_of_undying"), Map.entry("pearl", "ender_pearl"), Map.entry("slime", "slime_ball"), Map.entry("pork", "porkchop"), Map.entry("crafting bench", "crafting_table"), Map.entry("workbench", "crafting_table"), Map.entry("glowstone", "glowstone"), Map.entry("bed", "white_bed"), Map.entry("seed", "wheat_seeds"), Map.entry("nether star", "nether_star"));
    /** Small letters, no signs, every word in the singular */
    static String plain(String s) { StringJoiner j = new StringJoiner(" "); for (String w : s.toLowerCase(Locale.ROOT).replaceAll("['’]s\\b", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim().split(" ")) if (!w.isEmpty()) j.add(one(w)); return j.toString(); }
    private static String one(String w) { if (w.length() < 4 || w.endsWith("ss") || w.endsWith("us") || w.endsWith("is") || w.equals("lapis")) return w; if (w.endsWith("ies") && w.length() > 4) return w.substring(0, w.length() - 3) + "y"; if (w.endsWith("ches") || w.endsWith("shes") || w.endsWith("sses") || w.endsWith("xes")) return w.substring(0, w.length() - 2); if (w.endsWith("aves")) return w.substring(0, w.length() - 3) + "f"; return w.endsWith("s") ? w.substring(0, w.length() - 1) : w; }
    private static Map<String, List<Item>> names; private static Object language;
    private static Map<String, List<Item>> names() {
        Object now = net.minecraft.locale.Language.getInstance(); if (names != null && language == now) return names; Map<String, List<Item>> m = new HashMap<>();
        for (Item i : BuiltInRegistries.ITEM) if (i != Items.AIR) { String id = plain(BuiltInRegistries.ITEM.getKey(i).getPath()), n = plain(Craft.name(i)); if (!n.isEmpty()) m.computeIfAbsent(n, k -> new ArrayList<>()).add(i); if (!id.equals(n)) m.computeIfAbsent(id, k -> new ArrayList<>()).add(i); }
        language = now; return names = m;
    }
    private static boolean vanilla(Item i) { return BuiltInRegistries.ITEM.getKey(i).getNamespace().equals("minecraft"); }
    private static Item best(Collection<Item> l) { return l.stream().distinct().min(Comparator.comparingInt((Item i) -> vanilla(i) ? 0 : 1).thenComparingInt(i -> Craft.stock(i) > 0 ? 0 : 1).thenComparingInt(i -> Craft.makes(i) || Craft.canGet(i) ? 0 : 1).thenComparingInt(i -> Craft.name(i).length()).thenComparing(i -> BuiltInRegistries.ITEM.getKey(i).toString())).orElse(null); }
    /** Which item is meant. sure is false when it's only a guess from a typo or a part of the name. */
    record Found(Item item, boolean sure, List<Item> close) {}
    static Found find(String words) {
        String raw = words.trim().toLowerCase(Locale.ROOT); if (raw.indexOf(':') > 0) { ResourceLocation r = ResourceLocation.tryParse(raw); if (r != null && BuiltInRegistries.ITEM.containsKey(r)) return new Found(BuiltInRegistries.ITEM.get(r), true, List.of()); }
        String q = plain(words); for (String s : new String[]{"the ", "my ", "our ", "any ", "of ", "more "}) if (q.startsWith(s)) q = q.substring(s.length()); if (q.isEmpty()) return new Found(null, false, List.of());
        if (q.endsWith(" pick")) q += "axe"; if (ALSO.containsKey(q)) return new Found(BuiltInRegistries.ITEM.get(ResourceLocation.parse(ALSO.get(q))), true, List.of());
        var all = names(); if (all.containsKey(q)) return new Found(best(all.get(q)), true, List.of());
        // every word is in it, the shortest name first
        List<String> w = List.of(q.split(" ")); List<String> hits = new ArrayList<>(); for (String n : all.keySet()) if (List.of(n.split(" ")).containsAll(w)) hits.add(n);
        if (!hits.isEmpty()) { int least = hits.stream().mapToInt(n -> n.split(" ").length).min().getAsInt(); Set<Item> l = new LinkedHashSet<>(); hits.stream().filter(n -> n.split(" ").length == least).sorted().forEach(n -> l.addAll(all.get(n))); Item b = best(l); return new Found(b, l.size() == 1, l.stream().filter(i -> i != b).limit(3).toList()); }
        if (q.contains(" of ")) return find(q.replace(" of ", " "));
        // a typo or two
        int most = q.length() < 5 ? 1 : q.length() < 9 ? 2 : 3, got = 99; List<Item> l = new ArrayList<>(); for (var e : all.entrySet()) { if (Math.abs(e.getKey().length() - q.length()) > most) continue; int d = off(q, e.getKey(), most); if (d > most) continue; if (d < got) { got = d; l.clear(); } if (d == got) l.addAll(e.getValue()); }
        for (var e : ALSO.entrySet()) if (off(q, e.getKey(), most) < Math.min(got, most + 1)) { got = off(q, e.getKey(), most); l.clear(); l.add(BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getValue()))); }
        if (l.isEmpty()) return new Found(null, false, List.of()); Item b = best(l); return new Found(b, false, l.stream().distinct().filter(i -> i != b).limit(3).toList());
    }
    /** Letters that differ; more than most counts as most + 1. */
    static int off(String a, String b, int most) {
        int[][] d = new int[a.length() + 1][b.length() + 1]; for (int i = 0; i <= a.length(); i++) { int low = 99; for (int j = 0; j <= b.length(); j++) { if (i == 0 || j == 0) d[i][j] = i + j; else { d[i][j] = Math.min(Math.min(d[i - 1][j], d[i][j - 1]) + 1, d[i - 1][j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1)); if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1); } low = Math.min(low, d[i][j]); } if (low > most) return most + 1; }
        return d[a.length()][b.length()];
    }
    static EntityType<?> mob(String words) { String q = plain(words); if (q.equals("wither skeleton")) return EntityType.WITHER_SKELETON; EntityType<?> hit = null; for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) { ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(t); if ((plain(id.getPath()).equals(q) || plain(t.getDescription().getString()).equals(q)) && net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(t) && t != EntityType.PLAYER && (hit == null || id.getNamespace().equals("minecraft"))) hit = t; } return hit; }

    // ---------------------------------------------------------------- what to do

    private static Matcher is(String s, String re) { Matcher m = Pattern.compile("^(?:" + re + ")$").matcher(s); return m.matches() ? m : null; }
    static String unknown(String what, Found f) { return "I don't know anything called \"" + what + "\" in this pack. Check the spelling, or look it up on the Craft page."; }
    private static String more(Found f) { return f.sure || f.close.isEmpty() ? "" : " If you meant " + String.join(" or ", f.close.stream().map(Craft::name).distinct().toList()) + ", say stop and use the full name."; }

    /** Which of the other accounts said it, or null when the player did */
    static String from;
    /** Does what the words say and gives the answer. */
    static String hear(LocalPlayer p, String said) {
        if (said.trim().toLowerCase(Locale.ROOT).matches("(?:again|once more|one more time|(?:do|say) (?:it|that|the same)(?: thing)? again|repeat(?: that)?|same again)[.!]*")) { if (before.isEmpty()) return "You haven't asked me for anything yet."; return "Again: " + before + ". " + heard(p, before); }
        String r = heard(p, said); if (!r.startsWith("I didn't get that") && !r.startsWith("I don't know anything called") && !question(said) && !said.trim().toLowerCase(Locale.ROOT).matches("(?:stop|pause|wait|continue|resume|help|status|hi|hello)\\b.*")) before = said.trim(); return r;
    }
    /** The last order, for "again" */
    private static String before = "";
    private static String heard(LocalPlayer p, String said) {
        String s = said.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[.!?,]+(\\s|$)", " ").replaceAll("\\s+", " ").trim();
        for (String old = null; !s.equals(old); ) { old = s; s = s.replaceFirst("^(?:please|pls|plz|can you|could you|would you|will you|go and|go ahead and|i want you to|i need you to|now|just|hey|ok|okay) ", "").replaceFirst(" (?:please|pls|plz|for me|now|thanks|thank you|asap|real quick)$", ""); }
        if (s.isEmpty() || is(s, "help|hi|hello|what can you do|commands") != null) return HELP;
        // for the other one
        Matcher m = is(s, "(?:tell|ask|have|get|make) (the other (?:one|bot|account|guy)|[a-z0-9_]{3,16}) to (.+)"); if (m != null) { String who = m.group(1); boolean other = who.startsWith("the other"); var mates = Team.mates.stream().filter(x -> other || x.name().equalsIgnoreCase(who)).toList();
            if (mates.isEmpty()) return other ? "Nobody else on this PC runs Vanta on this server right now." : "I don't see " + who + " on this server with Vanta."; for (var x : mates) Team.send(x.name(), "say " + m.group(2)); return "Told " + String.join(" and ", mates.stream().map(x -> x.name()).toList()) + ": " + m.group(2) + "."; }
        m = is(s, "(?:both|everyone|both of you|all of you|everybody),? (.+)"); if (m != null) { for (var x : Team.mates) Team.send(x.name(), "say " + m.group(1)); return hear(p, m.group(1)); }
        // stop, wait, go on
        if (is(s, "stop|stop it|stop that|stop everything|stop working|cancel|cancel (?:it|that)|quit|never ?mind|enough") != null) { boolean on = Starter.busy() || Memo.waiting() || Routine.running || Build.until > 0 || Shift.on || Shift.busy() || Trip.on() || BaritoneLink.working() || Fighter.guarding(); if (!on) return "I'm not doing anything."; Fighter.halt(); return "OK."; }
        if (is(s, "pause|wait|hold on|hold up|wait here|stay|stay here|freeze") != null) { if (!Shift.on) return "I'm not working right now."; if (Fighter.held) return "I'm already waiting. Say continue."; Fighter.hold(); return "Waiting. Say continue when I should go on."; }
        if (!Fighter.held && is(s, "(?:continue|resume|go on|carry on|keep going|keep building|finish)(?: with)?(?: building)?(?: this| that| the| my)?(?: one| house| building| build)?") != null) { Build.Saved b = is(s, ".*(?:house|build|building|this|that|this one|that one)") != null ? Build.pick(p) : Build.looked(p); if (b != null) return Build.goOn(p, b); }
        if (is(s, "continue|resume|go on|carry on|keep going|keep working|unpause|start again|go") != null) { if (Fighter.held) { Fighter.hold(); return "Going on."; } if (Shift.on) return "I'm on it already: " + Shift.describe() + "."; Shift.resumeLast(); return Shift.on ? "Going on where I stopped." : "I couldn't go on."; }
        m = is(s, "(?:move|bring|get|carry) .*?from (-?\\d+) (-?\\d+) (-?\\d+)"); if (m != null) { String no = Move.from(p, new BlockPos(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))), s.contains("valuable")); return no == null ? "OK." : no; }
        m = is(s, "(?:move|bring|carry)(?: the| my| our)?(?: whole| old)? (?:base|house|home|stuff|everything|all|valuables)(?: and (?:go|everything))?(?: here| over here| over)?|move (?:in )?here|move in"); if (m != null) { String no = Move.start(p, s.contains("valuable")); return no == null ? "OK." : no; }
        if (is(s, "(?:finish|go on with|continue)(?: the)? (?:move|moving)") != null) { String no = Move.go(p); return no == null ? "Going on with the move." : no; }
        m = is(s, "(?:build|make|start|begin|dig)(?: me| us)?(?: an?| the| my| our)? (?:mega ?base|big base|grid base)(.*)"); if (m != null) { Boolean deep = m.group(1).matches(".*(?:underground|below|under).*") ? Boolean.TRUE : m.group(1).matches(".*(?:above|surface|on top|outside).*") ? Boolean.FALSE : null; return Mega.add(p, "storage", null, deep); }
        if (is(s, "(?:expand|extend|grow|enlarge)(?: the| my| our)? ?(?:mega ?)?(?:base|storage)?|(?:more|add more|we need more|i need more) storage") != null) return Mega.add(p, "storage", null, null);
        m = is(s, "(?:build|make|add|dig)(?: me| us)?(?: an?| another| one more| the)?(?: new)? (storage|chest|work|workshop|crafting|furnace|smelting|machine|machines|empty)(?: ?(?:room|hall|wing|shop))(?: (?:to|in|for|at) .*base)?"); if (m == null) m = is(s, "add(?: an?| another)?(?: new)? (workshop|machines)"); if (m != null) return Mega.add(p, switch (m.group(1)) { case "storage", "chest" -> "storage"; case "machine", "machines", "empty" -> "machines"; default -> "workshop"; }, null, null);
        if (is(s, "(?:the |my |our )?mega ?base(?: status)?|(?:how is|how's|hows)(?: the| my| our)? mega ?base|how full (?:are|is)(?: the| my| our)? (?:chests?|storage|base)") != null) return Mega.status();
        m = is(s, "(?:build|make|put up)(?: me| us)?(?: an?| the| my| our)?(?: starter| first| new)? (.+)"); if (m != null) { Houses.House h = is(m.group(1), "house|base|home") != null ? Houses.find("Basic house") : m.group(1).length() > 3 && s.startsWith("build") ? Houses.find(m.group(1)) : null; if (h != null) return Houses.start(p, h); }
        if (is(s, "(?:start (?:from nothing|from scratch|fresh)|(?:set up|make|build)(?: me)?(?: a| my| our)?(?: new| first| starter)? (?:home|base|camp)|new world|get (?:me |us )?started)") != null) return Starter.start(p);
        if (is(s, "(?:claim|collect|get|redeem|take|grab|pick up|turn in)(?: me)?(?: all)?(?: of)?(?: the| my| our)?(?: finished| completed| done)? ?quests?(?: book)?(?: rewards?| loot| items?)?|(?:claim|collect|redeem|get)(?: all)?(?: the| my| our)? rewards?") != null) { String no = Quests.start(p); return no == null ? "Collecting your quest rewards." : no; }
        if (is(s, "(?:empty|dump|unload|clear|clean)(?: out)? (?:the |my |your )?(?:backpack|back pack|pack)(?: .*)?") != null) { Shift.dump(); return "OK."; }
        if (is(s, "(?:come|go|get|head|run)(?: back)? home|home|come back|go back|go unload|unload|empty your bag") != null) { Shift.comeHome(); return "OK."; }
        if (is(s, "(?:protect|guard|defend|watch(?: over)?|keep) (?:me|us)(?: safe)?(?: while.*)?|(?:i'm |im |i am )?(?:going )?(?:afk|brb|away)") != null) { if (!Trip.protect) Trip.protect(p); return "OK."; }
        if (is(s, "(?:make |save |write |send |give me )?(?:a |the )?(?:bug )?report") != null) { Fighter.report(); return "The away report is on the Log page, or ask: what happened."; }
        if (is(s, "(?:show |open )?(?:me )?(?:the |your )?logs?") != null) { Fighter.openMenu("log"); return "Here's the log."; }
        if (is(s, "(?:light(?: up)?|torch(?: up)?|spawn ?proof|put (?:up )?(?:torches|lights)(?: around| in| at)?|make (?:it )?safe)(?: the| my| our)?(?: whole)?(?: base| home| house| area| place| here)?(?: around)?(?: here)?(?: up)?(?: with torches)?") != null) return Lights.start(p, 32);
        m = is(s, "(?:follow|come (?:along )?with|stay with|go with|escort|guard|protect) ([a-z0-9_]{2,16})"); if (m != null) { String n = m.group(1); if (!n.matches("me|us|base|home|house")) return Pal.start(p, n); if (!n.matches("me|us")) return "Your base is protected already: I never dig in there. Say protect me, and I watch over you."; if (from != null) return Pal.start(p, from); if (Team.mates.isEmpty()) return "Nobody else on this PC runs Vanta on this server. Say it with a name on the other account: follow " + p.getGameProfile().getName() + "."; for (var x : Team.mates) Team.send(x.name(), "say follow me"); return "Told " + String.join(" and ", Team.mates.stream().map(x -> x.name()).toList()) + " to come along with you."; }
        if (is(s, "(?:get|fetch|grab|pick up|collect|find|go (?:back )?(?:and )?(?:get|for))(?: me)? (?:my|our|the) (?:stuff|things|items|gear|loot|grave|corpse|body)(?: back)?|(?:go|take me) (?:back )?to (?:where i died|my (?:grave|death|body|corpse))") != null) return Handy.fetch(p);
        m = is(s, "save (?:this |my )?(?:loadout|set|gear|kit)(?: as)? (.+)|save (?:this|it) as (.+)"); if (m != null) return Sets.save(p, m.group(1) != null ? m.group(1) : m.group(2));
        m = is(s, "(?:get|equip|load|use|give me|switch to|put on|gear up for|i want)(?: me)?(?: the| my)? (.+?)(?: (loadout|set|kit|gear))?"); if (m != null && !Sets.list().isEmpty()) { Sets.Set_ k = Sets.find(m.group(1)); if (k != null && (m.group(2) != null || k.name().equalsIgnoreCase(m.group(1)))) return Sets.get(p, k); }
        if (is(s, "(?:base|storage|chest) (?:overview|report|stats|summary)|(?:how is|how's|hows)(?: the| my| our)? base(?: doing)?|what(?:'s| is|s) (?:running (?:low|out)|low)|what am i (?:running )?(?:low|out)(?: on| of)?|am i (?:low|running low|running out)(?: on| of)?(?: anything)?") != null) return Ledger.tell();
        // questions
        m = is(s, "(?:(?:how (?:do|can|would|should|could|to|does)|how's|hows)(?: (?:i|you|we|one|it))?(?: get)?(?: to)? (?:make|craft|build|get|smelt|cook)|(?:what(?:'s| is|s)? )?(?:the )?(?:recipe|ingredients|materials) (?:for|of|to make)|what (?:do|does) (?:i|you|we|it) (?:need|take) (?:for|to (?:make|craft|build|get))|what(?:'s| is|s) (?:needed|in|needed for|needed to make))(?: an?| the| some| my)? (.+)"); if (m != null) return recipe(p, m.group(1));
        if (is(s, "status|what are you (?:doing|up to)|what's up|whats up|what you doing|what are you working on|how is it going|how's it going|hows it going|progress") != null) return !Shift.on && !Shift.busy() ? "Nothing right now. " + HELP : "I'm " + Shift.describe() + "." + (Craft.line(p).isEmpty() || !Shift.craft ? "" : " So far: " + Craft.line(p) + ".") + (Eta.line().isEmpty() ? "" : " " + Eta.line() + ".");
        if (is(s, "how long.*|when (?:are|will) you.*|eta") != null) return Eta.line().isEmpty() ? Shift.on ? "I can't tell yet." : "I'm not working right now." : Eta.line() + ".";
        m = is(s, "(?:how many|how much) (.+?)(?: (?:do|have|are|is|did|left|in|i|we|there).*)?|count (.+)|do (?:i|we) have (?:any |enough )?(.+)|where(?:'s| is| are|s)? (?:my |the |all my |all the |our )?(.+?)(?: at)?|find my (.+)"); if (m != null) for (int g = 1; g <= 5; g++) if (m.group(g) != null) return where(p, m.group(g));
        if (is(s, "(?:start |do |run )?(?:the |my |your )?(?:daily )?routine|start your day") != null) return Routine.start();
        if (is(s, "(?:(?:away|night) report|what happened|what did (?:you|i) (?:do|miss|get)|what have you (?:done|got|been doing)|how did it go|night report)(?: .*)?") != null) { Night.open(); return Night.now.empty() ? "Not much yet." : Night.line() + "."; }
        if (is(s, "(?:the )?(?:job )?board|jobs|what jobs are there|colony") != null) return Colony.status();
        m = is(s, "(?:post|put|add) (.+?)(?: (?:on|to) the (?:job )?board)?"); if (m != null && Colony.on()) { Amount a = amount(m.group(1)); Found f = find(a.rest); return f.item == null ? unknown(a.rest, f) : a.n < 0 ? "How many?" : Colony.post(f.item, a.of(f.item, 1)); }
        m = is(s, "(?:my |the |new |set (?:a |my |the )?)?goal(?: is| to| :)?(?: (?:get|make|craft))?(?: me)? (.+)"); if (m != null) { List<Goal.Want> w = new ArrayList<>(Goal.gear(m.group(1))); if (w.isEmpty()) for (String x : m.group(1).split(" and |, ")) { Amount a = amount(x); Found f = find(a.rest); if (f.item == null) return unknown(a.rest, f); w.add(new Goal.Want(f.item, a.of(f.item, 1))); } String r = Goal.set(w); Goal.start(); return r; }
        if (is(s, "goal|(?:work on |start |how is |hows |how's )(?:my |the )?goal") != null) { if (s.contains("how") || s.equals("goal")) return Goal.status(); Goal.start(); return Goal.status(); }
        // the stock list
        m = is(s, "(?:stop keeping|don't keep|dont keep|remove|take) (.+?)(?: (?:in|from|off) (?:the )?(?:stock|list|stock list))"); if (m != null) { Found f = find(m.group(1)); if (f.item == null) return unknown(m.group(1), f); String id = id(f.item); if (Stock.list().stream().noneMatch(e -> e.id().equals(id))) return Craft.name(f.item) + " isn't on the stock list."; Stock.set(id, 0); return Craft.name(f.item) + " is off the stock list."; }
        m = is(s, "(?:always )?(?:keep|have|stock)(?: up)?(?: on)?(?: at least| always)? (.+?)(?: (?:in stock|stocked|at home|at all times|always|in the chests?))?"); if (m != null && is(s, "keep going|keep working") == null) { Amount a = amount(m.group(1)); if (a.n < 0) return "How many?"; Found f = find(a.rest); if (f.item == null) return unknown(a.rest, f); int n = a.of(f.item, new ItemStack(f.item).getMaxStackSize()); Stock.set(id(f.item), n); if (!Fighter.STOCK.get()) Fighter.put(Fighter.STOCK, true); return "I'll keep " + n + " " + Craft.name(f.item) + " in stock." + (Stock.can(f.item) ? " I check between two trips. Say \"keep the stock full\" to have me do only that." : " I can't get that one by myself though, I can only tell you when it's low."); }
        // jobs at home and around
        if (is(s, "(?:fill|refill|restock|keep) (?:up )?(?:the |my )?(?:stock|chests)(?: full| up)?|restock") != null) { Shift.startStock(); return started("Keeping the stock list full."); }
        if (is(s, "(?:clean|clear|empty|throw|get rid)(?: out| away| of)?(?: the| all the| my)? ?(?:junk|trash|garbage|chests?|rubbish)?(?: (?:from|out of|in) (?:the |my )?chests?)?") != null) { Fighter.openMenu("clean"); return "Pick what may go here, and press Throw away. I never throw things out on a guess."; }
        if (is(s, "(?:sort|organi[sz]e|clean up|tidy(?: up)?) (?:out )?(?:the |my |our |all the |all my )?(?:chests?|base|storage|items|stuff|everything)|sort") != null) { Shift.startSort(); return started("Sorting the chests."); }
        if (is(s, "(?:harvest|farm|pick|collect|replant) (?:the |my )?(?:crops?|farm|fields?|plants?)|harvest") != null) { Shift.startCrops(); return started("Harvesting."); }
        if (is(s, "(?:feed|breed|farm|look after|take care of) (?:the |my )?(?:animals?|herd|cows|sheep|pigs|chickens)|breed") != null) { Shift.startHerd(); return started("Looking after the animals."); }
        if (is(s, "(?:harvest |do |empty )?(?:the |my )?(?:botany )?pots") != null) { Shift.startPots(); return started("Doing the pots."); }
        if (is(s, "(?:go )?(?:loot(?:ing)?|find loot|look for (?:loot|chests)|loot chests|find chests)") != null) { Shift.startLoot(); return started("Off to look for loot."); }
        if (is(s, "(?:gear up|get geared|get your gear|get dressed|get (?:some )?gear|put on (?:some |your )?armou?r)") != null) { Shift.gearUp(); return "OK."; }
        if (is(s, "(?:enchant|infuse)(?: .*)?") != null) { Infuse.ask(); Shift.startInfuse(); return started("Off to the infuser."); }
        if (is(s, "(?:go )?(?:mine|mining|start mining|start|work|go to work|get to work|dig)") != null) { if (Shift.on && !Shift.loot && !Shift.craft) return "I'm on it already."; Shift.start(); return started("Mining what's on your list."); }
        if (is(s, "(?:go )?(?:farm(?:ing)?(?: mobs)?|hunt(?:ing)?|start farming|kill mobs)") != null) { Shift.startHunt(); return started("Farming what's picked on the Farm page."); }
        if (is(s, "build(?: .*)?") != null && mine(s) == null) { Found f = find(s.replaceFirst("^build(?: me)? ?", "")); if (f.item == null || !f.sure) { Fighter.openMenu("build"); return "Pick the blueprint here."; } }
        m = is(s, "(?:find|locate|where is|look for)(?: me)?(?: a| an| the| the nearest| the closest)? (?:nearest |closest )?(.+)"); if (m != null) { String q = plain(m.group(1)).replace(' ', '_'); String hit = Find.kinds.stream().filter(k -> !k.startsWith("#")).filter(k -> { String x = k.substring(k.indexOf(':') + 1); return x.equals(q) || x.startsWith(q + "_") || x.endsWith("_" + q) || x.equals(q + "s"); }).min(Comparator.comparingInt((String k) -> k.startsWith("minecraft:") ? 0 : 1).thenComparingInt(String::length)).orElse(null); if (hit != null) { Find.ask(p, hit); Fighter.openMenu("find"); return "Asking the server for the nearest " + Find.nice(hit) + "."; } }
        m = is(s, "(?:go to|goto|travel to|walk to|take me to|run to) (.+)"); if (m != null) { String q = m.group(1).replaceFirst("^(?:the |my )", ""); var all = Waypoints.all().stream().filter(Waypoints.Point::here).toList(); var hit = all.stream().filter(w -> w.name().equalsIgnoreCase(q)).findFirst().or(() -> all.stream().filter(w -> plain(w.name()).contains(plain(q))).findFirst()); if (hit.isEmpty()) return "I know no waypoint called " + q + " in this dimension."; Trip.start(hit.get()); return "On my way to " + hit.get().name() + "."; }
        // mobs and what they drop
        m = is(s, "(?:go )?(?:farm|hunt|kill|slay|grind)(?: me)?(?: some| all| the| all the)? (.+)"); if (m != null) return farm(p, m.group(1));
        // mining without a number goes on until told otherwise
        m = is(s, "(?:go )?(?:mine|dig|dig up|chop|cut)(?: me)?(?: for| down)? (.+)"); if (m != null) { Amount a = amount(m.group(1)); if (a.n < 0) return "How many?"; if (a.n == 0) return dig(p, a.rest); return order(p, m.group(1), true); }
        String what = mine(s); if (what != null) return order(p, what, is(s, "(?:craft|make|build|cook|smelt|brew).*") != null);
        Amount a = amount(s); if (a.n > 0) { Found f = find(a.rest); if (f.item != null && f.sure) return order(p, s, false); } // just "20 pistons"
        return "I didn't get that. " + HELP;
    }
    /** Only an answer, nothing starts. */
    private static String recipe(LocalPlayer p, String what) {
        Found f = find(amount(what).rest); if (f.item == null) return unknown(what, f); String name = Craft.name(f.item); if (!Craft.ready()) return "I'm still reading this pack's recipes. Ask again in a moment."; if (!Craft.makes(f.item)) return Craft.canGet(f.item) ? name + " isn't crafted, it's mined or picked up." : Stock.prey(f.item) != null ? name + " drops from mobs." : "I know no crafting recipe for " + name + ". A machine may make it: look it up in JEI." + more(f);
        Craft.Plan pl = Craft.preview(p, f.item, 1); Craft.Step st = null; for (Craft.Step x : pl.steps) if (x.way().out() == f.item) st = x; StringBuilder b = new StringBuilder(name).append(": ");
        if (st != null) { Map<Item, Integer> n = new LinkedHashMap<>(); for (Item i : st.with()) if (i != null) n.merge(i, 1, Integer::sum); StringJoiner j = new StringJoiner(", "); n.forEach((i, k) -> j.add(k + " " + Craft.name(i))); b.append(j).append(st.way().smelt() ? " in a furnace" : "").append(st.way().n() > 1 ? ", makes " + st.way().n() : "").append("."); }
        return b + (pl.lack.isEmpty() ? " You have what it takes. Say \"make " + name.toLowerCase(Locale.ROOT) + "\" and I'll do it." : " Still missing: " + Craft.lacking(pl) + ".") + (f.sure || f.close.isEmpty() ? "" : " (Closest name I found.)");
    }
    /** Something the player wants to know, not something to do. "Can you make me ..." is a request. */
    static boolean question(String said) { String s = said.toLowerCase(Locale.ROOT).trim(); return !s.matches("(?:please |hey |ok )?(?:can|could|will|would) (?:you|u) .*") && (s.endsWith("?") || s.matches("(?:hey |ok |so |and )?(?:how|hows|why|what|whats|when|where|wheres|which|who|is|are|was|does|did|do i|do we|should|can i|can we|could i)\\b.*")); }
    private static String mine(String s) { Matcher m = is(s, "(?:go )?(?:get|make|craft|build|bring|fetch|grab|collect|gather|cook|smelt|give|i need|i want|we need|need|i'd like|obtain|find)(?: me| us)?(?: some| another)? (.+)"); return m == null ? null : m.group(1); }
    private static String id(Item i) { return BuiltInRegistries.ITEM.getKey(i).toString(); }
    /** The job itself says why when it can't start. */
    private static String started(String s) { return Shift.on ? s : "That didn't start, see above."; }

    /** Get or make a few things, one after the other. fresh: new ones, even when there are some at home. */
    private static String order(LocalPlayer p, String what, boolean fresh) {
        if (!Home.set()) return "Set home first, so I know where to craft and where to put it."; if (Home.chests().isEmpty()) return "Add a chest at home first, so I know where to put it."; if (!Craft.ready()) return "I'm still reading this pack's recipes. Ask again in a moment.";
        record One(Item i, int n, Found f) {} List<One> todo = new ArrayList<>(); StringBuilder out = new StringBuilder();
        // "flint and steel" is one thing, "sticks and torches" are two
        List<String> parts = find(amount(what).rest).sure ? List.of(what) : List.of(what.split(" and |, | & | plus "));
        for (String x : parts) {
            if (x.isBlank()) continue; Amount a = amount(x); if (a.n < 0) return "How many?"; Found f = find(a.rest); if (f.item == null) return unknown(a.rest, f); int n = a.of(f.item, 1), have = Craft.seen(p) ? Craft.stock(f.item) : 0;
            if (!fresh && have >= n) { out.append("You have ").append(have).append(" ").append(Craft.name(f.item)).append(" already, in the chest at ").append(spot(Craft.where(f.item))).append(". Say make if you want new ones. "); continue; }
            if (!Craft.makes(f.item) && !Craft.canGet(f.item) && Stock.prey(f.item) == null) return "I can't mine, hunt or craft " + Craft.name(f.item) + "." + more(f); todo.add(new One(f.item, fresh ? n : n - have, f));
        }
        if (todo.isEmpty()) return out.toString().trim(); StringJoiner j = new StringJoiner(" and "); String hint = ""; for (One o : todo) { Craft.order(o.i, o.n); j.add(o.n + " " + Craft.name(o.i)); hint += more(o.f); }
        Shift.startCraft(); if (!Shift.craft) return "That didn't start, see above."; return out + "Getting " + j + ". " + switch (Fighter.MADE.get()) { case BAG -> "I'll bring it to you."; case WEAR -> "I'll put it on if it can be worn."; case CHEST -> "It goes into your chests."; } + hint;
    }
    private static String spot(BlockPos b) { return b == null ? "?" : b.getX() + " " + b.getY() + " " + b.getZ(); }
    private static String where(LocalPlayer p, String what) {
        Found f = find(what); if (f.item == null) return unknown(what, f); int bag = p.getInventory().countItem(f.item), n = Craft.stock(f.item); String name = Craft.name(f.item); StringBuilder b = new StringBuilder();
        if (n > 0) { var l = Craft.holding(f.item); b.append(n).append(" ").append(name).append(" at home: "); StringJoiner j = new StringJoiner(", "); l.stream().limit(4).forEach(e -> j.add(e.getValue() + " in the chest at " + spot(e.getKey()))); b.append(j); if (l.size() > 4) b.append(" and ").append(l.size() - 4).append(" more chests"); b.append("."); }
        if (bag > 0) b.append(b.isEmpty() ? "" : " ").append(bag).append(" in the bag."); if (b.isEmpty() && !Where.holding(f.item).isEmpty()) return Where.show(f.item); if (n > 0) Where.show(f.item); if (b.isEmpty()) b.append("I know of no ").append(name).append(".");
        if (Home.set() && !Craft.seen(p)) b.append(" I haven't looked into all chests yet, so there may be more."); return b + (f.sure || f.close.isEmpty() ? "" : " (Closest name I found.)");
    }
    private static String farm(LocalPlayer p, String what) {
        Amount a = amount(what); if (a.n < 0) return "How many?"; EntityType<?> t = mob(a.rest);
        if (t != null) { String id = BuiltInRegistries.ENTITY_TYPE.getKey(t).toString(); if (Drops.hard(id) >= 1000) return "I'd rather not. " + t.getDescription().getString() + " is too much for me, or somebody we need."; Fighter.put(Fighter.PREY, List.of(id)); Fighter.put(Fighter.HUNT, List.of()); Shift.startHunt(); return started("Hunting " + t.getDescription().getString() + " until you stop me."); }
        Found f = find(a.rest); if (f.item == null) return unknown(a.rest, f); if (a.n > 0) return order(p, what, true);
        if (Hunt.want(id(f.item)) == null) return Craft.canGet(f.item) ? dig(p, a.rest) : Craft.name(f.item) + " doesn't drop from any mob I know."; Fighter.put(Fighter.HUNT, List.of(id(f.item))); Fighter.put(Fighter.PREY, List.of()); Shift.startHunt(); return started("Farming " + Craft.name(f.item) + " until you stop me.");
    }
    private static String dig(LocalPlayer p, String what) {
        Set<String> l = new LinkedHashSet<>(); StringJoiner j = new StringJoiner(" and ");
        for (String x : what.split(" and |, ")) { String q = plain(x).replaceFirst("^(?:the|some|all|any) ", ""); Found f = find(q.replaceFirst(" ore$", "")); List<Block> b = f.item == null ? List.of() : Craft.from(f.item); if (b.isEmpty() && f.item != null && f.item instanceof BlockItem k && q.endsWith("ore")) b = List.of(k.getBlock()); if (b.isEmpty()) return "I don't know which blocks to mine for \"" + x + "\". Pick them on the Blocks page."; for (Block k : b) l.add(Crops.id(k)); j.add(new ItemStack(f.item).is(ItemTags.LOGS) ? "logs" : Craft.name(f.item)); }
        Fighter.put(Fighter.MINE, List.copyOf(l)); if (Shift.on && !Shift.loot && !Shift.craft && !Shift.build && Shift.pots == 0) { Shift.again(p); return "From now on I'm mining " + j + "."; } Shift.start(); return started("Mining " + j + " until you stop me. Your block list is set to that now.");
    }
}
