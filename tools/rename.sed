s/net\.minecraftforge\.fml\.javafmlmod\.FMLJavaModLoadingContext/net.neoforged.fml.ModLoadingContext/g
s/net\.minecraftforge\.common\.ForgeConfigSpec/net.neoforged.neoforge.common.ModConfigSpec/g
s/\bForgeConfigSpec\b/ModConfigSpec/g
s/net\.minecraftforge\.common\.MinecraftForge/net.neoforged.neoforge.common.NeoForge/g
s/\bMinecraftForge\b/NeoForge/g
s/net\.minecraftforge\.fml/net.neoforged.fml/g
s/net\.minecraftforge\.api\.distmarker/net.neoforged.api.distmarker/g
s/net\.minecraftforge\.eventbus\.api/net.neoforged.bus.api/g
s/net\.minecraftforge\./net.neoforged.neoforge./g
s/net\.minecraft\.world\.level\.chunk\.ChunkStatus/net.minecraft.world.level.chunk.status.ChunkStatus/g
s/new (net\.minecraft\.resources\.)?ResourceLocation\(([^(),]*(\([^()]*\))?[^(),]*)\)/\1ResourceLocation.parse(\2)/g
s/new (net\.minecraft\.resources\.)?ResourceLocation\(/\1ResourceLocation.fromNamespaceAndPath(/g
s/ResourceLocation::new/ResourceLocation::parse/g
s/isSameItemSameTags/isSameItemSameComponents/g
s/EquipmentSlot\.Type\.ARMOR/EquipmentSlot.Type.HUMANOID_ARMOR/g
s/\b([a-z]+)\.hasCustomHoverName\(\)/\1.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)/g
