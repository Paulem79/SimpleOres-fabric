package net.paulem.simpleores.neoforge;

//? if neoforge {
/*import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.paulem.simpleores.ModModelPredicateProvider;
import net.paulem.simpleores.SimpleOres;
import net.paulem.simpleores.tooltip.TooltipItem;
//? if containsBucket && !hasBucketlib {
/^import net.paulem.simpleores.bucket.renderer.CopperBucketItemSpecialRenderer;
import net.paulem.simpleores.bucket.renderer.CopperEmptyBucketItemSpecialRenderer;
import net.paulem.sclib.SCId;
^///?}
//? if containsBucket && !hasBucketlib && >=26.4 {
/^import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
^///?}
//? if containsBucket && !hasBucketlib && <26.4 {
/^import net.neoforged.neoforge.client.event.RegisterItemModelsEvent;
^///?}

// The config screen of MidnightLib is registered by MidnightLib itself
@Mod(value = SimpleOres.MOD_ID, dist = Dist.CLIENT)
public class SimpleOresNeoForgeClient {
	public SimpleOresNeoForgeClient(IEventBus modBus) {
		// Item properties are not thread safe
		modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(ModModelPredicateProvider::registerModModels));

		//? if containsBucket && !hasBucketlib && >=26.4 {
		/^modBus.addListener(RegisterEvent.class, event -> {
			event.register(BuiltInClientRegistries.ITEM_MODEL_TYPE.key(), SCId.of(SimpleOres.MOD_ID, "copper_bucket_renderer"), () -> CopperBucketItemSpecialRenderer.Unbaked.MAP_CODEC);
			event.register(BuiltInClientRegistries.ITEM_MODEL_TYPE.key(), SCId.of(SimpleOres.MOD_ID, "empty_copper_bucket_renderer"), () -> CopperEmptyBucketItemSpecialRenderer.Unbaked.MAP_CODEC);
		});
		^///?}

		//? if containsBucket && !hasBucketlib && <26.4 {
		/^modBus.addListener(RegisterItemModelsEvent.class, event -> {
			event.register(SCId.of(SimpleOres.MOD_ID, "copper_bucket_renderer"), CopperBucketItemSpecialRenderer.Unbaked.MAP_CODEC);
			event.register(SCId.of(SimpleOres.MOD_ID, "empty_copper_bucket_renderer"), CopperEmptyBucketItemSpecialRenderer.Unbaked.MAP_CODEC);
		});
		^///?}

		NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class, event -> {
			if(event.getItemStack().getItem() instanceof TooltipItem tooltipItem) {
				tooltipItem.appendClientTooltip(event.getItemStack(), new TooltipItem.TooltipAccept(event.getToolTip()));
			}
		});
	}
}
*///?}
