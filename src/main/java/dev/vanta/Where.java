package dev.vanta;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.*;

/** Knows what's in which chest at home, also in the ones the player opened, and shows where something is. */
final class Where {
    record Box(Map<Item, Integer> has, long time) {}
    private static final Map<BlockPos, Box> boxes = new HashMap<>(); private static String on = ""; private static boolean dirty; private static long saved, until; private static List<BlockPos> lit = List.of(); private static BlockPos clicked; private static int open;
    /** Which server or world this is, without its name */
    static String key() { return Integer.toHexString(Fighter.HOME_ON.get().hashCode()); }
    private static Path file() { return Report.folder().resolve("chests-" + Integer.toHexString(on.hashCode()) + ".json"); }
    private static String here() { Home.Spot h = Home.spot(); return h == null || Home.foreign() ? "" : Fighter.HOME_ON.get() + " " + h.dim(); }
    static void look(LocalPlayer p, BlockPos at) {
        if (!p.level().dimension().location().toString().equals(Home.spot() == null ? "" : Home.spot().dim())) return; Map<Item, Integer> m = new HashMap<>(); for (Slot s : p.containerMenu.slots) if (s.container != p.getInventory() && s.hasItem()) m.merge(s.getItem().getItem(), s.getItem().getCount(), Integer::sum);
        BlockPos o = Shelf.other(p.level(), at); if (!o.equals(at)) boxes.remove(o); Box was = boxes.put(at.immutable(), new Box(m, System.currentTimeMillis())); if (was == null || !was.has.equals(m)) dirty = true;
    }
    static void click(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) { if (e.getLevel().isClientSide && e.getEntity() == Minecraft.getInstance().player) { clicked = e.getPos().immutable(); open = 0; } }
    static void tick(LocalPlayer p) {
        String h = here(); if (!h.equals(on)) { if (dirty && !on.isEmpty()) save(); on = h; boxes.clear(); if (!h.isEmpty()) load(); }
        if (h.isEmpty()) return; if (p.containerMenu == p.inventoryMenu) open = 0;
        else if (clicked != null && !Shift.on && ++open % 20 == 10 && Home.spot().near(p, 64) && Storage.container(p, clicked) && Shelf.area(p.level(), clicked)) look(p, clicked); // the player's own look
        if (p.tickCount % 200 == 7 && Home.spot().near(p, 48)) boxes.keySet().removeIf(b -> b.distSqr(Home.spot().pos()) > 160 * 160 || p.level().isLoaded(b) && !Storage.container(p, b)); // it was taken away
        if (dirty && System.currentTimeMillis() - saved > 10_000) save();
    }
    static Map<Item, Integer> all() { Map<Item, Integer> m = new HashMap<>(); for (Box b : boxes.values()) b.has.forEach((i, n) -> m.merge(i, n, Integer::sum)); return m; }
    static List<Map.Entry<BlockPos, Box>> holding(Item i) { List<Map.Entry<BlockPos, Box>> l = new ArrayList<>(); for (var e : boxes.entrySet()) if (e.getValue().has.getOrDefault(i, 0) > 0) l.add(Map.entry(e.getKey(), e.getValue())); l.sort((a, b) -> b.getValue().has.get(i) - a.getValue().has.get(i)); return l; }
    static int known() { return boxes.size(); }
    static String age(long t) { long m = (System.currentTimeMillis() - t) / 60_000; return m < 1 ? "just now" : m < 60 ? m + "m ago" : m < 1440 ? m / 60 + "h ago" : m / 1440 + "d ago"; }
    /** Lights up the chests that have it, for half a minute. */
    static String show(Item i) { var l = holding(i); if (l.isEmpty()) return "I know of no " + Craft.name(i) + " in your chests."; lit = l.stream().map(Map.Entry::getKey).toList(); until = System.currentTimeMillis() + 30_000; BlockPos b = lit.get(0); int n = l.stream().mapToInt(e -> e.getValue().has.get(i)).sum(); return n + " " + Craft.name(i) + (l.size() == 1 ? " in the chest at " : " in " + l.size() + " chests, most of it at ") + b.getX() + " " + b.getY() + " " + b.getZ() + ". I've lit " + (l.size() == 1 ? "it" : "them") + " up for you."; }
    static boolean shining() { return System.currentTimeMillis() < until; }
    static void draw(net.neoforged.neoforge.client.event.RenderLevelStageEvent e) {
        if (System.currentTimeMillis() >= until || e.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return; var mc = Minecraft.getInstance(); var p = mc.player; Home.Spot h = Home.spot(); if (p == null || h == null || !h.here(p)) return;
        var c = e.getCamera().getPosition(); var pose = e.getPoseStack(); var src = mc.renderBuffers().bufferSource(); float beat = 0.7f + 0.3f * (float) Math.sin(System.currentTimeMillis() / 250.0);
        pose.pushPose(); pose.translate(-c.x, -c.y, -c.z);  // straight to the screen, so that walls don't hide it
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest(); com.mojang.blaze3d.systems.RenderSystem.disableCull(); com.mojang.blaze3d.systems.RenderSystem.enableBlend(); com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc(); com.mojang.blaze3d.systems.RenderSystem.setShader(GameRenderer::getRendertypeLinesShader); com.mojang.blaze3d.systems.RenderSystem.lineWidth(3); var v = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.LINES, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_NORMAL);
        for (BlockPos b : lit) { BlockPos o = p.level().isLoaded(b) ? Shelf.other(p.level(), b) : b; LevelRenderer.renderLineBox(pose, v, Math.min(b.getX(), o.getX()) - 0.02, b.getY() - 0.02, Math.min(b.getZ(), o.getZ()) - 0.02, Math.max(b.getX(), o.getX()) + 1.02, b.getY() + 1.02, Math.max(b.getZ(), o.getZ()) + 1.02, 0.61f, 0.36f, 1, beat); }
        var built = v.build(); if (built != null) com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(built); com.mojang.blaze3d.systems.RenderSystem.lineWidth(1); com.mojang.blaze3d.systems.RenderSystem.enableCull();
        for (BlockPos b : lit) { double d = Math.sqrt(b.distToCenterSqr(c)); if (d > 128) continue; pose.pushPose(); pose.translate(b.getX() + 0.5, b.getY() + 1.4, b.getZ() + 0.5); pose.mulPose(e.getCamera().rotation()); float s = (float) Math.max(0.025, d * 0.004); pose.scale(s, -s, s); String t = (int) d + "m"; mc.font.drawInBatch(t, -mc.font.width(t) / 2f, 0, 0xFFE4D6FF, false, pose.last().pose(), src, Font.DisplayMode.SEE_THROUGH, 0x60000000, 0xF000F0); pose.popPose(); }
        src.endBatch(); pose.popPose(); com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }
    static String write(Map<BlockPos, Box> m) { JsonObject o = new JsonObject(); m.forEach((b, x) -> { JsonObject j = new JsonObject(), h = new JsonObject(); x.has.forEach((i, n) -> h.addProperty(BuiltInRegistries.ITEM.getKey(i).toString(), n)); j.addProperty("time", x.time); j.add("has", h); o.add(b.getX() + " " + b.getY() + " " + b.getZ(), j); }); return o.toString(); }
    static Map<BlockPos, Box> parse(String s) {
        Map<BlockPos, Box> m = new HashMap<>(); try { for (var e : JsonParser.parseString(s).getAsJsonObject().entrySet()) { String[] a = e.getKey().split(" "); JsonObject j = e.getValue().getAsJsonObject(); Map<Item, Integer> h = new HashMap<>(); for (var x : j.getAsJsonObject("has").entrySet()) { ResourceLocation r = ResourceLocation.tryParse(x.getKey()); if (r != null && BuiltInRegistries.ITEM.containsKey(r)) h.put(BuiltInRegistries.ITEM.get(r), x.getValue().getAsInt()); } m.put(new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])), new Box(h, j.get("time").getAsLong())); } } catch (RuntimeException e) { return new HashMap<>(); } return m;
    }
    private static void save() { dirty = false; saved = System.currentTimeMillis(); Map<BlockPos, Box> m = new HashMap<>(boxes); Path f = file(); RunLog.OUT.execute(() -> { try { RunLog.replace(f, List.of(write(m))); } catch (java.io.IOException e) { RunLog.trouble("what's in the chests", e); } }); }
    static void left() { if (dirty && !on.isEmpty()) save(); on = ""; boxes.clear(); clicked = null; until = 0; }
    private static void load() { String was = on; Path f = file(); RunLog.OUT.execute(() -> { try { if (!Files.exists(f) || Files.size(f) > 20_000_000) return; Map<BlockPos, Box> m = parse(Files.readString(f)); Minecraft.getInstance().execute(() -> { if (was.equals(on)) m.forEach(boxes::putIfAbsent); }); } catch (java.io.IOException e) { /* it looks again */ } }); }
}
