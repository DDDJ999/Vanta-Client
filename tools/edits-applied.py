import sys,os
D=sys.argv[1]
def ed(f,*prs):
    p=os.path.join(D,f); t=open(p,encoding='utf-8').read()
    for a,b in prs:
        n=t.count(a)
        if n==0: print("MISS",f,a[:90])
        t=t.replace(a,b)
    open(p,'w',encoding='utf-8').write(t)
EH='net.minecraft.world.item.enchantment.EnchantmentHelper.'; EN='net.minecraft.world.item.enchantment.Enchantments.'
AT='net.minecraft.world.entity.ai.attributes.Attributes.'
SUM='.stream().mapToDouble(m -> m.getAmount()).sum()'
ed('Vanta.java',
 ('import net.neoforged.fml.DistExecutor;\n','import net.neoforged.bus.api.IEventBus;\nimport net.neoforged.fml.ModContainer;\n'),
 ('@Mod("vanta")','@Mod(value = "vanta", dist = Dist.CLIENT)'),
 ('public Vanta() { DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> Fighter::init); }','public Vanta(IEventBus bus, ModContainer mod) { Fighter.init(bus, mod); }'))
ed('Build.java',('NbtIo.readCompressed(in)','NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap())'))
ed('Kit.java',('s.hasTag()','!s.isComponentsPatchEmpty()'),('isSameItemSameTags','isSameItemSameComponents'))
ed('Craft.java',
 ('List<Recipe<?>> all','List<RecipeHolder<?>> all'),
 ('for (Recipe<?> r : all) try {','for (RecipeHolder<?> held : all) try { Recipe<?> r = held.value();'),
 ('net.neoforged.neoforge.common.crafting.IShapedRecipe<?> s) { w = s.getRecipeWidth(); h = s.getRecipeHeight();','ShapedRecipe s) { w = s.getWidth(); h = s.getHeight();'),
 ('new Way(r.getId()','new Way(held.id()'),
 ('return !s.hasTag() ||','return s.isComponentsPatchEmpty() ||'),
 ('!s.hasCustomHoverName()','!s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)'),
 ('if (e.getKey().isEdible() && !e.getKey().getFoodProperties().getEffects().stream().anyMatch(x -> !x.getFirst().getEffect().isBeneficial()))','if (Port.edible(new ItemStack(e.getKey())) && !new ItemStack(e.getKey()).getFoodProperties(null).effects().stream().anyMatch(x -> !x.effect().getEffect().value().isBeneficial()))'),
 ('!x.hasTag()','x.isComponentsPatchEmpty()'),('isSameItemSameTags','isSameItemSameComponents'),
 ('net.neoforged.neoforge.common.ForgeHooks.getBurnTime(s, RecipeType.SMELTING)','s.getBurnTime(RecipeType.SMELTING)'))
ed('Eater.java',('!s.isEdible()','!Port.edible(s)'),
 ('for (Pair<MobEffectInstance, Float> e : f.getEffects()) if (e.getFirst().getEffect().getCategory()','for (var e : f.effects()) if (e.effect().getEffect().value().getCategory()'),
 ('f.getNutrition() * (1 + f.getSaturationModifier())','f.nutrition() + f.saturation() / 2'),
 ('import com.mojang.datafixers.util.Pair;\n',''))
