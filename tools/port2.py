import re,glob,os
D='src/main/java/dev/vanta/'
R=[]
def edit(n,*rs):
    f=open(D+n+'.java').read()
    for a,b in rs:
        if f.count(a)<1: print('MISSING',n,a[:110]); continue
        f=f.replace(a,b)
    open(D+n+'.java','w').write(f)
# everywhere
for p in glob.glob(D+'*.java'):
    n=os.path.basename(p)[:-5]
    if n.endswith('Test') or n=='Port': continue
    f=open(p).read(); o=f
    f=re.sub(r'!((?:[A-Za-z_]\w*(?:\([^()]*\))?\.)*[A-Za-z_]\w*(?:\([^()]*\))?)\.hasTag\(\)',r'\1.isComponentsPatchEmpty()',f)
    f=re.sub(r'((?:[A-Za-z_]\w*(?:\([^()]*\))?\.)*[A-Za-z_]\w*(?:\([^()]*\))?)\.hasTag\(\)',r'!\1.isComponentsPatchEmpty()',f)
    f=re.sub(r'(?<![\w.])([a-z]\w*)\.isEdible\(\)',r'Port.edible(\1)',f)
    f=f.replace('getBlockReach()','blockInteractionRange()').replace('getEntityReach()','entityInteractionRange()')
    f=re.sub(r'\bItems\.SCUTE\b','Items.TURTLE_SCUTE',f); f=re.sub(r'\b(Items|Blocks)\.GRASS\b',r'\1.SHORT_GRASS',f)
    f=f.replace('LivingEntity.getEquipmentSlotForItem(','Port.slot(').replace('i instanceof HorseArmorItem','i instanceof AnimalArmorItem').replace('s.is(ItemTags.TOOLS)','s.is(net.neoforged.neoforge.common.Tags.Items.TOOLS)')
    if 'ChunkStatus' in f and 'chunk.status' not in f: f=f.replace('\nimport net.minecraft','\nimport net.minecraft.world.level.chunk.status.ChunkStatus;\nimport net.minecraft',1)
    if f!=o: open(p,'w').write(f)
edit('Home',('net.minecraft.resources.ResourceLocation.isValidResourceLocation(a[0])','net.minecraft.resources.ResourceLocation.tryParse(a[0]) != null'))
edit('Cook',('EnchantmentHelper.getItemEnchantmentLevel(Enchantments.FIRE_ASPECT, s)','Port.level(Enchantments.FIRE_ASPECT, s)'))
edit('Craft',('List<Recipe<?>> all = new ArrayList<>(m.getRecipes());','List<RecipeHolder<?>> all = new ArrayList<>(m.getRecipes());'),('for (Recipe<?> r : all) try {','for (RecipeHolder<?> held : all) try { Recipe<?> r = held.value();'),('r.getId()','held.id()'),('Worth.index(all, access)','Worth.index(all.stream().<Recipe<?>>map(RecipeHolder::value).toList(), access)'),
 ('if (e.getKey().isEdible() && !e.getKey().getFoodProperties().getEffects().stream().anyMatch(x -> !x.getFirst().getEffect().isBeneficial()))','if (Port.edible(new ItemStack(e.getKey())) && !new ItemStack(e.getKey()).getFoodProperties(null).effects().stream().anyMatch(x -> !x.effect().getEffect().value().isBeneficial()))'),
 ('p.getMainHandItem().getTag()','p.getMainHandItem().getComponentsPatch()'),('net.neoforged.neoforge.common.ForgeHooks.getBurnTime(s, RecipeType.SMELTING)','s.getBurnTime(RecipeType.SMELTING)'))
