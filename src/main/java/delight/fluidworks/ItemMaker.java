package delight.fluidworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

public final class ItemMaker {
    private ItemMaker() {}

    public static String id(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return null;
        }
        if (stack.getItemMeta() != null) {
            String stored = stack.getItemMeta().getPersistentDataContainer().get(FluidPlugin.api().fluidKey(), PersistentDataType.STRING);
            String marked = stack.getItemMeta().getPersistentDataContainer().get(new org.bukkit.NamespacedKey(FluidPlugin.api(), "item"), PersistentDataType.STRING);
            if (marked != null) {
                return marked;
            }
            if (stored != null && "minecraft:glass_bottle".equals(vanilla(stack))) {
                FluidPlugin.FluidType type = FluidPlugin.api().fluid(stored);
                if (type != null && !type.bottle().isEmpty()) {
                    return type.bottle();
                }
            }
        }
        String custom = customId(stack);
        return custom == null ? vanilla(stack) : custom;
    }

    public static ItemStack create(String id, int amount) {
        if (id == null || amount <= 0) {
            return null;
        }
        ItemStack custom = customItem(id);
        if (custom != null) {
            custom.setAmount(amount);
            return custom;
        }
        if (id.startsWith("minecraft:")) {
            Material material = Material.matchMaterial(id.substring("minecraft:".length()));
            if (material != null && !material.isAir()) {
                return new ItemStack(material, amount);
            }
        }
        ItemStack stack = new ItemStack(Material.GLASS_BOTTLE, amount);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(new org.bukkit.NamespacedKey(FluidPlugin.api(), "item"), PersistentDataType.STRING, id);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public static ItemStack markFluid(ItemStack stack, String fluid, int units) {
        if (stack == null) return null;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;
        meta.getPersistentDataContainer().set(FluidPlugin.api().fluidKey(), PersistentDataType.STRING, fluid);
        meta.getPersistentDataContainer().set(FluidPlugin.api().amountKey(), PersistentDataType.INTEGER, units);
        stack.setItemMeta(meta);
        return stack;
    }

    private static String vanilla(ItemStack stack) {
        org.bukkit.NamespacedKey key = stack.getType().getKey();
        return key.getNamespace() + ":" + key.getKey();
    }

    private static String customId(ItemStack stack) {
        try {
            Class<?> items = Class.forName("net.momirealms.craftengine.bukkit.api.CraftEngineItems");
            Object definition = items.getMethod("byItemStack", ItemStack.class).invoke(null, stack);
            if (definition == null) {
                return null;
            }
            Object key = definition.getClass().getMethod("id").invoke(definition);
            return String.valueOf(key.getClass().getMethod("asString").invoke(key));
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }

    private static ItemStack customItem(String id) {
        try {
            Class<?> items = Class.forName("net.momirealms.craftengine.bukkit.api.CraftEngineItems");
            Object definition = items.getMethod("byId", String.class).invoke(null, id);
            if (definition == null) {
                return null;
            }
            return (ItemStack) definition.getClass().getMethod("buildBukkitItem").invoke(definition);
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }
}