t=open(os.path.join(D,'Eater.java'),encoding='utf-8').read()
ed('Fighter.java',
 ('import net.neoforged.neoforge.event.TickEvent;\n','import net.neoforged.neoforge.client.event.ClientTickEvent;\n'),
 ('import net.neoforged.fml.ModLoadingContext;\nimport net.neoforged.fml.config.ModConfig;\nimport net.neoforged.fml.ModLoadingContext;\n','import net.neoforged.bus.api.IEventBus;\nimport net.neoforged.fml.ModContainer;\nimport net.neoforged.fml.config.ModConfig;\n'),
 ('c.set(v); Cost.part','c.set(v); c.save(); Cost.part'), # set doesn't write the file any more
 ('''        try { com.electronwill.nightconfig.core.file.FileWatcher.defaultInstance().removeWatch(e.getConfig().getFullPath()); }
''','''        watched = e.getConfig().getFullPath(); // NeoForge starts watching only after this event, so wait for the first tick
    }
    private static java.nio.file.Path watched;
    private static void unwatch() {
        var f = watched; if (f == null) return; watched = null;
        try { com.electronwill.nightconfig.core.file.FileWatcher.defaultInstance().removeWatch(f); }
'''),
 ('static void init() {','static void init(IEventBus bus, ModContainer mod) {'),
 ('FMLJavaModLoadingContext.get().getModEventBus()','bus'),
 ('ModLoadingContext.get().registerConfig','mod.registerConfig'),
 ('''ModLoadingContext.get().registerExtensionPoint(net.neoforged.neoforge.client.ConfigScreenHandler.ConfigScreenFactory.class,
            () -> new net.neoforged.neoforge.client.ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new MenuScreen(parent)));''',
  'mod.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class, (c, parent) -> new MenuScreen(parent));'),
 ('gui.screens.controls.KeyBindsScreen','gui.screens.options.controls.KeyBindsScreen'),
 ('NeoForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> { Minecraft mc','NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre e) -> { unwatch(); ticked(true); }); NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> ticked(false));\n    }\n    private static void ticked(boolean start) { Minecraft mc'),
 ('if (e.phase == TickEvent.Phase.START)','if (start)'),
 ('Cost.tick(at, e.phase == TickEvent.Phase.START); });\n    }','Cost.tick(at, start);\n    }'),
 ('s.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE)'+SUM,'Port.bonus(s, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE)'),
 ('s.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_SPEED)'+SUM,'Port.bonus(s, EquipmentSlot.MAINHAND, Attributes.ATTACK_SPEED)'),
 ('        var mods = s.getAttributeModifiers(EquipmentSlot.MAINHAND);\n',''),
 ('mods.get(Attributes.ATTACK_DAMAGE)'+SUM,'Port.bonus(s, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE)'),
 ('mods.get(Attributes.ATTACK_SPEED)'+SUM,'Port.bonus(s, EquipmentSlot.MAINHAND, Attributes.ATTACK_SPEED)'),
 (EH+'getDamageBonus(s, t.getMobType())','Port.damage(s, t)'),(EH+'getDamageBonus(s, MobType.UNDEFINED)','Port.damage(s, null)'),
 ('getDamageAfterAbsorb((float) Math.max(0, d), t.getArmorValue()','getDamageAfterAbsorb(t, (float) Math.max(0, d), p.damageSources().playerAttack(p), t.getArmorValue()'),
 (EH+'getItemEnchantmentLevel('+EN+'MOB_LOOTING, s)','Port.level('+EN+'LOOTING, s)'),
 ('mc.options.renderDebug','mc.getDebugOverlay().showDebugScreen()'),('p.getEntityReach()','p.entityInteractionRange()'))
ed('Gear.java',
 ('import net.neoforged.neoforge.common.capabilities.ForgeCapabilities;','import net.neoforged.neoforge.capabilities.Capabilities;'),
 ('s.getCapability(ForgeCapabilities.ENERGY).resolve()','s.getCapability(Capabilities.EnergyStorage.ITEM)'),
 ('return e.isEmpty() || e.get().getMaxEnergyStored() <= 0 || e.get().getEnergyStored() > e.get().getMaxEnergyStored() / 20','return e == null || e.getMaxEnergyStored() <= 0 || e.getEnergyStored() > e.getMaxEnergyStored() / 20'),
 ('s.hasCustomHoverName()','s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)'),
 ('EquipmentSlot.Type.ARMOR','EquipmentSlot.Type.HUMANOID_ARMOR'),
 ('net.minecraft.world.entity.LivingEntity.getEquipmentSlotForItem(','Port.slot('),(EH+'hasBindingCurse(','Port.binding('),
 ('        var m = s.getAttributeModifiers(e);\n',''),
 ('m.get('+AT+'ARMOR).stream().mapToDouble(x -> x.getAmount()).sum()','Port.bonus(s, e, '+AT+'ARMOR)'),
 ('m.get('+AT+'ARMOR_TOUGHNESS).stream().mapToDouble(x -> x.getAmount()).sum()','Port.bonus(s, e, '+AT+'ARMOR_TOUGHNESS)'),
 (EH+'getItemEnchantmentLevel('+EN+'ALL_DAMAGE_PROTECTION, s)','Port.level('+EN+'PROTECTION, s)'),
 (EH+'getItemEnchantmentLevel('+EN+'BLOCK_EFFICIENCY, s)','Port.level('+EN+'EFFICIENCY, s)'),
 ('s.hasTag()','!s.isComponentsPatchEmpty()'),('!p.getInventory().getItem(i).isEdible()','!Port.edible(p.getInventory().getItem(i))'))