edit('Ovens',('new SimpleContainer(new ItemStack(i))','new SingleRecipeInput(new ItemStack(i))'))
edit('Crops',('b instanceof StemGrownBlock','b == Blocks.PUMPKIN || b == Blocks.MELON'),('s.getBlock().getCloneItemStack(l, b, s)','s.getBlock().getCloneItemStack((LevelReader) l, b, s)'))
edit('Goal',('List<Recipe<?>> all = new ArrayList<>(m.getRecipes());','List<RecipeHolder<?>> all = new ArrayList<>(m.getRecipes());'),('static Make make(Recipe<?> r, RegistryAccess','static Make make(RecipeHolder<?> held, RegistryAccess'),('        ItemStack out = r.getResultItem(access); boolean craft','        Recipe<?> r = held.value(); ItemStack out = r.getResultItem(access); boolean craft'),('r.getId()','held.id()'))
edit('Duel',('import net.neoforged.neoforge.event.TickEvent;','import net.neoforged.neoforge.client.event.ClientTickEvent;'),
 ('FMLJavaModLoadingContext.get().getModEventBus()','Vanta.bus'),('Fighter.unwatch(e.getConfig())','Fighter.unwatch(e.getConfig().getFullPath())'),('ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT','ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.CLIENT'),
 ('NeoForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> { if (e.phase == TickEvent.Phase.START) safely(Duel::always); else { var p = Minecraft.getInstance().player; if (p != null) speed = p.getDeltaMovement(); } });','NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre e) -> safely(Duel::always)); NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> { var p = Minecraft.getInstance().player; if (p != null) speed = p.getDeltaMovement(); });'),
 ('for (var e : net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantments(s).entrySet()) if (e.getKey() instanceof net.minecraft.world.item.enchantment.ProtectionEnchantment) v += e.getValue() * 0.7; return v;','return v + 0.7 * Port.protection(s);'),
 ('net.minecraft.world.item.enchantment.EnchantmentHelper.hasBindingCurse(','Port.binding('),('EquipmentSlot.byTypeAndIndex(EquipmentSlot.Type.HUMANOID_ARMOR, k)','new EquipmentSlot[]{EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD}[k]'))
edit('DuelBoom',('n = CombatRules.getDamageAfterAbsorb(n, e.getArmorValue(),','n = CombatRules.getDamageAfterAbsorb(e, n, l.damageSources().explosion(null, null), e.getArmorValue(),'),('EnchantmentHelper.getDamageProtection(e.getArmorSlots(), l.damageSources().explosion(null, null))','Port.blast(e)'),('new AABB(b, b.offset(1, 3, 1))','new AABB(b).expandTowards(0, 2, 0)'))
edit('DuelBow',('CrossbowItem.getChargeDuration(w)','CrossbowItem.getChargeDuration(w, p)'))
edit('DuelSight',('float dt = e.getPartialTick();','float dt = e.getPartialTick().getGameTimeDeltaPartialTick(false);'),('var tess = Tesselator.getInstance(); var v = tess.getBuilder();',''),
 ('v.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);','var v = Tesselator.getInstance().begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);'),
 ('tess.end();','var built = v.build(); if (built != null) BufferUploader.drawWithShader(built);'),
 ('v.vertex(m.pose(), (float) x.x, (float) x.y, (float) x.z).color(c >> 16 & 255, c >> 8 & 255, c & 255, 255).normal(m.normal(), (float) n.x, (float) n.y, (float) n.z).endVertex();','v.addVertex(m, (float) x.x, (float) x.y, (float) x.z).setColor(c >> 16 & 255, c >> 8 & 255, c & 255, 255).setNormal(m, (float) n.x, (float) n.y, (float) n.z);'))
