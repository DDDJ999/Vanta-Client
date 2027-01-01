package dev.vanta;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.client.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.*;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;

/** Shows what's behind walls and where things fly, and lets the camera leave the body. */
final class DuelSight {
    static void hook() {
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> { if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) Duel.safely(() -> draw(e)); });
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov e) -> { if (Duel.ZOOM.isDown() && Duel.allowed(Minecraft.getInstance().player)) e.setFOV(e.getFOV() / 5); });
        NeoForge.EVENT_BUS.addListener((InputEvent.InteractionKeyMappingTriggered e) -> { if (free()) { e.setSwingHand(false); e.setCanceled(true); } });
        NeoForge.EVENT_BUS.addListener((RenderHandEvent e) -> { if (free()) e.setCanceled(true); });
    }
    static void newWorld() { chests.clear(); ores.clear(); seen.clear(); cam = null; paused = false; }

    // ---------------------------------------------------------------- the camera

    private static RemotePlayer cam; private static boolean paused; private static float yaw, pitch;
    static boolean free() { return cam != null; }
    static void free(boolean on) {
        var mc = Minecraft.getInstance(); var p = mc.player; if (p == null || on == free()) return;
        if (!on) { if (paused && Fighter.held) Fighter.hold(); paused = false; cam = null; mc.setCameraEntity(p); p.setYRot(yaw); p.setXRot(pitch); return; }
        if (Fighter.running() && !Fighter.held) { Fighter.hold(); paused = Fighter.held; } // work goes on when the player is back
        yaw = p.getYRot(); pitch = p.getXRot(); RemotePlayer c = new RemotePlayer(mc.level, p.getGameProfile()); c.moveTo(p.getX(), p.getY(), p.getZ(), yaw, pitch); c.noPhysics = true; c.xo = c.xOld = p.getX(); c.yo = c.yOld = p.getY(); c.zo = c.zOld = p.getZ(); cam = c; mc.setCameraEntity(c); Fighter.say("Free camera. Your character stays where it is. Press the key again to come back.");
    }
    private static void fly(LocalPlayer p) {
        var mc = Minecraft.getInstance(); var o = mc.options; if (p.hurtTime > 0 || p.isDeadOrDying() || mc.getCameraEntity() != cam) { free(false); return; } // it's needed over there
        cam.xo = cam.xOld = cam.getX(); cam.yo = cam.yOld = cam.getY(); cam.zo = cam.zOld = cam.getZ(); cam.yRotO = cam.getYRot(); cam.xRotO = cam.getXRot(); cam.setYRot(p.getYRot()); cam.setXRot(p.getXRot()); cam.yHeadRot = cam.yHeadRotO = p.getYRot(); float s = o.keySprint.isDown() ? 1.8f : 0.7f, y = p.getYRot() * Mth.DEG_TO_RAD; double f = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0), r = (o.keyRight.isDown() ? 1 : 0) - (o.keyLeft.isDown() ? 1 : 0), u = (o.keyJump.isDown() ? 1 : 0) - (o.keyShift.isDown() ? 1 : 0);
        cam.setPos(cam.getX() + (-Mth.sin(y) * f - Mth.cos(y) * r) * s, cam.getY() + u * s, cam.getZ() + (Mth.cos(y) * f - Mth.sin(y) * r) * s);
    }

    // ---------------------------------------------------------------- what's around, looked up a little at a time

    private static final List<BlockPos> chests = new ArrayList<>(); private static final Map<Long, List<BlockPos>> ores = new HashMap<>(); private static final Map<Long, Integer> seen = new HashMap<>(); private static Set<Block> want = Set.of();
    private static final Map<Block, Boolean> kind = new HashMap<>();
    static void tick(LocalPlayer p) {
        if (free()) fly(p); var l = p.level(); int cx = p.getBlockX() >> 4, cz = p.getBlockZ() >> 4;
        if (Duel.CHESTS.get() && p.tickCount % 20 == 0) { chests.clear(); for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) if (l.getChunk(cx + x, cz + z, ChunkStatus.FULL, false) instanceof LevelChunk c) for (var b : c.getBlockEntities().values()) if (chests.size() < 400 && kind.computeIfAbsent(b.getBlockState().getBlock(), i -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(i).getPath().matches(".*(chest|barrel|shulker_box|crate|drawer).*"))) chests.add(b.getBlockPos().immutable()); }
        if (!Duel.ORES.get()) { if (!ores.isEmpty()) { ores.clear(); seen.clear(); } return; }
        if (p.tickCount % 40 == 0) { Set<Block> w = new HashSet<>(); for (Block b : Gear.blocks(Shift.list())) if (Places.ore(b)) w.add(b); for (Block b : net.minecraft.core.registries.BuiltInRegistries.BLOCK) if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath().matches("ancient_debris|(.*_)?(diamond|emerald|allthemodium|vibranium|unobtainium)_(slate_)?ore")) w.add(b); if (!w.equals(want)) { want = w; seen.clear(); } ores.keySet().removeIf(k -> Math.abs(ChunkPos.getX(k) - cx) > 3 || Math.abs(ChunkPos.getZ(k) - cz) > 3); }
        long at = 0; int old = Integer.MAX_VALUE; for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) { long k = ChunkPos.asLong(cx + x, cz + z); int n = seen.getOrDefault(k, -10_000); if (n < old) { old = n; at = k; } } if (p.tickCount - old < 100 && p.tickCount >= old) return; // one chunk a tick, each again after five seconds
        seen.put(at, p.tickCount); List<BlockPos> out = new ArrayList<>(); if (l.getChunk(ChunkPos.getX(at), ChunkPos.getZ(at), ChunkStatus.FULL, false) instanceof LevelChunk c) { var parts = c.getSections(); for (int i = 0; i < parts.length; i++) { LevelChunkSection s = parts[i]; int y0 = c.getSectionYFromSectionIndex(i) << 4; if (s.hasOnlyAir() || Math.abs(y0 + 8 - p.getBlockY()) > 48 || !s.maybeHas(b -> want.contains(b.getBlock()))) continue; for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) if (want.contains(s.getBlockState(x, y, z).getBlock()) && out.size() < 300) out.add(new BlockPos((c.getPos().x << 4) + x, y0 + y, (c.getPos().z << 4) + z)); } } ores.put(at, out);
    }
    static int ores() { int n = 0; for (var o : ores.values()) n += o.size(); return n; }
    static int chests() { return chests.size(); }

    // ---------------------------------------------------------------- drawing

    static int drawn;
    private static void box(PoseStack q, VertexConsumer v, AABB b, int c) { LevelRenderer.renderLineBox(q, v, b, (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 1); drawn++; }
    private static void line(PoseStack q, VertexConsumer v, Vec3 a, Vec3 b, int c) { Vec3 n = b.subtract(a).normalize(); var m = q.last(); for (Vec3 x : new Vec3[]{a, b}) v.addVertex(m, (float) x.x, (float) x.y, (float) x.z).setColor(c >> 16 & 255, c >> 8 & 255, c & 255, 255).setNormal(m, (float) n.x, (float) n.y, (float) n.z); }
    private static void draw(RenderLevelStageEvent e) {
        var mc = Minecraft.getInstance(); var p = mc.player; drawn = 0; if (p == null || !Duel.allowed(p)) return; boolean any = Duel.PLAYERS.get() || Duel.MOBS.get() || Duel.LINES.get() || Duel.CHESTS.get() || Duel.DROPS.get() || Duel.ORES.get() || Duel.PATH.get() || Duel.TAGS.get(); if (!any) return;
        float dt = e.getPartialTick().getGameTimeDeltaPartialTick(false); Vec3 c = e.getCamera().getPosition(); PoseStack q = e.getPoseStack(); q.pushPose(); q.translate(-c.x, -c.y, -c.z); var base = q.last();
        BufferBuilder open = null; try { // whatever goes wrong in here, the game gets its drawing settings back
        RenderSystem.disableDepthTest(); RenderSystem.disableCull(); RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.setShader(GameRenderer::getRendertypeLinesShader); RenderSystem.lineWidth(2); var v = open = Tesselator.getInstance().begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        List<Player> tags = new ArrayList<>(); Vec3 from = c.add(new Vec3(e.getCamera().getLookVector()).scale(0.5));
        for (Entity x : mc.level.entitiesForRendering()) {
            if (x == p && !free() || x == cam || x.distanceToSqr(c) > 200 * 200) continue; Vec3 at = x.getPosition(dt); AABB b = x.getDimensions(x.getPose()).makeBoundingBox(at);
            if (x instanceof Player t) { int k = t == p || Duel.friendly(p, t) ? 0x6BE089 : t == Duel.foe ? 0xFFB13D : 0xFF5C6C; if (Duel.PLAYERS.get()) box(q, v, b, k); if (Duel.LINES.get() && t != p) line(q, v, from, b.getCenter(), k); if (Duel.TAGS.get()) tags.add(t); }
            else if (x instanceof Mob m) { if (Duel.MOBS.get() && x.distanceToSqr(c) < 64 * 64) box(q, v, b, Fighter.hostile(m) ? 0xFF4D4D : 0x6FA8FF); }
            else if (x instanceof ItemEntity && Duel.DROPS.get() && x.distanceToSqr(c) < 48 * 48) box(q, v, b.inflate(0.05), 0xFFE066);
        }
        if (Duel.CHESTS.get()) for (BlockPos b : chests) box(q, v, new AABB(b).deflate(0.05), 0xC79A3B);
        if (Duel.ORES.get()) for (var l : ores.values()) for (BlockPos b : l) if (b.distToCenterSqr(c) < 40 * 40) box(q, v, new AABB(b).deflate(0.02), color(mc.level.getBlockState(b).getBlock()));
        if (Duel.PATH.get()) path(p, q, v, dt); var built = v.build(); open = null; if (built != null) BufferUploader.drawWithShader(built); RenderSystem.lineWidth(1); RenderSystem.enableCull();
        if (!tags.isEmpty()) for (int pass = 0; pass < 2; pass++) { // all the backgrounds first: letters can sit on different textures, and one drawn later would cover them
            var src = mc.renderBuffers().bufferSource(); for (Player t : tags) { double d = t.getPosition(dt).distanceTo(c); if (d < 0.5) continue; Vec3 at = t.getPosition(dt).add(0, t.getBbHeight() + 0.55 + d * 0.012, 0); q.pushPose(); q.translate(at.x, at.y, at.z); q.mulPose(e.getCamera().rotation()); float s = (float) Math.max(0.025, d * 0.0032); q.scale(s, -s, s); int hp = (int) Math.ceil(t.getHealth() + t.getAbsorptionAmount()); String a = t.getGameProfile().getName() + "  " + hp + " hp  " + (int) d + "m", h = t.getMainHandItem().isEmpty() ? "" : t.getMainHandItem().getHoverName().getString(); if (t.getArmorValue() > 0) h += (h.isEmpty() ? "" : ", ") + "armor " + t.getArmorValue();
                text(mc, q, src, a, h.isEmpty() ? 0 : -10, Duel.friendly(p, t) ? 0xFF8CF0A6 : hp <= 6 ? 0xFFFF7A7A : 0xFFFFFFFF, pass); if (!h.isEmpty()) text(mc, q, src, h, 0, 0xFFCFC8E8, pass); q.popPose(); drawn++; } src.endBatch(); }
        } finally {
            if (open != null) try { var rest = open.build(); if (rest != null) rest.close(); } catch (RuntimeException x) { /* half a line in it */ }
            while (q.last() != base) q.popPose(); q.popPose(); RenderSystem.lineWidth(1); RenderSystem.enableCull(); RenderSystem.enableDepthTest();
        }
    }
    private static void text(Minecraft mc, PoseStack q, MultiBufferSource.BufferSource src, String s, int y, int color, int pass) { mc.font.drawInBatch(s, -mc.font.width(s) / 2f, y, color, false, q.last().pose(), src, Font.DisplayMode.SEE_THROUGH, pass == 0 ? 0x90000000 : 0, 0xF000F0); }
    private static int color(Block b) { String s = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath(); return s.contains("diamond") ? 0x5CE6E6 : s.contains("emerald") ? 0x3DDC6A : s.contains("debris") ? 0xB0705A : s.contains("allthemodium") ? 0xFFC94D : s.contains("vibranium") ? 0x3DE0B0 : s.contains("unobtainium") ? 0xC266FF : s.contains("gold") ? 0xFFD94D : s.contains("redstone") ? 0xFF4040 : s.contains("lapis") ? 0x4D70FF : s.contains("copper") ? 0xE08050 : 0xD8C8B8; }
    /** How what's in the hand would fly from here */
    private static void path(LocalPlayer p, PoseStack q, VertexConsumer v, float dt) {
        ItemStack s = p.getMainHandItem(); Item i = s.getItem(); double speed, fall = 0.03, drag = 0.99;
        if (i instanceof BowItem) { if (!p.isUsingItem()) return; speed = 3 * BowItem.getPowerForTime(p.getTicksUsingItem()); fall = 0.05; } else if (i instanceof CrossbowItem) { if (!CrossbowItem.isCharged(s)) return; speed = 3.15; fall = 0.05; } else if (i instanceof TridentItem) { if (!p.isUsingItem()) return; speed = 2.5; fall = 0.05; } else if (i instanceof EnderpearlItem || i instanceof SnowballItem || i instanceof EggItem) speed = 1.5; else if (i instanceof ThrowablePotionItem) { speed = 0.5; fall = 0.05; } else return;
        if (speed < 0.3) return; Vec3 at = p.getEyePosition(dt).subtract(0, 0.1, 0), w = p.getViewVector(dt).scale(speed); Vec3 a = at.add(w.normalize().scale(0.8));
        for (int n = 0; n < 200 && at.y > p.level().getMinBuildHeight(); n++) { Vec3 to = at.add(w); var hit = p.level().clip(new ClipContext(at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)); Vec3 end = hit.getType() == HitResult.Type.MISS ? to : hit.getLocation(); Entity live = null; for (Entity x : p.level().getEntities(p, new AABB(at, end).inflate(0.4), y -> y instanceof LivingEntity && y != cam)) if (x.getBoundingBox().inflate(0.3).clip(at, end).isPresent()) live = x;
            line(q, v, n == 0 ? a : at, end, live != null ? 0xFF5C6C : 0xB58CFF); if (live != null) { box(q, v, live.getBoundingBox().inflate(0.1), 0xFF5C6C); return; } if (hit.getType() != HitResult.Type.MISS) { box(q, v, AABB.ofSize(end, 0.4, 0.4, 0.4), 0xB58CFF); return; } at = to; w = w.scale(drag).subtract(0, fall, 0); }
    }
}
