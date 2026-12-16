package com.auctionsniper;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.text.Text;

import java.util.*;
import java.util.regex.*;

public class Util {
    static final Pattern AMT = Pattern.compile("^([0-9][0-9,]*\\.?[0-9]*)\\s*([kmbKMB])?$");

    /** "1.5m" -> 1500000, returns -1 if invalid */
    public static long parseAmount(String s) {
        Matcher m = AMT.matcher(s.trim());
        if (!m.find()) return -1;
        double v = Double.parseDouble(m.group(1).replace(",", ""));
        String sf = m.group(2);
        if (sf != null) {
            switch (sf.toLowerCase()) {
                case "k" -> v *= 1e3;
                case "m" -> v *= 1e6;
                case "b" -> v *= 1e9;
            }
        }
        return (long) v;
    }

    public static String fmt(long v) {
        double a = Math.abs((double) v);
        if (a >= 1e9) return String.format("$%.2fB", v / 1e9);
        if (a >= 1e6) return String.format("$%.2fM", v / 1e6);
        if (a >= 1e3) return String.format("$%.1fK", v / 1e3);
        return "$" + v;
    }

    public static String itemId(ItemStack st) {
        return Registries.ITEM.getId(st.getItem()).toString();
    }

    public static Map<String, Integer> enchants(ItemStack st) {
        Map<String, Integer> m = new TreeMap<>();
        ItemEnchantmentsComponent e = st.getOrDefault(DataComponentTypes.ENCHANTMENTS, ItemEnchantmentsComponent.DEFAULT);
        for (RegistryEntry<Enchantment> en : e.getEnchantments()) {
            final int lvl = e.getLevel(en);
            en.getKey().ifPresent(k -> m.put(k.getValue().getPath(), lvl));
        }
        return m;
    }

    public static String keyOf(ItemStack st) {
        return itemId(st) + enchants(st);
    }

    public static List<String> lore(ItemStack st) {
        List<String> out = new ArrayList<>();
        LoreComponent l = st.get(DataComponentTypes.LORE);
        if (l != null) for (Text t : l.lines()) out.add(t.getString());
        return out;
    }

    public static int durabilityPct(ItemStack st) {
        if (st.getMaxDamage() <= 0) return 100;
        return (int) Math.round(100.0 * (st.getMaxDamage() - st.getDamage()) / st.getMaxDamage());
    }
}
