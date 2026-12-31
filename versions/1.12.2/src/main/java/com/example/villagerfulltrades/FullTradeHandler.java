package com.example.villagerfulltrades;

import java.util.ArrayList;
import java.util.HashMap;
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
import net.minecraftforge.event.village.MerchantTradeOffersEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.VillagerRegistry;

/**
 * Core full-trade compatibility for Minecraft 1.12.2 (Forge).
 *
 * <p>At trade-screen open time every career level up to the villager's current level is sampled through the
 * registered {@code ITradeList} factories. One concrete {@link MerchantRecipe} is kept per distinct
 * player-visible identity (output NBT/count + payment item kinds; highest enchanted-book level per
 * enchantment). The villager's live recipe list is updated in place so tool uses and restock continue to
 * work, and newly reached career levels are appended on level-up.</p>
 */
public final class FullTradeHandler {
    private static final int SAMPLE_MIN = 250;
    private static final int SAMPLE_MAX = 8000;
    private static final int SAMPLE_PATIENCE = 1300;

    private final Map<EntityVillager, Integer> builtLevels = new WeakHashMap<EntityVillager, Integer>();

    @SubscribeEvent
    public void onTradeOffers(MerchantTradeOffersEvent event) {
        if (!(event.getMerchant() instanceof EntityVillager)) {
            return;
        }
        EntityVillager villager = (EntityVillager) event.getMerchant();
        if (villager.world == null || villager.world.isRemote) {
            return;
        }
        MerchantRecipeList live = event.getList();
        if (live == null) {
            return;
        }
        int[] career = readCareer(villager);
        if (career == null) {
            return;
        }
        int careerId = career[0];
        int level = Math.max(1, career[1]);
        Integer built = this.builtLevels.get(villager);
        boolean rebuild = built == null || built.intValue() > level || built.intValue() == 0;
        int fromLevel = rebuild ? 1 : built.intValue() + 1;
        if (!rebuild && built.intValue() == level) {
            return;
        }
        VillagerRegistry.VillagerCareer villagerCareer;
        try {
            villagerCareer = villager.getProfessionForge().getCareer(Math.max(0, careerId - 1));
        } catch (RuntimeException e) {
            return;
        }
        if (villagerCareer == null) {
            return;
        }
        List<MerchantRecipe> additions = new ArrayList<MerchantRecipe>();
        for (int lvl = fromLevel; lvl <= level; lvl++) {
            List<EntityVillager.ITradeList> trades = villagerCareer.getTrades(lvl - 1);
            if (trades == null) {
                continue;
            }
            List<MerchantRecipe> sampled = sampleLevel(villager, trades, lvl);
            additions.addAll(sampled);
        }
        if (rebuild) {
            live.clear();
        }
        // De-duplicate against what is already visible (e.g. a higher book level supersedes a lower one).
        List<MerchantRecipe> merged = new ArrayList<MerchantRecipe>(live);
        for (MerchantRecipe recipe : additions) {
            mergeRecipe(merged, recipe);
        }
        live.clear();
        live.addAll(merged);
        this.builtLevels.put(villager, Integer.valueOf(level));
    }

    private static int[] readCareer(EntityVillager villager) {
        try {
            NBTTagCompound tag = new NBTTagCompound();
            villager.writeEntityToNBT(tag);
            if (!tag.hasKey("ProfessionName")) {
                return null;
            }
            int career = tag.getInteger("Career");
            int level = tag.getInteger("CareerLevel");
            if (career <= 0 || level <= 0) {
                return null;
            }
            return new int[]{career, level};
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static List<MerchantRecipe> sampleLevel(EntityVillager villager, List<EntityVillager.ITradeList> trades, int level) {
        List<MerchantRecipe> out = new ArrayList<MerchantRecipe>();
        for (int idx = 0; idx < trades.size(); idx++) {
            EntityVillager.ITradeList listing = trades.get(idx);
            if (listing == null) {
                continue;
            }
            Random random = new Random(0x57A4DE2L ^ (level * 131L) ^ (idx * 0x9E3779B97F4A7C15L));
            LinkedHashMap<String, MerchantRecipe> distinct = new LinkedHashMap<String, MerchantRecipe>();
            int stale = 0;
            int samples = 0;
            MerchantRecipeList temp = new MerchantRecipeList();
            while (samples < SAMPLE_MAX) {
                temp.clear();
                try {
                    listing.addMerchantRecipe(villager, temp, random);
                } catch (RuntimeException e) {
                    break;
                }
                samples++;
                boolean added = false;
                for (int i = 0; i < temp.size(); i++) {
                    MerchantRecipe recipe = temp.get(i);
                    if (recipe == null || recipe.getItemToSell() == null || recipe.getItemToSell().isEmpty()) {
                        continue;
                    }
                    String key = identityKey(recipe);
                    if (!distinct.containsKey(key)) {
                        distinct.put(key, copyPrototype(recipe));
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
            out.addAll(distinct.values());
        }
        return out;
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
        Item second = recipe.getSecondItemToBuy().isEmpty() ? null : recipe.getSecondItemToBuy().getItem();
        return sell.getItem().getRegistryName() + "|" + sell.getCount() + "|" + nbt + "|"
                + recipe.getItemToBuy().getItem().getRegistryName() + "|"
                + (second == null ? "" : second.getRegistryName());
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