edit('Where',('var tess = com.mojang.blaze3d.vertex.Tesselator.getInstance(); var v = tess.getBuilder();',''),('v.begin(com.mojang','var v = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang'),('tess.end();','var built = v.build(); if (built != null) com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(built);'))
edit('Eater',('for (Pair<MobEffectInstance, Float> e : f.getEffects()) if (e.getFirst().getEffect().getCategory()','for (var e : f.effects()) if (e.effect().getEffect().value().getCategory()'),('f.getNutrition() * (1 + f.getSaturationModifier())','f.nutrition() + f.saturation()'))
edit('Extras',('((net.neoforged.neoforge.common.util.LazyOptional<?>) inventory.invoke(null, p)).resolve().orElse(null)','((java.util.Optional<?>) inventory.invoke(null, p)).orElse(null)'))
edit('Gear',('var e = s.getCapability(ForgeCapabilities.ENERGY).resolve();\n        return e.isEmpty() || e.get().getMaxEnergyStored() <= 0 || e.get().getEnergyStored() > e.get().getMaxEnergyStored() / 20;','var e = s.getCapability(Capabilities.EnergyStorage.ITEM);\n        return e == null || e.getMaxEnergyStored() <= 0 || e.getEnergyStored() > e.getMaxEnergyStored() / 20;'))
edit('Jei',('if (!(call(lay, api, "getRecipe") instanceof Recipe<?> r)) continue; Craft.Way w = Craft.way(r.getId());','if (!(call(lay, api, "getRecipe") instanceof net.minecraft.world.item.crafting.RecipeHolder<?> held)) continue; Recipe<?> r = held.value(); Craft.Way w = Craft.way(held.id());'),('r.getId()','held.id()'))
edit('MenuScreen',('b.moveCursorTo(at);','b.moveCursorTo(at, false);'),('Component.translatable(e.getDescriptionId()).getString()','e.description().getString()'),('!o.isCompatibleWith(e)','!Port.together(o, e)'))
edit('Nbt',('new NbtAccounter(3L << 30)','NbtAccounter.create(3L << 30)'))
edit('Places',('loot_tables/entities','loot_table/entities'),('forge/biome_modifier','neoforge/biome_modifier'))
edit('Worth',('net.minecraft.world.item.alchemy.PotionBrewing.isIngredient(s)','(net.minecraft.client.Minecraft.getInstance().level != null && net.minecraft.client.Minecraft.getInstance().level.potionBrewing().isIngredient(s))'),
 ('s.getTag().size() == (s.getTag().contains("Damage") ? 1 : 0)','s.getComponentsPatch().size() == (s.isDamaged() ? 1 : 0)'))
edit('Infuse',('private static Enchantment ench(String s) { return BuiltInRegistries.ENCHANTMENT.get(ResourceLocation.parse(s)); }','private static Enchantment ench(String s) { return Port.ench(s); }'),
 ('s.getEnchantmentTags()','s.getEnchantments()'),('item.getEnchantmentTags()','item.getEnchantments()'),('EnchantmentHelper.getEnchantments(s)','Port.enchants(s)'),('e.getFullname(n).getString()','Port.name(e, n)'),
 ('!e.getKey().isCompatibleWith(x)','!Port.together(e.getKey(), x)'),
 ('for (Enchantment e : BuiltInRegistries.ENCHANTMENT) if (Gear.safely(() -> !e.isCurse() && (e.canEnchant(s) || s.canApplyAtEnchantingTable(e)))) l.add(e);','for (Enchantment e : Port.enchantments()) if (Gear.safely(() -> !Port.curse(e) && (e.canEnchant(s) || s.supportsEnchantment(Port.holder(e))))) l.add(e);'),
 ('net.minecraft.network.chat.Component.translatable(e.getDescriptionId()).getString()','e.description().getString()'),
 ('"sweeping"','"sweeping_edge"'))
