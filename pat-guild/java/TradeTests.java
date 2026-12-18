package patguild;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("patguild")
@PrefixGameTestTemplate(false)
public class TradeTests {
    @GameTest(template="workshop",batch="patguild")
    public static void tray(GameTestHelper h) {
        var p=h.makeMockServerPlayerInLevel();
        try {
            var menu=new Bench.Sort(2,p.getInventory(),ContainerLevelAccess.NULL);
            p.containerMenu=menu;
            h.assertTrue(menu.slots.size()==41,"Wrong slot count");
            var stack=new ItemStack(net.minecraft.world.item.Items.COPPER_INGOT,3);
            menu.getSlot(0).set(stack);
            h.assertTrue(!menu.getSlot(4).mayPlace(stack),"Illegal insertion");
            h.assertTrue(!menu.clickMenuButton(p,1) && menu.clickMenuButton(p,0),"Button id");
            h.assertTrue(!menu.clickMenuButton(p,0),"Overwrote result");
            h.assertTrue(menu.getSlot(0).getItem().getCount()==2 && menu.getSlot(4).getItem().getCount()==1,"Quantity changed");
            menu.quickMoveStack(p,4);
            menu.removed(p);
            h.assertTrue(p.getInventory().countItem(net.minecraft.world.item.Items.COPPER_INGOT)==3,"Lost items");
        } finally {
            p.containerMenu=p.inventoryMenu;
            h.getLevel().getServer().getPlayerList().remove(p);
        }
        h.succeed();
    }
    @GameTest(template="workshop",batch="patguild")
    public static void trade(GameTestHelper h) {
        var id=ResourceLocation.parse("patguild:engineer");
        var job=BuiltInRegistries.VILLAGER_PROFESSION.get(id);
        var bench=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("patguild:bench"));
        var site=PoiTypes.forState(bench.defaultBlockState()).orElseThrow();
        h.assertTrue(site.is(PoiTypeTags.ACQUIRABLE_JOB_SITE) && job.acquirableJobSite().test(site),"Missing workstation");
        var player=h.makeMockPlayer(GameType.SURVIVAL);
        for(int level=1;level<=5;level++) {
            var v=EntityType.VILLAGER.create(h.getLevel());
            v.setVillagerData(v.getVillagerData().setProfession(job).setLevel(level));
            v.setTradingPlayer(player);
            var menu=new MerchantMenu(1,player.getInventory(),v);
            var offers=v.getOffers();
            h.assertTrue(offers.size()==2,"Expected two offers for level "+level);
            for(int i=0;i<2;i++) {
                var offer=offers.get(i);
                menu.setSelectionHint(i);
                menu.getSlot(0).set(offer.getCostA().copy());
                if(!offer.getCostB().isEmpty()) h.assertTrue(!menu.getSlot(2).hasItem(),"Second cost bypassed");
                menu.getSlot(1).set(offer.getCostB().copy());
                h.assertTrue(ItemStack.matches(menu.getSlot(2).getItem(),offer.getResult()),"Wrong result");
                int xp=v.getVillagerXp();
                menu.clicked(2,0,ClickType.PICKUP,player);
                h.assertTrue(ItemStack.matches(menu.getCarried(),offer.getResult()),"Purchase failed");
                menu.setCarried(ItemStack.EMPTY);
                h.assertTrue(offer.getUses()==1 && v.getVillagerXp()>xp && !menu.getSlot(0).hasItem()
                    && !menu.getSlot(1).hasItem(),"Accounting failed");
                offer.setToOutOfStock();
                menu.getSlot(0).set(offer.getCostA().copy());
                menu.getSlot(1).set(offer.getCostB().copy());
                h.assertTrue(!menu.getSlot(2).hasItem(),"Sold beyond stock");
                menu.getSlot(0).set(ItemStack.EMPTY);
                menu.getSlot(1).set(ItemStack.EMPTY);
                v.restock();
                h.assertTrue(offer.getUses()==0,"Restock failed");
            }
        }
        h.succeed();
    }
}
