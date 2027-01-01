package dev.vanta;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;

/** The color of the logo in the corner: what's going on, at a glance. */
final class Mood {
    private static float r = 0x9B, g = 0x5C, b = 0xFF; private static long last; private static int mined; private static long found;
    static String name = "";
    private static int want(LocalPlayer p, long now) {
        double beat = 0.5 + 0.5 * Math.sin(now / 1.2e8);
        if (p.isInLava() || p.isOnFire()) { name = "on fire"; return mix(0xFF7A1A, 0xFFB030, beat); }
        if (p.hurtTime > 0) { name = "hurt"; return 0xFF2A3A; }
        if (p.getHealth() <= p.getMaxHealth() * 0.3f) { name = "low health"; return mix(0xFF2A3A, 0x7A1020, beat); }
        if (p.hasEffect(MobEffects.WITHER)) { name = "withered"; return 0x6A6A78; }
        if (p.hasEffect(MobEffects.POISON)) { name = "poisoned"; return 0x7BD14A; }
        if (p.getTicksFrozen() > 40) { name = "freezing"; return 0xA8E4FF; }
        if (p.isUnderWater() && p.getAirSupply() < p.getMaxAirSupply() / 2) { name = "running out of air"; return 0x3AA0FF; }
        if (Fighter.fighting) { name = "fighting"; return 0xFF5C70; }
        if (Fighter.held) { name = "paused"; return 0x8E8AA0; }
        if (now < found) { name = "found something rare"; return mix(0x5CF0FF, 0xFFFFFF, beat); }
        if (Eater.eating) { name = "eating"; return 0xFFD84A; }
        if (Shift.busy() && Shift.describe().startsWith("healing")) { name = "healing"; return 0xFF9AC8; }
        if (Craft.active()) { name = "crafting"; return 0x4AE0C0; }
        if (Shift.busy()) { name = "at home"; return 0xFFB84D; }
        name = "all good"; return 0x9B5CFF;
    }
    private static int mix(int a, int c, double t) { int o = 0; for (int s = 16; s >= 0; s -= 8) o |= (int) Mth.lerp(t, a >> s & 255, c >> s & 255) << s; return o; }
    /** Something rare was just dug up. */
    static void rare() { found = System.nanoTime() + 2_500_000_000L; }
    static int color(LocalPlayer p) {
        long now = System.nanoTime(); int w = want(p, now); float t = Mth.clamp((now - last) / 1.6e8f, 0, 1); last = now;
        r = Mth.lerp(t, r, w >> 16 & 255); g = Mth.lerp(t, g, w >> 8 & 255); b = Mth.lerp(t, b, w & 255);
        return (int) r << 16 | (int) g << 8 | (int) b;
    }
}