ed('Lag.java',('getUser().getGameProfile().getId()','getUser().getProfileId()'))
ed('Logo.java',
 ('b = Tesselator.getInstance().getBuilder();\n        b.begin(','b = Tesselator.getInstance().begin('),
 ('BufferUploader.drawWithShader(b.end());','MeshData d = b.build(); if (d != null) BufferUploader.drawWithShader(d);'),
 ('b.vertex(m, x, y, 0).color(','b.addVertex(m, x, y, 0).setColor('),('* 255)).endVertex();','* 255));'))
ed('Loot.java',('isSameItemSameTags','isSameItemSameComponents'))
ed('MenuScreen.java',('new net.minecraft.resources.ResourceLocation(m)','net.minecraft.resources.ResourceLocation.parse(m)'),
 ('mouseScrolled(double x, double y, double d)','mouseScrolled(double x, double y, double side, double d)'),('super.mouseScrolled(x, y, d)','super.mouseScrolled(x, y, side, d)'),
 ('else renderBackground(g);','else renderTransparentBackground(g);'),
 ('    @Override public void tick() { if (box != null) box.tick(); }\n','    /** The game now draws a blurred background from super.render, which would cover the panel. render() draws its own. */\n    @Override public void renderBackground(GuiGraphics g, int mx, int my, float dt) { }\n'))
ed('Places.java',('Tags.Blocks.STONE)','Tags.Blocks.STONES)'),('Tags.Blocks.NETHERRACK)','Tags.Blocks.NETHERRACKS)'),('Tags.Blocks.COBBLESTONE)','Tags.Blocks.COBBLESTONES)'),('Tags.Blocks.SANDSTONE)','Tags.Blocks.SANDSTONE_BLOCKS)'),('Tags.Blocks.OBSIDIAN)','Tags.Blocks.OBSIDIANS)'),
 ('"forge:ores_in_ground','"c:ores_in_ground'),('getNamespace().equals("forge")','getNamespace().equals("c")'),('"forge/biome_modifier"','"neoforge/biome_modifier"'))
ed('Moves.java',('p.maxUpStep() != 1.05f','Port.step(p) != 1.05f'),('p.setMaxUpStep(step','Port.step(p, step'))
ed('Pack.java',('net.minecraft.nbt.CompoundTag tag','net.minecraft.core.component.DataComponentPatch tag'),('s.getTag() == null ? null : s.getTag().copy()','s.getComponentsPatch()'),('s.getTag()','s.getComponentsPatch()'))
ed('Pots.java',('s.isEdible()','Port.edible(s)'),('"forge:tools/wrench"','"c:tools/wrench"'),('"forge:wrenches"','"c:wrenches"'))
ed('Ranged.java',(EH+'getItemEnchantmentLevel('+EN+'INFINITY_ARROWS, s)','Port.level('+EN+'INFINITY, s)'))
ed('Reconnect.java',('server, false);','server, false, null);'))
ed('Report.java',('p.getStepHeight()','p.maxUpStep()'),('", Forge ").append(ver(mods, "forge"))','", NeoForge ").append(ver(mods, "neoforge"))'))
ed('Shift.java',('EquipmentSlot.Type.ARMOR','EquipmentSlot.Type.HUMANOID_ARMOR'))
C='net.neoforged.neoforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER'; B='net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK'
ed('Storage.java',('            var h = e == null ? null : e.getCapability('+C+', at.side()).resolve().or(() -> e.getCapability('+C+').resolve()).orElse(null);',
 '            var h = e == null ? null : p.level().getCapability('+B+', at.pos(), at.side()); if (h == null && e != null) h = p.level().getCapability('+B+', at.pos(), null);'),
 ('LivingEntity.getEquipmentSlotForItem(','Port.slot('))
ed('Terrain.java',('s.isPathfindable(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, PathComputationType.LAND)','s.isPathfindable(PathComputationType.LAND)'))
ed('MapLink.java',('    static boolean linked;','    // TODO: JourneyMap for 1.21.1 is version 6, whose events are found another way (journeymap.api.v2), so its map gets no Vanta buttons yet. hook() just notes that.\n    static boolean linked;'))
ed('Extras.java',('        asked = true; if (!artifacts()) return;','        asked = true; if (!artifacts()) return; // TODO: these are the 1.20.1 names inside Artifacts; if the 1.21.1 version differs, Cloud in a Bottle is just not used'))
