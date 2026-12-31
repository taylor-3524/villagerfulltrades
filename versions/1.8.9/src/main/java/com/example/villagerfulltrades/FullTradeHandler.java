package com.example.villagerfulltrades;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.village.MerchantRecipe;
import net.minecraft.village.MerchantRecipeList;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Core full-trade compatibility for Minecraft 1.8.9 (Forge).
 *
 * <p>Vanilla 1.8.9 stores all trade lists in {@code EntityVillager.DEFAULT_TRADE_LIST_MAP}. On server-side
 * interaction with a villager, every {@code ITradeList} up to the villager's current career level is sampled
 * deterministically and expanded into one concrete recipe per distinct player-visible identity (output
 * NBT/count + payment item kinds, highest enchanted-book level per enchantment). The live recipe list is
 * replaced/updated in place so uses and restocking keep working.</p>
 */
public final class FullTradeHandler {
    private static final int SAMPLE_MIN = 250;
    private static final int SAMPLE_MAX = 8000;
    private static final int SAMPLE_PATIENCE = 1300;

    private final Map<EntityVillager, String> builtKeys = new WeakHashMap<EntityVillager, String>();
    private Field tradeMapField;
    private Field buyingListField;

    @SubscribeEvent
    public void onEntityJoin(EntityJoinWorldEvent event) {
        if (event.world == null || event.world.isRemote) {
            return;
        }
        if (event.entity instanceof EntityVillager) {
            expand((EntityVillager) event.entity);
        }
    }

    @SuppressWarnings("unchecked")
    private void expand(EntityVillager villager) {
        int profession = villager.getProfession();
        if (profession < 0 || profession > 4) {
            return;
        }
        NBTTagCompound tag = new NBTTagCompound();
        villager.writeEntityToNBT(tag);
        int career = tag.getInteger("Career");
        int level = tag.getInteger("CareerLevel");
        if (career <= 0 || level <= 0) {
            return;
        }
        String key = profession + ":" + career + ":" + level;
        String previous = this.builtKeys.get(villager);
        if (key.equals(previous)) {
            return;
        }
        int fromLevel = 1;
        boolean rebuild = true;
        if (previous != null) {
            String[] parts = previous.split(":");
            if (parts.length == 3 && parts[0].equals(String.valueOf(profession)) && parts[1].equals(String.valueOf(career))) {
                int oldLevel = Integer.parseInt(parts[2]);
                if (oldLevel < level) {
                    fromLevel = oldLevel + 1;
                    rebuild = false;
                }
            }
        }
        EntityVillager.ITradeList[][][][] map;
        MerchantRecipeList live;
        try {
            if (this.tradeMapField == null) {
                this.tradeMapField = ReflectionHelper.findField(EntityVillager.class, "field_175561_bA");
                this.buyingListField = ReflectionHelper.findField(EntityVillager.class, "field_70963_i");
            }
            map = (EntityVillager.ITradeList[][][][]) this.tradeMapField.get(null);
            live = (MerchantRecipeList) this.buyingListField.get(villager);
        } catch (Exception e) {
            return;
        }
        if (map == null || profession >= map.length) {
            return;
        }
        EntityVillager.ITradeList[][][] byCareer = map[profession];
        if (byCareer == null || career - 1 >= byCareer.length) {
            return;
        }
        EntityVillager.ITradeList[][] byLevel = byCareer[career - 1];
        if (byLevel == null) {
            return;
        }
        if (live == null) {
            live = new MerchantRecipeList();
        }
        List<MerchantRecipe> additions = new ArrayList<MerchantRecipe>();
        for (int lvl = fromLevel; lvl <= level && lvl - 1 < byLevel.length; lvl++) {
            EntityVillager.ITradeList[] listings = byLevel[lvl - 1];
            if (listings == null) {
                continue;
            }
            for (int idx = 0; idx < listings.length; idx++) {
                EntityVillager.ITradeList listing = listings[idx];
                if (listing == null) {
                    continue;
                }
                Random random = new Random(0x57A4DE2L ^ (lvl * 131L) ^ (idx * 0x9E3779B97F4A7C15L));
                LinkedHashMap<String, MerchantRecipe> distinct = new LinkedHashMap<String, MerchantRecipe>();
                int stale = 0;
                int samples = 0;
                MerchantRecipeList temp = new MerchantRecipeList();
                while (samples < SAMPLE_MAX) {
                    temp.clear();
                    try {
                        listing.modifyMerchantRecipeList(temp, random);
                    } catch (RuntimeException e) {
                        break;
                    }
                    samples++;
                    boolean added = false;
                    for (int i = 0; i < temp.size(); i++) {
                        MerchantRecipe recipe = temp.get(i);
                        if (recipe == null || recipe.getItemToSell() == null || recipe.getItemToSell().stackSize <= 0) {
                            continue;
                        }
                        String ikey = identityKey(recipe);
                        if (!distinct.containsKey(ikey)) {
                            distinct.put(ikey, copyPrototype(recipe));
                            added = true;
                        }
                    }
                    if (samples >= SAMPLE_MIN) {
                        stale = added ? 0 : stale + 1;
                        if (stale >= SAMPLE_PATIENCE) {
                            break;
                        }
                    }
                }
                additions.addAll(distinct.values());
            }
        }
        List<MerchantRecipe> merged = new ArrayList<MerchantRecipe>();
        if (!rebuild) {
            merged.addAll(live);
        }
        for (int i = 0; i < additions.size(); i++) {
            mergeRecipe(merged, additions.get(i));
        }
        live.clear();
        live.addAll(merged);
        try {
            this.buyingListField.set(villager, live);
        } catch (Exception e) {
            return;
        }
        this.builtKeys.put(villager, key);
    }