f=open(D+'Infuse.java').read()
i=f.index('        try {\n            Class<?> m = Class.forName(MENU);'); j=f.index('        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { send = null; RunLog.add("I can\'t use this version')
f=f[:i]+'''        try {
            Class<?> m = Class.forName(MENU), op = Class.forName("fuzs.enchantinginfuser.network.client.ServerboundEnchantmentLevelMessage$Operation"); send = m.getMethod("clickClientEnchantmentLevelButton", net.minecraft.core.Holder.class, int.class, op);
            most = m.getMethod("getAvailableEnchantmentLevel", net.minecraft.core.Holder.class); cost = m.getMethod("getEnchantingCost"); valid = m.getMethod("getAllEnchantments"); level = m.getMethod("getItemEnchantments"); more = op.getField("ADD").get(null); less = op.getField("REMOVE").get(null);
'''+f[j:]
f=f.replace('private static Object wire; private static Constructor<?> message;','private static Object more, less;')
i=f.index('    private static int click(LocalPlayer p, Enchantment e, boolean up)'); j=f.index('    // ---------------------------------------------------------------- where it stands')
f=f[:i]+'''    private static int click(LocalPlayer p, Enchantment e, boolean up) throws ReflectiveOperationException {
        int n = offered(p).getOrDefault(e, 0) + (up ? 1 : -1); if (n < 0) return -1; send.invoke(p.containerMenu, Port.holder(e), n, up ? more : less); return offered(p).getOrDefault(e, 0) == n ? n : -1; // the mod tells the server itself
    }
    /** Everything the infuser could put on it, and the level it's at right now */
    @SuppressWarnings("unchecked") private static Map<Enchantment, Integer> offered(LocalPlayer p) throws ReflectiveOperationException {
        var now = (net.minecraft.world.item.enchantment.ItemEnchantments) level.invoke(p.containerMenu); Map<Enchantment, Integer> m = new LinkedHashMap<>(); for (var h : (Set<net.minecraft.core.Holder<Enchantment>>) valid.invoke(p.containerMenu)) m.put(h.value(), now.getLevel(h)); return m;
    }
    private static int top(LocalPlayer p, Enchantment e) throws ReflectiveOperationException { return (Integer) most.invoke(p.containerMenu, Port.holder(e)); }

'''+f[j:]
open(D+'Infuse.java','w').write(f)
f=open(D+'Port.java').read()
if 'static Enchantment ench' not in f:
    k=f.rindex('}')
    f=f[:k]+'''    // Enchantments are data now, so all of this needs a world
    private static net.minecraft.core.Registry<Enchantment> registry() { var l = Minecraft.getInstance().level; return l == null ? null : l.registryAccess().registryOrThrow(Registries.ENCHANTMENT); }
    static Enchantment ench(String s) { var r = registry(); return r == null ? null : r.get(net.minecraft.resources.ResourceLocation.parse(s)); }
    static java.util.List<Enchantment> enchantments() { var r = registry(); return r == null ? java.util.List.of() : r.stream().toList(); }
    static Holder<Enchantment> holder(Enchantment e) { return registry().wrapAsHolder(e); }
    static boolean curse(Enchantment e) { return holder(e).is(net.minecraft.tags.EnchantmentTags.CURSE); }
    static boolean together(Enchantment a, Enchantment b) { return a == b || Enchantment.areCompatible(holder(a), holder(b)); }
    static String name(Enchantment e, int n) { return Enchantment.getFullname(holder(e), n).getString(); }
    static java.util.Map<Enchantment, Integer> enchants(ItemStack s) { java.util.Map<Enchantment, Integer> m = new java.util.LinkedHashMap<>(); for (var e : EnchantmentHelper.getEnchantmentsForCrafting(s).entrySet()) m.put(e.getKey().value(), e.getIntValue()); return m; }
    /** All kinds of protection on it, added up */
    static int protection(ItemStack s) { return level(Enchantments.PROTECTION, s) + level(Enchantments.BLAST_PROTECTION, s) + level(Enchantments.PROJECTILE_PROTECTION, s) + level(Enchantments.FIRE_PROTECTION, s); }
    /** What armor enchantments take off an explosion */
    static float blast(LivingEntity e) { float n = 0; for (ItemStack s : e.getArmorSlots()) n += level(Enchantments.PROTECTION, s) + 2 * level(Enchantments.BLAST_PROTECTION, s); return Math.min(20, n); }
}
'''
    open(D+'Port.java','w').write(f)
