import re,glob
D='src/main/java/dev/vanta/'
def e(n,*rs):
    f=open(D+n+'.java').read()
    for a,b in rs:
        if a not in f: print('MISSING',n,a[:90]); continue
        f=f.replace(a,b)
    open(D+n+'.java','w').write(f)
for p in glob.glob(D+'*Test.java'):
    f=open(p).read()
    if 'ClientTickEvent.Post' in f and 'event.ClientTickEvent;' not in f: f=f.replace('package dev.vanta;','package dev.vanta;\n\nimport net.neoforged.neoforge.client.event.ClientTickEvent;',1)
    f=f.replace('import net.neoforged.neoforge.common.capabilities.ForgeCapabilities;\n','')
    f=f.replace('", false)','", net.minecraft.client.multiplayer.ServerData.Type.OTHER)') if 'new ServerData(' in f else f
    f=f.replace('net.neoforged.neoforge.client.ForgeHooksClient.onScreenMouseClickedPre(','net.neoforged.neoforge.client.ClientHooks.onScreenMouseClickedPre(')
    open(p,'w').write(f)
e('CostTest',('TickEvent.RenderTickEvent e) { if (e.phase == TickEvent.Phase.END && ','net.neoforged.neoforge.client.event.RenderFrameEvent.Post e) { if ('))
e('PackTest',('    @SubscribeEvent public static void other(TickEvent.PlayerTickEvent e) { if (noStep && e.phase == TickEvent.Phase.START) e.player.setMaxUpStep(0.6f); }','    @SubscribeEvent public static void other(net.neoforged.neoforge.event.tick.PlayerTickEvent.Pre e) { if (noStep) Port.step(e.getEntity(), 0.6f); }\n    static net.neoforged.neoforge.items.IItemHandler items(Level l, BlockPos b, Direction d) { return l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, b, d); }'),
 ('var h = e.getCapability(ForgeCapabilities.ITEM_HANDLER, d).resolve(); if (h.isPresent())','var h = items(l, b, d); if (h != null)'),('h.get()','h'))
e('BreakTest',('mc.clearLevel(new TitleScreen())','mc.disconnect(new TitleScreen())'))
f=open(D+'BuildTest.java').read(); f=re.sub(r'(NbtIo\.writeCompressed\(\w+, dir\.resolve\([^)]*\))\.toFile\(\)',r'\1',f); open(D+'BuildTest.java','w').write(f)
for n in ('ExtraTest','PvpTest'):
    f=open(D+n+'.java').read(); f=re.sub(r'(new (?:net\.minecraft\.world\.entity\.projectile\.)?Arrow\([^;]*?)\);',r'\1, new ItemStack(Items.ARROW), null);',f,1); open(D+n+'.java','w').write(f)
e('FarmTest',('new net.minecraft.world.phys.AABB(o.offset(110, -5, -40), o.offset(220, 10, 60))','net.minecraft.world.phys.AABB.encapsulatingFullBlocks(o.offset(110, -5, -40), o.offset(220, 10, 60))'))
e('InfuseTest',('static int lv(ItemStack s, Enchantment e) { return EnchantmentHelper.getItemEnchantmentLevel(e, s); }','static int lv(ItemStack s, net.minecraft.resources.ResourceKey<Enchantment> e) { return Port.level(e, s); }\n    static Enchantment en(net.minecraft.resources.ResourceKey<Enchantment> k) { return Port.holder(k).value(); }'))
f=open(D+'InfuseTest.java').read(); f=re.sub(r'Map\.of\(([^)]*)\)',lambda m:'Map.of('+re.sub(r'(Enchantments\.\w+)',r'en(\1)',m.group(1))+')',f); open(D+'InfuseTest.java','w').write(f)
e('PvpTest',('new GameProfile(new UUID(7, 7), "Rival"))','new GameProfile(new UUID(7, 7), "Rival"), net.minecraft.server.level.ClientInformation.createDefault())'),('placeNewPlayer(c, foe)','placeNewPlayer(c, foe, net.minecraft.server.network.CommonListenerCookie.createInitial(foe.getGameProfile(), false))'),('x.getMaxStackSize()','x.getDefaultMaxStackSize()'))
f=open(D+'ShelfTest.java').read()
f=re.sub(r'l\(\)\.getChunkAt\(spot\((\w)\)\)\.getBlockEntity\(spot\(\1\)\)\.getCapability\(ForgeCapabilities\.ITEM_HANDLER\)\.ifPresent\(h -> \{',r'java.util.Optional.ofNullable(PackTest.items(l(), spot(\1), null)).ifPresent(h -> {',f)
f=re.sub(r'l\(\)\.getChunkAt\(spot\((\w)\)\)\.getBlockEntity\(spot\(\1\)\)\.getCapability\(ForgeCapabilities\.ITEM_HANDLER\)\.orElseThrow\([^)]*\)',r'PackTest.items(l(), spot(\1), null)',f); open(D+'ShelfTest.java','w').write(f)