    private static MerchantRecipe copyPrototype(MerchantRecipe recipe) {
        return new MerchantRecipe(
                recipe.getItemToBuy().copy(),
                recipe.getSecondItemToBuy().copy(),
                recipe.getItemToSell().copy(),
                0,
                Math.max(1, recipe.getMaxTradeUses())
        );
    }

    private static String identityKey(MerchantRecipe recipe) {
        ItemStack sell = recipe.getItemToSell();
        String nbt = sell.getTagCompound() == null ? "" : sell.getTagCompound().toString();
        String second = recipe.getSecondItemToBuy() == null || recipe.getSecondItemToBuy().stackSize <= 0
                ? "" : String.valueOf(Item.itemRegistry.getNameForObject(recipe.getSecondItemToBuy().getItem()));
        return Item.itemRegistry.getNameForObject(sell.getItem()) + "|" + sell.stackSize + "|" + nbt + "|"
                + Item.itemRegistry.getNameForObject(recipe.getItemToBuy().getItem()) + "|" + second;
    }

    private static void mergeRecipe(List<MerchantRecipe> merged, MerchantRecipe recipe) {
        String enchant = singleBookEnchantment(recipe.getItemToSell());
        if (enchant != null) {
            for (int i = 0; i < merged.size(); i++) {
                MerchantRecipe existing = merged.get(i);
                if (enchant.equals(singleBookEnchantment(existing.getItemToSell()))) {
                    if (bookLevel(existing.getItemToSell()) >= bookLevel(recipe.getItemToSell())) {
                        return;
                    }
                    merged.remove(i);
                    break;
                }
            }
        }
        String key = identityKey(recipe);
        for (int i = 0; i < merged.size(); i++) {
            if (key.equals(identityKey(merged.get(i)))) {
                return;
            }
        }
        merged.add(recipe);
    }

    private static String singleBookEnchantment(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) {
            return null;
        }
        NBTTagList list = tag.getTagList("StoredEnchantments", 10);
        if (list.tagCount() != 1) {
            return null;
        }
        String id = list.getCompoundTagAt(0).getString("id");
        return id.isEmpty() ? null : id;
    }

    private static int bookLevel(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) {
            return -1;
        }
        NBTTagList list = tag.getTagList("StoredEnchantments", 10);
        if (list.tagCount() == 0) {
            return -1;
        }
        return list.getCompoundTagAt(0).getShort("lvl");
    }
}
