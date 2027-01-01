import re,glob
for p in glob.glob('src/main/java/dev/vanta/*Test.java'):
    f=open(p).read()
    f=f.replace('import net.neoforged.neoforge.event.TickEvent;','import net.neoforged.neoforge.client.event.ClientTickEvent;')
    f=f.replace('@Mod.EventBusSubscriber(','@net.neoforged.fml.common.EventBusSubscriber(')
    f=re.sub(r'\(TickEvent\.ClientTickEvent e\)','(ClientTickEvent.Post e)',f)
    f=re.sub(r'e\.phase != TickEvent\.Phase\.END \|\| ','',f); f=f.replace('if (e.phase != TickEvent.Phase.END) return;','')
    f=re.sub(r'(createWorldDimensions\(\))\)',r'\1, new net.minecraft.client.gui.screens.TitleScreen())',f)
    f=re.sub(r'\.setHoverName\(',r'.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, ',f)
    f=f.replace('setSecondsOnFire(','igniteForSeconds(').replace('Enchantments.BLOCK_EFFICIENCY','Enchantments.EFFICIENCY').replace('Enchantments.BLOCK_FORTUNE','Enchantments.FORTUNE').replace('Enchantments.ALL_DAMAGE_PROTECTION','Enchantments.PROTECTION').replace('.getEnchantmentTags()','.getEnchantments()')
    f=re.sub(r'\.enchant\((net\.minecraft\.world\.item\.enchantment\.)?Enchantments\.(\w+)',r'.enchant(Port.holder(net.minecraft.world.item.enchantment.Enchantments.\2)',f)
    f=f.replace('LivingEntity.getEquipmentSlotForItem(','Port.slot(')
    open(p,'w').write(f)
f=open('src/main/java/dev/vanta/Port.java').read()
if 'holder(ResourceKey' not in f:
    k=f.rindex('}'); f=f[:k]+'    static Holder<Enchantment> holder(ResourceKey<Enchantment> k) { return registry().getHolderOrThrow(k); }\n}\n'; open('src/main/java/dev/vanta/Port.java','w').write(f)
