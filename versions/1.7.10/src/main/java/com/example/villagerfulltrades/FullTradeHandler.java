package com.example.villagerfulltrades;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;
import java.util.WeakHashMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.village.MerchantRecipe;
import net.minecraft.village.MerchantRecipeList;
import net.minecraftforge.event.entity.player.EntityInteractEvent;

/**
 * Core full-trade compatibility for Minecraft 1.7.10 (Forge).
 *
 * <p>1.7.10 has no career levels and generates its villager offers through one randomized method per
 * interact/open. On server-side interaction the vanilla generator is sampled deterministically thousands
 * of times; every distinct player-visible recipe identity found is merged into the villager's live recipe
 * list, keeping the highest enchanted-book level per enchantment. The vanilla merchant GUI is used.</p>
 */
public final class FullTradeHandler {
    private static final int SAMPLES = 5000;
    private final WeakHashMap<EntityVillager, Boolean> expanded = new WeakHashMap<EntityVillager, Boolean>();
    private Field buyingListField;
    private Field randField;
    private Method generateMethod;

    @SubscribeEvent
    public void onInteract(EntityInteractEvent event) {
        if (!(event.target instanceof EntityVillager)) {
            return;
        }
        EntityPlayer player = event.entityPlayer;
        if (player == null || player.worldObj == null || player.worldObj.isRemote) {
            return;
        }
        expand((EntityVillager) event.target);
    }

    private void expand(EntityVillager villager) {
        if (this.expanded.containsKey(villager)) {
            return;
        }
        if (villager.getProfession() < 0 || villager.getProfession() > 4) {
            return;
        }
        try {
            if (this.buyingListField == null) {
                this.buyingListField = ReflectionHelper.findField(EntityVillager.class, "field_70963_i");
                this.randField = ReflectionHelper.findField(Entity.class, "field_70146_z");
                this.generateMethod = ReflectionHelper.findMethod(EntityVillager.class, villager, new String[]{"func_70950_c"}, int.class);
            }
            List<MerchantRecipe> merged = new ArrayList<MerchantRecipe>();
            for (int i = 0; i < SAMPLES; i++) {
                this.buyingListField.set(villager, null);
                ((Random) this.randField.get(villager)).setSeed(0x57A4DE2L ^ (i * 0x9E3779B97F4A7C15L));
                this.generateMethod.invoke(villager, Integer.valueOf(1));
                MerchantRecipeList generated = (MerchantRecipeList) this.buyingListField.get(villager);
                if (generated == null) {
                    continue;
                }
                for (int r = 0; r < generated.size(); r++) {
                    MerchantRecipe recipe = (MerchantRecipe) generated.get(r);
                    if (recipe == null || recipe.getItemToSell() == null || recipe.getItemToSell().stackSize <= 0) {
                        continue;
                    }
                    mergeRecipe(merged, copyRecipe(recipe));
                }
            }
            MerchantRecipeList live = new MerchantRecipeList();
            live.addAll(merged);
            this.buyingListField.set(villager, live);
            this.expanded.put(villager, Boolean.TRUE);
        } catch (Exception e) {
            // Leave the vanilla recipe list untouched if reflection or sampling fails.
        }
    }

    private static MerchantRecipe copyRecipe(MerchantRecipe recipe) {
        return new MerchantRecipe(
                recipe.getItemToBuy().copy(),
                recipe.getSecondItemToBuy() == null ? null : recipe.getSecondItemToBuy().copy(),
                recipe.getItemToSell().copy()
        );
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

    private static String identityKey(MerchantRecipe recipe) {
        ItemStack sell = recipe.getItemToSell();
        String nbt = sell.getTagCompound() == null ? "" : sell.getTagCompound().toString();
        ItemStack second = recipe.getSecondItemToBuy();
        String secondId = second == null || second.stackSize <= 0 ? "" : String.valueOf(Item.itemRegistry.getNameForObject(second.getItem()));
        return Item.itemRegistry.getNameForObject(sell.getItem()) + "|" + sell.stackSize + "|" + sell.getItemDamage() + "|" + nbt + "|"
                + Item.itemRegistry.getNameForObject(recipe.getItemToBuy().getItem()) + "|" + secondId;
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
        return String.valueOf(list.getCompoundTagAt(0).getShort("id"));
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
